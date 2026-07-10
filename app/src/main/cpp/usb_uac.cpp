// Native USB Audio Class 2.0 output driver.
//
// Streams audio to a USB DAC's isochronous OUT endpoint via the Linux usbdevfs ioctl interface,
// bypassing AudioFlinger, AAudio and the kernel snd-usb-audio driver entirely (the "true
// bit-perfect" / native-DSD path). The JNI surface matches com.aureo.player.usb.NativeUsbAudio.
//
// Design:
//   * A ring of URBs, each carrying several isochronous packets, is kept submitted at all times.
//   * A worker thread reaps completed URBs and immediately refills + resubmits them, so the
//     endpoint is never starved (isochronous transfers must be continuous).
//   * Audio arrives from Java via nativeWrite into a byte ring buffer. The worker drains it at the
//     real device rate; when the ring is full nativeWrite blocks — that back-pressure paces the
//     decoder at real time (no wall clock needed). On underrun the worker emits silence.
//   * Per-packet frame counts use fractional accumulation (e.g. 44.1 kHz → alternating 44/45
//     samples per 1 ms interval) so the average rate is exact.
//
// Still device-dependent and to validate on hardware: asynchronous-endpoint feedback (rate
// matching via the feedback endpoint) is not implemented; adaptive/synchronous endpoints work.

#include <jni.h>
#include <android/log.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <unistd.h>

#include <atomic>
#include <cerrno>
#include <condition_variable>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <thread>
#include <vector>

#define LOG_TAG "AureoUsb"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kNumUrbs = 4;
constexpr int kPacketsPerUrb = 8;

// Niceness of Android's URGENT_AUDIO thread priority (apps can't get SCHED_FIFO; this keeps the
// reaping thread scheduled ahead of normal work so the endpoint isn't starved under CPU load).
constexpr int kUrgentAudioNiceness = -19;

// Simple single-producer/single-consumer byte ring buffer, guarded by the driver mutex.
struct Ring {
    std::vector<uint8_t> data;
    size_t head = 0;
    size_t count = 0;

    void init(size_t capacity) {
        data.assign(capacity, 0);
        head = 0;
        count = 0;
    }
    size_t capacity() const { return data.size(); }
    size_t space() const { return data.size() - count; }

    void push(const uint8_t *src, size_t n) {
        size_t tail = (head + count) % data.size();
        for (size_t i = 0; i < n; ++i) {
            data[tail] = src[i];
            tail = (tail + 1) % data.size();
        }
        count += n;
    }
    // Copies up to n bytes into dst; returns bytes actually read.
    size_t pop(uint8_t *dst, size_t n) {
        size_t got = n < count ? n : count;
        for (size_t i = 0; i < got; ++i) {
            dst[i] = data[head];
            head = (head + 1) % data.size();
        }
        count -= got;
        return got;
    }
};

struct IsoDriver {
    int fd = -1;
    int endpoint = 0;
    int maxPacket = 0;
    int frameBytes = 0;
    int sampleRate = 0;
    int intervalsPerSecond = 1;

    std::vector<usbdevfs_urb *> urbs;
    std::vector<std::vector<uint8_t>> buffers;

    std::mutex mtx;
    std::condition_variable cvSpace;
    Ring ring;
    double sampleAccum = 0.0;

    std::thread worker;
    std::atomic<bool> running{false};
    std::atomic<long> framesConsumed{0};
};

usbdevfs_urb *allocIsoUrb(int endpoint, int packets) {
    auto *urb = static_cast<usbdevfs_urb *>(
            calloc(1, sizeof(usbdevfs_urb) + packets * sizeof(usbdevfs_iso_packet_desc)));
    if (urb == nullptr) return nullptr;
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = static_cast<unsigned char>(endpoint);
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->number_of_packets = packets;
    return urb;
}

// Fills one URB's packets from the ring (silence on underrun) and updates the played-frame counter.
void fillUrb(IsoDriver *d, usbdevfs_urb *urb) {
    auto *buf = static_cast<uint8_t *>(urb->buffer);
    const int wholePacket = (d->maxPacket / d->frameBytes) * d->frameBytes;
    int offset = 0;
    long realBytes = 0;

    {
        std::lock_guard<std::mutex> lock(d->mtx);
        for (int p = 0; p < urb->number_of_packets; ++p) {
            d->sampleAccum += static_cast<double>(d->sampleRate) / d->intervalsPerSecond;
            int frames = static_cast<int>(d->sampleAccum);
            d->sampleAccum -= frames;
            int bytes = frames * d->frameBytes;
            if (bytes > wholePacket) bytes = wholePacket;

            size_t got = d->ring.pop(buf + offset, static_cast<size_t>(bytes));
            memset(buf + offset + got, 0, static_cast<size_t>(bytes) - got); // silence padding
            realBytes += static_cast<long>(got);

            urb->iso_frame_desc[p].length = static_cast<unsigned int>(bytes);
            offset += bytes;
        }
    }
    d->cvSpace.notify_all();

    urb->buffer_length = offset;
    if (d->frameBytes > 0) d->framesConsumed.fetch_add(realBytes / d->frameBytes);
}

void workerLoop(IsoDriver *d) {
    if (setpriority(PRIO_PROCESS, static_cast<id_t>(gettid()), kUrgentAudioNiceness) != 0) {
        LOGI("setpriority(URGENT_AUDIO) failed: %s", strerror(errno));
    }

    for (auto *urb : d->urbs) {
        fillUrb(d, urb);
        if (ioctl(d->fd, USBDEVFS_SUBMITURB, urb) < 0) {
            LOGE("initial SUBMITURB failed: %s", strerror(errno));
        }
    }

    while (d->running.load()) {
        usbdevfs_urb *reaped = nullptr;
        if (ioctl(d->fd, USBDEVFS_REAPURB, &reaped) < 0) {
            if (errno == EINTR) continue;
            if (errno == ENODEV || errno == ESHUTDOWN) break;
            continue;
        }
        if (reaped == nullptr || !d->running.load()) break;

        fillUrb(d, reaped);
        if (ioctl(d->fd, USBDEVFS_SUBMITURB, reaped) < 0) {
            if (errno == ENODEV || errno == ESHUTDOWN) break;
        }
    }
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeOpen(
        JNIEnv *, jobject, jint fd, jint interfaceId, jint altSetting, jint endpointAddress,
        jint maxPacketSize, jint /*bInterval*/, jint sampleRate, jint frameBytes,
        jint intervalsPerSecond) {
    if (frameBytes <= 0 || sampleRate <= 0 || intervalsPerSecond <= 0 || maxPacketSize < frameBytes) {
        return 0;
    }

    usbdevfs_setinterface setIf{};
    setIf.interface = static_cast<unsigned int>(interfaceId);
    setIf.altsetting = static_cast<unsigned int>(altSetting);
    if (ioctl(fd, USBDEVFS_SETINTERFACE, &setIf) < 0) {
        LOGE("SETINTERFACE(if=%d alt=%d) failed: %s", interfaceId, altSetting, strerror(errno));
        return 0;
    }

    auto *d = new IsoDriver();
    d->fd = fd;
    d->endpoint = endpointAddress;
    d->maxPacket = maxPacketSize;
    d->frameBytes = frameBytes;
    d->sampleRate = sampleRate;
    d->intervalsPerSecond = intervalsPerSecond;

    // ~250 ms of back-pressure headroom.
    d->ring.init(static_cast<size_t>(sampleRate) * frameBytes / 4 + 65536);

    d->urbs.resize(kNumUrbs, nullptr);
    d->buffers.resize(kNumUrbs);
    for (int i = 0; i < kNumUrbs; ++i) {
        usbdevfs_urb *urb = allocIsoUrb(endpointAddress, kPacketsPerUrb);
        if (urb == nullptr) {
            delete d;
            return 0;
        }
        d->buffers[i].assign(static_cast<size_t>(kPacketsPerUrb) * maxPacketSize, 0);
        urb->buffer = d->buffers[i].data();
        d->urbs[i] = urb;
    }

    LOGI("Opened iso ep 0x%02x rate=%d frameBytes=%d intervals/s=%d", endpointAddress,
         sampleRate, frameBytes, intervalsPerSecond);
    return reinterpret_cast<jlong>(d);
}

JNIEXPORT jboolean JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeStart(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<IsoDriver *>(handle);
    if (d == nullptr || d->running.load()) return JNI_FALSE;
    d->running.store(true);
    d->worker = std::thread(workerLoop, d);
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeWrite(
        JNIEnv *env, jobject, jlong handle, jbyteArray data, jint length) {
    auto *d = reinterpret_cast<IsoDriver *>(handle);
    if (d == nullptr || !d->running.load() || length <= 0) return -1;

    // Never trust the caller-supplied length against the actual array bounds: an oversized
    // length would make GetByteArrayRegion raise a pending exception and leave tmp unfilled.
    if (data == nullptr || length > env->GetArrayLength(data)) return -1;

    std::vector<uint8_t> tmp(static_cast<size_t>(length));
    env->GetByteArrayRegion(data, 0, length, reinterpret_cast<jbyte *>(tmp.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return -1;
    }

    std::unique_lock<std::mutex> lock(d->mtx);
    while (d->ring.space() < static_cast<size_t>(length) && d->running.load()) {
        d->cvSpace.wait(lock);
    }
    if (!d->running.load()) return -1;
    d->ring.push(tmp.data(), static_cast<size_t>(length));
    return length;
}

JNIEXPORT jlong JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeFramesPlayed(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<IsoDriver *>(handle);
    return d == nullptr ? 0 : d->framesConsumed.load();
}

JNIEXPORT void JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeStop(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<IsoDriver *>(handle);
    if (d == nullptr) return;

    d->running.store(false);
    d->cvSpace.notify_all(); // release a blocked writer
    for (auto *urb : d->urbs) {
        ioctl(d->fd, USBDEVFS_DISCARDURB, urb); // unblock REAPURB
    }
    if (d->worker.joinable()) d->worker.join();
}

JNIEXPORT void JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeClose(JNIEnv *, jobject, jlong handle) {
    auto *d = reinterpret_cast<IsoDriver *>(handle);
    if (d == nullptr) return;
    for (auto *urb : d->urbs) free(urb);
    delete d; // The fd is owned by the Java UsbDeviceConnection; do not close it here.
}

} // extern "C"

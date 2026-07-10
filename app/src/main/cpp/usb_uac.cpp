// Native USB Audio Class 2.0 output driver — SKELETON.
//
// Streams audio to a USB DAC's isochronous OUT endpoint via the Linux usbdevfs ioctl interface,
// bypassing AudioFlinger, AAudio and the kernel snd-usb-audio driver entirely (the "true
// bit-perfect" / native-DSD path). The JNI surface matches com.aureo.player.usb.NativeUsbAudio.
//
// What is implemented here: opening the claimed fd, selecting the alternate setting, and a minimal
// single-URB isochronous submit/reap cycle — enough to bring up sound on device and iterate.
// What still needs on-device work (marked TODO): a multi-URB ring for glitch-free streaming,
// asynchronous reaping on a dedicated thread, feedback-endpoint rate matching, and XRUN recovery.

#include <jni.h>
#include <android/log.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <cerrno>
#include <cstdint>
#include <cstdlib>
#include <cstring>

#define LOG_TAG "AureoUsb"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

struct IsoContext {
    int fd = -1;
    int endpoint = 0;   // bEndpointAddress (OUT, e.g. 0x01)
    int packetSize = 0; // wMaxPacketSize of the iso endpoint
    bool running = false;
};

// Allocates a usbdevfs URB sized for `packets` isochronous frames plus its data buffer.
usbdevfs_urb *allocIsoUrb(int endpoint, int packets, int packetSize) {
    auto *urb = static_cast<usbdevfs_urb *>(
            calloc(1, sizeof(usbdevfs_urb) + packets * sizeof(usbdevfs_iso_packet_desc)));
    if (urb == nullptr) return nullptr;
    urb->buffer = calloc(1, static_cast<size_t>(packets) * packetSize);
    if (urb->buffer == nullptr) {
        free(urb);
        return nullptr;
    }
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = static_cast<unsigned char>(endpoint);
    urb->number_of_packets = packets;
    urb->buffer_length = packets * packetSize;
    for (int i = 0; i < packets; ++i) {
        urb->iso_frame_desc[i].length = static_cast<unsigned int>(packetSize);
    }
    return urb;
}

void freeIsoUrb(usbdevfs_urb *urb) {
    if (urb == nullptr) return;
    free(urb->buffer);
    free(urb);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeOpen(
        JNIEnv *, jobject, jint fd, jint interfaceId, jint altSetting,
        jint endpointAddress, jint packetSize) {
    usbdevfs_setinterface setIf{};
    setIf.interface = static_cast<unsigned int>(interfaceId);
    setIf.altsetting = static_cast<unsigned int>(altSetting);
    if (ioctl(fd, USBDEVFS_SETINTERFACE, &setIf) < 0) {
        LOGE("SETINTERFACE(if=%d alt=%d) failed: %s", interfaceId, altSetting, strerror(errno));
        return 0;
    }
    auto *ctx = new IsoContext();
    ctx->fd = fd;
    ctx->endpoint = endpointAddress;
    ctx->packetSize = packetSize;
    LOGI("Opened iso endpoint 0x%02x packetSize=%d", endpointAddress, packetSize);
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT jboolean JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeStart(JNIEnv *, jobject, jlong handle) {
    auto *ctx = reinterpret_cast<IsoContext *>(handle);
    if (ctx == nullptr) return JNI_FALSE;
    ctx->running = true;
    // TODO: prime a ring of URBs and start an async reaping thread for glitch-free streaming.
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeWrite(
        JNIEnv *env, jobject, jlong handle, jbyteArray data, jint length) {
    auto *ctx = reinterpret_cast<IsoContext *>(handle);
    if (ctx == nullptr || !ctx->running || ctx->packetSize <= 0) return -1;

    const int packets = length / ctx->packetSize;
    if (packets <= 0) return 0;

    usbdevfs_urb *urb = allocIsoUrb(ctx->endpoint, packets, ctx->packetSize);
    if (urb == nullptr) return -1;

    env->GetByteArrayRegion(data, 0, packets * ctx->packetSize,
                            static_cast<jbyte *>(urb->buffer));

    int written = -1;
    if (ioctl(ctx->fd, USBDEVFS_SUBMITURB, urb) < 0) {
        LOGE("SUBMITURB failed: %s", strerror(errno));
    } else {
        // Synchronous reap for the skeleton; a real driver reaps asynchronously.
        usbdevfs_urb *reaped = nullptr;
        if (ioctl(ctx->fd, USBDEVFS_REAPURB, &reaped) == 0 && reaped == urb) {
            written = static_cast<int>(urb->actual_length);
        }
    }
    freeIsoUrb(urb);
    return written;
}

JNIEXPORT void JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeStop(JNIEnv *, jobject, jlong handle) {
    auto *ctx = reinterpret_cast<IsoContext *>(handle);
    if (ctx != nullptr) ctx->running = false;
    // TODO: USBDEVFS_DISCARDURB any in-flight URBs.
}

JNIEXPORT void JNICALL
Java_com_aureo_player_usb_NativeUsbAudio_nativeClose(JNIEnv *, jobject, jlong handle) {
    auto *ctx = reinterpret_cast<IsoContext *>(handle);
    delete ctx; // The fd is owned by the Java UsbDeviceConnection; do not close it here.
}

} // extern "C"

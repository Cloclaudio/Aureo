package com.aureo.player.playback.bitperfect

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Phase 2 — native bit-perfect output on Android 14+.
 *
 * Uses [AudioManager.setPreferredMixerAttributes] with [AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT]
 * so that, when a USB DAC is connected, media playback is attached to an output stream configured at
 * the file's native sample rate — bypassing AudioFlinger's 48 kHz resampler (SRC).
 *
 * Deliberately free of Media3 types: the player routing is injected as a lambda (see [attach]) so the
 * UI can observe [status] without opting into unstable Media3 APIs. All bit-perfect calls fall back
 * silently (standard output) when unavailable, so nothing here can break normal playback.
 */
class BitPerfectController(context: Context) {

    private val audioManager: AudioManager =
        requireNotNull(context.applicationContext.getSystemService(AudioManager::class.java))

    /** Must mirror the AudioTrack's attributes (see PlaybackService: USAGE_MEDIA / CONTENT_TYPE_MUSIC). */
    private val mediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val osSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    private val _status = MutableStateFlow(
        if (osSupported) BitPerfectStatus.NoDac else BitPerfectStatus.Unsupported,
    )
    val status: StateFlow<BitPerfectStatus> = _status.asStateFlow()

    private val lock = Any()
    private var usbDevice: AudioDeviceInfo? = null
    private var routeToDevice: ((AudioDeviceInfo?) -> Unit)? = null

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refreshDevice()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refreshDevice()
    }

    /** @param routeToDevice routes the player's output to the given device (or default when null). */
    fun attach(routeToDevice: (AudioDeviceInfo?) -> Unit) {
        this.routeToDevice = routeToDevice
        if (!osSupported) return
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        refreshDevice()
    }

    fun release() {
        if (osSupported) {
            runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
            clearPreferred()
        }
        synchronized(lock) {
            usbDevice = null
            routeToDevice = null
        }
    }

    private fun refreshDevice() {
        val device = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        synchronized(lock) {
            usbDevice = device
            routeToDevice?.invoke(device)
            _status.value = when {
                device == null -> BitPerfectStatus.NoDac
                _status.value.mode == BitPerfectMode.ACTIVE -> _status.value
                else -> BitPerfectStatus(BitPerfectMode.READY, deviceName = device.deviceLabel())
            }
        }
    }

    /**
     * Called from the audio sink immediately before the AudioTrack is (re)created, so the preferred
     * mixer attributes are in place when the framework opens the output stream.
     */
    fun onConfigure(sampleRateHz: Int, channelCount: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        synchronized(lock) {
            val device = usbDevice
            if (device == null) {
                _status.value = BitPerfectStatus.NoDac
                return
            }
            val name = device.deviceLabel()
            val match = bitPerfectMatch(device, sampleRateHz, channelCount)
            _status.value = if (match != null && applyPreferred(device, match)) {
                Log.i(TAG, "Bit-perfect active: ${match.format.sampleRate} Hz on $name")
                BitPerfectStatus(
                    mode = BitPerfectMode.ACTIVE,
                    deviceName = name,
                    sampleRateHz = match.format.sampleRate,
                    bitDepth = encodingToBits(match.format.encoding),
                )
            } else {
                Log.i(
                    TAG,
                    "No bit-perfect path for $sampleRateHz Hz on $name " +
                        "(match=${match != null}) — standard output",
                )
                clearPreferred()
                BitPerfectStatus(BitPerfectMode.FALLBACK, deviceName = name, sampleRateHz = sampleRateHz)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun bitPerfectMatch(
        device: AudioDeviceInfo,
        sampleRateHz: Int,
        channelCount: Int,
    ): AudioMixerAttributes? {
        val supported = runCatching { audioManager.getSupportedMixerAttributes(device) }
            .onFailure { Log.w(TAG, "getSupportedMixerAttributes failed", it) }
            .getOrDefault(emptyList())
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
        return supported.firstOrNull {
            it.format.sampleRate == sampleRateHz && it.format.channelCount == channelCount
        } ?: supported.firstOrNull { it.format.sampleRate == sampleRateHz }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun applyPreferred(device: AudioDeviceInfo, attrs: AudioMixerAttributes): Boolean =
        runCatching { audioManager.setPreferredMixerAttributes(mediaAttributes, device, attrs) }
            .onFailure { Log.w(TAG, "setPreferredMixerAttributes threw", it) }
            .getOrDefault(false)
            .also { if (!it) Log.w(TAG, "setPreferredMixerAttributes refused for ${attrs.format.sampleRate} Hz") }

    private fun clearPreferred() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val device = usbDevice ?: return
        runCatching { audioManager.clearPreferredMixerAttributes(mediaAttributes, device) }
    }

    private fun AudioDeviceInfo.deviceLabel(): String =
        productName?.toString()?.takeIf { it.isNotBlank() } ?: "DAC USB"

    private companion object {
        const val TAG = "AureoBitPerfect"
    }

    private fun encodingToBits(encoding: Int): Int? = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT -> 32
        AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> null
    }
}

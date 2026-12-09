package io.spyshield.app.monitor

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import io.spyshield.detection.CallContext
import io.spyshield.detection.CallKind
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.Signal

/**
 * Decides whether the number of active audio-capture clients is unexpected. A WhatsApp/other-app
 * call legitimately captures audio itself (baseline 1); a cellular call is handled by the modem
 * (baseline 0). Anything above baseline while a call is active is a weak indicator only.
 */
object AudioCaptureRule {
    fun isUnexpected(activeClients: Int, calls: List<CallContext>): Boolean {
        if (calls.isEmpty()) return false
        val baseline = if (calls.any { it.kind != CallKind.CELLULAR }) 1 else 0
        return activeClients > baseline
    }
}

/** Documented AudioManager callbacks: capture-activity and device add/remove. No audio is read. */
class AudioMonitor(context: Context, private val sink: SignalSink, private val clock: () -> Long) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var armed = false

    private val recording = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            sink.onAudioCaptureClients(configs.size)
        }
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!armed) return // the first callback lists devices that were already present
            val relevant = added.filter { it.type in WATCHED_TYPES }
            if (relevant.isNotEmpty()) sink.onAudioRouteChanged("Audio device connected: " + relevant.joinToString { typeName(it.type) })
        }
    }

    fun start(): MonitorStatus {
        return try {
            armed = false
            am.registerAudioRecordingCallback(recording, handler)
            am.registerAudioDeviceCallback(devices, handler)
            handler.postDelayed({ armed = true }, 1500)
            sink.emit(Signal.Coverage(clock(), MonitorId.AUDIO_CAPTURE, MonitorStatus.AVAILABLE))
            sink.emit(Signal.Coverage(clock(), MonitorId.AUDIO_ROUTING, MonitorStatus.AVAILABLE))
            MonitorStatus.AVAILABLE
        } catch (e: RuntimeException) {
            sink.emit(Signal.Coverage(clock(), MonitorId.AUDIO_CAPTURE, MonitorStatus.ERROR)); MonitorStatus.ERROR
        }
    }

    fun stop() {
        runCatching { am.unregisterAudioRecordingCallback(recording) }
        runCatching { am.unregisterAudioDeviceCallback(devices) }
        sink.onAudioCaptureClients(0)
    }

    private fun typeName(t: Int) = when (t) {
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        else -> "wired headset"
    }

    private companion object {
        val WATCHED_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_HDMI,
        )
    }
}

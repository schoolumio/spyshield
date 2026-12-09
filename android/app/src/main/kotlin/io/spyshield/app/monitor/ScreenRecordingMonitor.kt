package io.spyshield.app.monitor

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import io.spyshield.detection.DetectionSource
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.PlatformCapabilities
import io.spyshield.detection.Signal
import java.util.concurrent.Executor
import java.util.function.Consumer

/**
 * Android 15+ official API: WindowManager.addScreenRecordingCallback. It reports whether THIS app's
 * windows are visible in a screen recording. It says nothing about WhatsApp or any other app.
 * Registered in onStart, unregistered in onStop (windows are not visible in the background).
 */
class ScreenRecordingMonitor(
    private val sink: SignalSink,
    private val clock: () -> Long,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val executor: Executor,
) {
    private var registeredWith: WindowManager? = null
    private var callback: Consumer<Int>? = null

    fun isSupported() = sdkInt >= PlatformCapabilities.ANDROID_SCREEN_RECORDING_API

    fun start(activity: Activity) {
        if (!isSupported()) {
            sink.emit(Signal.Coverage(clock(), MonitorId.SCREEN_RECORDING, MonitorStatus.UNSUPPORTED_OS))
            return
        }
        if (registeredWith != null) return
        try {
            register(activity)
        } catch (e: SecurityException) {
            sink.emit(Signal.Coverage(clock(), MonitorId.SCREEN_RECORDING, MonitorStatus.PERMISSION_DENIED))
        } catch (e: RuntimeException) {
            sink.emit(Signal.Coverage(clock(), MonitorId.SCREEN_RECORDING, MonitorStatus.ERROR))
        }
    }

    @android.annotation.SuppressLint("NewApi")
    private fun register(activity: Activity) {
        val wm = activity.getSystemService(WindowManager::class.java)
        val cb = Consumer<Int> { state -> report(state) }
        val initial = wm.addScreenRecordingCallback(executor, cb)
        registeredWith = wm
        callback = cb
        sink.emit(Signal.Coverage(clock(), MonitorId.SCREEN_RECORDING, MonitorStatus.AVAILABLE))
        report(initial)
    }

    @android.annotation.SuppressLint("NewApi")
    private fun report(state: Int) {
        sink.emit(
            Signal.ScreenCaptureState(
                clock(), state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE,
                DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK,
            ),
        )
    }

    @android.annotation.SuppressLint("NewApi")
    fun stop() {
        val wm = registeredWith ?: return
        callback?.let { wm.removeScreenRecordingCallback(it) }
        registeredWith = null
        callback = null
        // Our windows are no longer visible, so nothing of ours can be captured; clear the latched state.
        sink.emit(Signal.ScreenCaptureState(clock(), false, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK))
    }
}

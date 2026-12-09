package io.spyshield.app.monitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import io.spyshield.detection.CallKind
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.Signal

/** Maps raw TelephonyManager call states to signals. Pure; unit-tested. */
class CallStateTracker(private val sink: SignalSink, private val clock: () -> Long) {
    private var previous = TelephonyManager.CALL_STATE_IDLE
    private var incoming: Boolean? = null

    fun onState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> incoming = true
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (previous == TelephonyManager.CALL_STATE_IDLE) incoming = false // dialled out
                sink.emit(Signal.CallState(clock(), CallKind.CELLULAR, true, incoming = incoming))
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (previous == TelephonyManager.CALL_STATE_OFFHOOK) {
                    sink.emit(Signal.CallState(clock(), CallKind.CELLULAR, false, incoming = incoming))
                }
                incoming = null
            }
        }
        previous = state
    }
}

/** Official telephony call-state callbacks only. Needs READ_PHONE_STATE. Never reads numbers or audio. */
class CallStateMonitor(private val context: Context, private val sink: SignalSink, private val clock: () -> Long) {
    private val tm = context.getSystemService(TelephonyManager::class.java)
    private var tracker = CallStateTracker(sink, clock)
    private var modern: TelephonyCallback? = null
    @Suppress("DEPRECATION") private var legacy: PhoneStateListener? = null

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    fun start(): MonitorStatus {
        if (!hasPermission()) return report(MonitorStatus.PERMISSION_DENIED)
        if (modern != null || legacy != null) return report(MonitorStatus.AVAILABLE)
        tracker = CallStateTracker(sink, clock)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) = tracker.onState(state)
                }
                tm.registerTelephonyCallback(ContextCompat.getMainExecutor(context), cb)
                modern = cb
            } else {
                Handler(Looper.getMainLooper()).post {
                    @Suppress("DEPRECATION")
                    val l = object : PhoneStateListener() {
                        @Deprecated("Deprecated in Java")
                        override fun onCallStateChanged(state: Int, phoneNumber: String?) = tracker.onState(state)
                    }
                    @Suppress("DEPRECATION")
                    tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
                    legacy = l
                }
            }
            report(MonitorStatus.AVAILABLE)
        } catch (e: SecurityException) {
            report(MonitorStatus.PERMISSION_DENIED)
        } catch (e: RuntimeException) {
            report(MonitorStatus.ERROR)
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modern?.let { tm.unregisterTelephonyCallback(it) }
        modern = null
        @Suppress("DEPRECATION")
        legacy?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
        legacy = null
        sink.emit(Signal.CallState(clock(), CallKind.CELLULAR, false))
    }

    private fun report(status: MonitorStatus): MonitorStatus {
        sink.emit(Signal.Coverage(clock(), MonitorId.CALL_STATE, status)); return status
    }
}

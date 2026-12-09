package io.spyshield.app.monitor

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import io.spyshield.detection.DetectionSource
import io.spyshield.detection.IndicatorCategory
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.Signal

/**
 * Optional. Needs the user to grant "Usage access" in system settings. While a call is active it asks
 * the OS which app was most recently resumed and flags catalogued recorder / remote-access apps.
 * It stores nothing and never inspects what the other app is doing.
 */
class ForegroundAppMonitor(private val context: Context, private val sink: SignalSink, private val clock: () -> Long) {
    private var lastFlagged: String? = null

    fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun coverage(enabled: Boolean) = when {
        !enabled -> MonitorStatus.DISABLED_BY_USER
        !hasAccess() -> MonitorStatus.PERMISSION_DENIED
        else -> MonitorStatus.AVAILABLE
    }.also { sink.emit(Signal.Coverage(clock(), MonitorId.FOREGROUND_APP, it)) }

    /** Call periodically (every few seconds) while a call is active. */
    fun poll() {
        if (!hasAccess()) return
        val pkg = topPackage()
        val risk = AppCatalog.find(pkg)?.takeIf { it.role == AppRole.SCREEN_RECORDER || it.role == AppRole.CALL_RECORDER || it.role == AppRole.REMOTE_ACCESS }
        val prev = lastFlagged
        if (prev != null && prev != risk?.packageName) {
            sink.emit(Signal.Indicator(clock(), IndicatorCategory.RECORDING_TOOL_FOREGROUND, false, DetectionSource.FOREGROUND_APP, "", prev))
        }
        if (risk != null) {
            sink.emit(
                Signal.Indicator(
                    clock(), IndicatorCategory.RECORDING_TOOL_FOREGROUND, true, DetectionSource.FOREGROUND_APP,
                    "${risk.label} (${risk.role.title}) was in the foreground during the call.", risk.packageName,
                ),
            )
        }
        lastFlagged = risk?.packageName
    }

    fun reset() { lastFlagged = null }

    private fun topPackage(): String? {
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = clock()
        val events = usm.queryEvents(now - 15_000, now)
        val e = UsageEvents.Event()
        var top: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) top = e.packageName
        }
        return top
    }
}

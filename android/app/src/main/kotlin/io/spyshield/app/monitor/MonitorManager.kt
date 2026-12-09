package io.spyshield.app.monitor

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.protection.ProtectionCoordinator
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.Signal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Starts/stops every background monitor together. Owned by ProtectionService. */
class MonitorManager(
    private val context: Context,
    private val coordinator: ProtectionCoordinator,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val callMonitor = CallStateMonitor(context, coordinator, clock)
    private val audioMonitor = AudioMonitor(context, coordinator, clock)
    private val foreground = ForegroundAppMonitor(context, coordinator, clock)
    private val scanner = InstalledAppScanner(context.packageManager, clock)
    private var loop: Job? = null

    fun start() {
        if (loop != null) return
        loop = scope.launch {
            val s = settings.settings.first()
            callMonitor.start()
            audioMonitor.start()
            foreground.coverage(s.foregroundMonitoring)
            refreshListenerCoverage(s.whatsappMonitoring)
            rescan(s.appScan)
            coordinator.setRunning(true)
            var n = 0
            while (isActive) {
                delay(POLL_MS)
                val cur = settings.settings.first()
                coordinator.tick()
                // Re-verify permissions so a revoked grant surfaces as UNKNOWN instead of a false CLEAR.
                if (!callMonitor.hasPermission()) coordinator.emit(Signal.Coverage(clock(), MonitorId.CALL_STATE, MonitorStatus.PERMISSION_DENIED))
                foreground.coverage(cur.foregroundMonitoring)
                refreshListenerCoverage(cur.whatsappMonitoring)
                if (coordinator.state.value.assessment.isCallActive) {
                    if (cur.foregroundMonitoring) foreground.poll()
                    rescan(cur.appScan) // keep installed-tool indicators fresh inside the window
                } else if (++n % 20 == 0) rescan(cur.appScan)
            }
        }
    }

    fun stop() {
        loop?.cancel(); loop = null
        callMonitor.stop(); audioMonitor.stop(); foreground.reset()
        coordinator.setRunning(false)
    }

    private fun rescan(enabled: Boolean) {
        if (!enabled) {
            coordinator.emit(Signal.Coverage(clock(), MonitorId.INSTALLED_APPS, MonitorStatus.DISABLED_BY_USER))
            coordinator.onScan(ScanResult(emptySet(), emptyList()), scanner.toSignals(ScanResult(emptySet(), emptyList())))
            return
        }
        val r = scanner.scan()
        coordinator.emit(Signal.Coverage(clock(), MonitorId.INSTALLED_APPS, MonitorStatus.AVAILABLE))
        coordinator.onScan(r, scanner.toSignals(r))
    }

    private fun refreshListenerCoverage(enabled: Boolean) {
        val granted = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        val status = when {
            !enabled -> MonitorStatus.DISABLED_BY_USER
            !granted -> MonitorStatus.PERMISSION_DENIED
            else -> MonitorStatus.AVAILABLE
        }
        coordinator.emit(Signal.Coverage(clock(), MonitorId.WHATSAPP_NOTIFICATIONS, status))
    }

    private companion object { const val POLL_MS = 15_000L }
}

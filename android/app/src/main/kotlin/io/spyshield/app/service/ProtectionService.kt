package io.spyshield.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import dagger.hilt.android.AndroidEntryPoint
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.monitor.MonitorManager
import io.spyshield.app.notify.AlertNotifier
import io.spyshield.app.protection.ProtectionCoordinator
import javax.inject.Inject

/** Foreground service that keeps on-device monitors alive. Started and stopped only by the user's choice. */
@AndroidEntryPoint
class ProtectionService : LifecycleService() {
    @Inject lateinit var coordinator: ProtectionCoordinator
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifier: AlertNotifier
    private var manager: MonitorManager? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            manager?.stop(); manager = null
            stopSelf()
            return START_NOT_STICKY
        }
        notifier.createChannels()
        ServiceCompat.startForeground(
            this, AlertNotifier.SERVICE_NOTIFICATION_ID, notifier.serviceNotification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        if (manager == null) manager = MonitorManager(applicationContext, coordinator, settings).also { it.start() }
        return START_STICKY
    }

    override fun onDestroy() {
        manager?.stop(); manager = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "io.spyshield.app.STOP"
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, ProtectionService::class.java))
            } catch (e: IllegalStateException) {
                // Background start not allowed on this OS/OEM; the user can start protection from the app.
            }
        }
        fun stop(context: Context) {
            context.startService(Intent(context, ProtectionService::class.java).setAction(ACTION_STOP))
        }
    }
}

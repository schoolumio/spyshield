package io.spyshield.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.spyshield.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Restores protection after reboot/update ONLY if the user had it enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (SettingsRepository(app).settings.first().protectionEnabled) ProtectionService.start(app)
            } finally { pending.finish() }
        }
    }
}

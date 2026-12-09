package io.spyshield.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.notify.AlertNotifier
import io.spyshield.app.protection.ProtectionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SpyShieldApp : Application() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var coordinator: ProtectionCoordinator
    @Inject lateinit var notifier: AlertNotifier
    @Inject lateinit var crash: CrashReporter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("sqlcipher")
        crash.install()
        notifier.createChannels()
        scope.launch { settings.settings.collect { coordinator.applySettings(it) } }
    }
}

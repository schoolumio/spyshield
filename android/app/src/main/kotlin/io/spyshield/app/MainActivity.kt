package io.spyshield.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.monitor.ScreenRecordingMonitor
import io.spyshield.app.notify.AlertNotifier
import io.spyshield.app.protection.ProtectionCoordinator
import io.spyshield.app.ui.SpyShieldRoot
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var coordinator: ProtectionCoordinator
    @Inject lateinit var settings: SettingsRepository
    private lateinit var screenMonitor: ScreenRecordingMonitor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        screenMonitor = ScreenRecordingMonitor(coordinator, System::currentTimeMillis, executor = ContextCompat.getMainExecutor(this))

        // Hide SpyShield's own content from screenshots/recordings in Emergency Privacy Mode or when the
        // user opted in. Note: while FLAG_SECURE is set the OS may not report capture of our windows.
        lifecycleScope.launch {
            settings.settings.map { it.emergencyMode || it.blockScreenshots }.distinctUntilChanged().collect { secure ->
                if (secure) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        val incidentId = intent?.getStringExtra(AlertNotifier.EXTRA_INCIDENT_ID)
        setContent { SpyShieldRoot(initialIncidentId = incidentId) }
    }

    override fun onStart() { super.onStart(); screenMonitor.start(this) }
    override fun onStop() { screenMonitor.stop(); super.onStop() }
}

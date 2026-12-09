package io.spyshield.app.ui.screens

import android.app.KeyguardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.spyshield.app.data.IncidentEntity
import io.spyshield.app.ui.AppViewModel
import io.spyshield.app.ui.Routes
import io.spyshield.app.ui.components.Body
import io.spyshield.app.ui.components.InfoRow
import io.spyshield.app.ui.components.PrimaryButton
import io.spyshield.app.ui.components.SecondaryButton
import io.spyshield.app.ui.components.SectionTitle
import io.spyshield.app.ui.components.SpyCard
import io.spyshield.app.ui.components.SpyScaffold
import io.spyshield.app.ui.components.StatusPill
import io.spyshield.app.ui.components.SwitchRow
import io.spyshield.app.ui.components.color
import io.spyshield.app.ui.components.icon
import io.spyshield.app.ui.components.word
import io.spyshield.app.ui.theme.SpyColors
import io.spyshield.detection.Classification
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.PlatformCapabilities
import io.spyshield.detection.ThreatLevel
import java.text.DateFormat
import java.util.Date

fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

@Composable
fun DashboardScreen(vm: AppViewModel, nav: NavHostController, snack: SnackbarHostState) {
    val state by vm.protection.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val incidents by vm.incidents.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermissions() }
    val s = settings ?: return
    val ctx = LocalContext.current
    val secure = ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure
    val a = state.assessment
    val level = a.threatLevel

    SpyScaffold("SpyShield AI", snackbar = snack, actions = {
        IconButton({ nav.navigate(Routes.HISTORY) }) { Icon(Icons.Filled.History, "Incident history") }
        IconButton({ nav.navigate(Routes.NOTIFICATIONS) }) { Icon(Icons.Filled.Notifications, "Notification settings") }
        IconButton({ nav.navigate(Routes.PRIVACY) }) { Icon(Icons.Filled.Settings, "Privacy settings") }
    }) {
        // Hero status
        SpyCard(accent = level.color(), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            StatusPill("${level.word()} — ${a.classification.name.lowercase().replaceFirstChar { it.uppercase() }}", level.color(), level.icon())
            Text(if (s.emergencyMode) "Emergency Privacy Mode is on" else a.headline, style = MaterialTheme.typography.headlineMedium, color = SpyColors.Text)
            Body(a.meaning, muted = true)
            if (a.isCallActive) Body(a.calls.joinToString("\n") { it.label })
        }

        SwitchRow(
            "Protection", if (s.protectionEnabled) "On-device monitoring is running. Nothing is recorded or uploaded." else "Off. SpyShield only checks while this app is open.",
            s.protectionEnabled, { vm.setProtection(it) },
        )

        SectionTitle("Status")
        SpyCard {
            StatusRow("Device security", if (secure) "Screen lock set" else "No screen lock", if (secure) ThreatLevel.GREEN else ThreatLevel.YELLOW)
            StatusRow("Call monitoring", callMonitoringText(state.protectionRunning, perms.phoneState, a.isCallActive), if (state.protectionRunning && perms.phoneState) ThreatLevel.GREEN else ThreatLevel.YELLOW)
            val sr = a.monitorStatus[MonitorId.SCREEN_RECORDING]
            StatusRow(
                "Screen recording (SpyShield only)",
                when {
                    state.sdkInt < PlatformCapabilities.ANDROID_SCREEN_RECORDING_API -> "Not supported on this Android version"
                    a.screenCaptureActive -> "Capture confirmed by Android"
                    sr == MonitorStatus.AVAILABLE -> "Monitoring, none reported"
                    else -> "Monitoring starts when the app is visible"
                },
                when { a.screenCaptureActive -> ThreatLevel.RED; state.sdkInt < 35 || sr != MonitorStatus.AVAILABLE -> ThreatLevel.YELLOW; else -> ThreatLevel.GREEN },
            )
            StatusRow("Microphone privacy", if (state.captureClients > 0) "${state.captureClients} app(s) capturing audio now" else "No app capturing audio",
                if (state.captureClients > 0 && a.isCallActive) ThreatLevel.YELLOW else ThreatLevel.GREEN)
            Body("Camera: Android does not let apps see camera usage. Android 12+ shows a green dot when any app uses it.", muted = true)
        }

        SectionTitle("Recent security events")
        val recent = incidents.take(3)
        if (recent.isEmpty()) SpyCard { Body("No events recorded yet. Only events SpyShield actually observed appear here.", muted = true) }
        else recent.forEach { IncidentRow(it) { nav.navigate(Routes.detail(it.id)) } }
        SecondaryButton("View incident history", { nav.navigate(Routes.HISTORY) })

        SectionTitle("Recommendations")
        SpyCard { Recommendations.build(state, perms, s, secure).forEach { Body("• $it") } }

        SectionTitle("Protect")
        PrimaryButton("Live protection & quick actions", { nav.navigate(Routes.LIVE) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("WhatsApp", { nav.navigate(Routes.WHATSAPP) }, Modifier.weight(1f))
            SecondaryButton("Phone calls", { nav.navigate(Routes.CELLULAR) }, Modifier.weight(1f))
        }

        SectionTitle("What the colours mean")
        SpyCard {
            LegendRow(ThreatLevel.GREEN, "No supported recording indicators detected. This does not mean recording is impossible.")
            LegendRow(ThreatLevel.YELLOW, "Suspicious activity, or SpyShield cannot verify the situation (for example during any call). Recording is not confirmed.")
            LegendRow(ThreatLevel.RED, "Android or iOS explicitly reported that SpyShield's own screen is being captured or recorded.")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SecondaryButton("Subscription", { nav.navigate(Routes.SUBSCRIPTION) }, Modifier.weight(1f))
            Spacer(Modifier.padding(4.dp))
            SecondaryButton("Help", { nav.navigate(Routes.HELP) }, Modifier.weight(1f))
        }
        SecondaryButton("About & legal", { nav.navigate(Routes.ABOUT) })
    }
}

private fun callMonitoringText(running: Boolean, phone: Boolean, inCall: Boolean) = when {
    !running -> "Protection is off"
    !phone -> "Phone state permission needed"
    inCall -> "Call in progress"
    else -> "Watching for calls"
}

@Composable
fun StatusRow(label: String, value: String, level: ThreatLevel) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) { contentDescription = "$label: $value, ${level.word()}" }, verticalAlignment = Alignment.CenterVertically) {
        Icon(level.icon(), null, tint = level.color(), modifier = Modifier.size(22.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(label, color = SpyColors.Text, style = MaterialTheme.typography.bodyLarge)
            Text(value, color = SpyColors.Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LegendRow(level: ThreatLevel, text: String) = Row(verticalAlignment = Alignment.Top) {
    Icon(level.icon(), level.word(), tint = level.color(), modifier = Modifier.size(22.dp))
    Body("${level.word()}: $text", modifier = Modifier.padding(start = 10.dp))
}

@Composable
fun IncidentRow(e: IncidentEntity, onClick: () -> Unit) {
    val cls = Classification.valueOf(e.classification)
    val isAction = e.kind == "USER_ACTION"
    SpyCard(Modifier.clickable(onClick = onClick), accent = if (isAction) null else cls.color()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(if (isAction) "Your action" else cls.name.lowercase().replaceFirstChar { it.uppercase() } + if (e.phase == "RESOLVED") " (ended)" else "", if (isAction) SpyColors.Electric else cls.color(), cls.icon())
        }
        Body(e.evidence.take(160) + if (e.evidence.length > 160) "…" else "")
        Body(formatTime(e.timestamp), muted = true)
    }
}


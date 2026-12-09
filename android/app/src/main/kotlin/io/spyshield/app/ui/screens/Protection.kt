package io.spyshield.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.spyshield.app.ui.AppViewModel
import io.spyshield.app.ui.Routes
import io.spyshield.app.ui.components.Body
import io.spyshield.app.ui.components.InfoRow
import io.spyshield.app.ui.components.LimitationNote
import io.spyshield.app.ui.components.PrimaryButton
import io.spyshield.app.ui.components.SecondaryButton
import io.spyshield.app.ui.components.SectionTitle
import io.spyshield.app.ui.components.SpyCard
import io.spyshield.app.ui.components.SpyScaffold
import io.spyshield.app.ui.components.StatusPill
import io.spyshield.app.ui.components.SwitchRow
import io.spyshield.app.ui.components.color
import io.spyshield.app.ui.components.icon
import io.spyshield.app.ui.theme.SpyColors
import io.spyshield.detection.ActionSupport
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.PlatformCapabilities
import io.spyshield.detection.PrivacyAction
import io.spyshield.detection.Support
import io.spyshield.detection.ThreatLevel

private fun MonitorStatus.text() = when (this) {
    MonitorStatus.AVAILABLE -> "Active"
    MonitorStatus.UNSUPPORTED_OS -> "Not supported on this Android version"
    MonitorStatus.PERMISSION_DENIED -> "Permission needed"
    MonitorStatus.DISABLED_BY_USER -> "Off (your choice)"
    MonitorStatus.ERROR -> "Error — not monitoring"
}
private fun MonitorStatus.level() = when (this) {
    MonitorStatus.AVAILABLE -> ThreatLevel.GREEN
    MonitorStatus.DISABLED_BY_USER, MonitorStatus.UNSUPPORTED_OS -> ThreatLevel.YELLOW
    else -> ThreatLevel.YELLOW
}
private fun Support.word() = when (this) { Support.SUPPORTED -> "Supported"; Support.PARTIAL -> "Partly supported"; Support.UNSUPPORTED -> "Not possible" }

@Composable
fun LiveProtectionScreen(vm: AppViewModel, nav: NavHostController, snack: SnackbarHostState) {
    val state by vm.protection.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermissions() }
    val s = settings ?: return
    val a = state.assessment
    val caps = remember(state.sdkInt) { PlatformCapabilities.androidActions(state.sdkInt).associateBy { it.action } }

    SpyScaffold("Live protection", onBack = { nav.popBackStack() }, snackbar = snack) {
        SpyCard(accent = a.threatLevel.color()) {
            StatusPill(a.classification.name.lowercase().replaceFirstChar { it.uppercase() }, a.threatLevel.color(), a.threatLevel.icon())
            Body(a.headline)
            Body(a.meaning, muted = true)
            if (a.activeIndicators.isNotEmpty()) { Body("Active indicators:"); a.activeIndicators.forEach { Body("• ${it.label}") } }
        }

        SectionTitle("Monitors")
        SpyCard {
            MonitorId.values().forEach { id ->
                val st = a.monitorStatus[id] ?: if (state.protectionRunning) MonitorStatus.AVAILABLE else MonitorStatus.DISABLED_BY_USER
                io.spyshield.app.ui.screens.StatusRow(id.label, st.text(), st.level())
            }
            Body("Screen-recording detection only covers SpyShield's own windows and only reports while this app is visible.", muted = true)
        }

        SectionTitle("Quick actions")
        ActionButton(caps, PrivacyAction.MUTE_MICROPHONE, vm::muteMic)
        ActionButton(caps, PrivacyAction.DISABLE_CAMERA, vm::cameraPrivacy, "Open camera privacy settings")
        ActionButton(caps, PrivacyAction.END_CELLULAR_CALL, vm::endCall, enabled = a.calls.any { it.kind == io.spyshield.detection.CallKind.CELLULAR })
        ActionButton(caps, PrivacyAction.OPEN_WHATSAPP, vm::openWhatsApp)
        ActionButton(caps, PrivacyAction.WARN_OTHER_PARTY, vm::warnOtherParty)
        SpyCard {
            Body(PrivacyAction.SHOW_PRIVACY_WARNING.label + " — " + caps.getValue(PrivacyAction.SHOW_PRIVACY_WARNING).note, muted = true)
            Body("Privacy warning: do not discuss passwords, financial details or other sensitive information on a call you cannot verify.")
        }
        SectionTitle("Emergency privacy mode")
        SpyCard(accent = if (s.emergencyMode) SpyColors.Red else null) {
            Body(caps.getValue(PrivacyAction.EMERGENCY_PRIVACY_MODE).note, muted = true)
            SwitchRow("Emergency Privacy Mode", "Hides sensitive data in SpyShield, blocks screenshots of it, turns optional data sharing off and records a local event.", s.emergencyMode, { vm.setEmergency(it) })
            if (s.emergencyMode) {
                Body("Recommendation: end the call or move to a channel you trust. SpyShield cannot stop external recording.")
                SecondaryButton("Unmute microphone", vm::unmuteMic)
            }
        }
    }
}

@Composable
private fun ActionButton(caps: Map<PrivacyAction, ActionSupport>, action: PrivacyAction, onClick: () -> Unit, label: String? = null, enabled: Boolean = true) {
    val c = caps.getValue(action)
    SpyCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(c.support.word(), if (c.support == Support.SUPPORTED) SpyColors.Green else SpyColors.Yellow, if (c.support == Support.SUPPORTED) Icons.Filled.CheckCircle else Icons.Filled.Warning)
        }
        Body(c.note, muted = true)
        PrimaryButton(label ?: action.label, onClick, enabled = enabled)
        if (!enabled) Body("Available only while a cellular call is detected.", muted = true)
    }
}

@Composable
fun WhatsAppScreen(vm: AppViewModel, nav: NavHostController, snack: SnackbarHostState) {
    val state by vm.protection.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermissions() }
    val s = settings ?: return
    val wa = state.assessment.calls.firstOrNull { it.kind == io.spyshield.detection.CallKind.WHATSAPP }

    SpyScaffold("WhatsApp monitoring", onBack = { nav.popBackStack() }, snackbar = snack) {
        SpyCard {
            InfoRow("WhatsApp installed", if (state.whatsappInstalled) "Yes" else "Not found")
            InfoRow("Call notification access", if (perms.listenerEnabled) "Enabled" else "Off")
            InfoRow("Call status", wa?.label ?: if (perms.listenerEnabled && s.whatsappMonitoring) "No call detected" else "Unknown (not monitoring)")
        }
        SwitchRow("Detect WhatsApp call activity", "Needs notification access. Only the category of WhatsApp notifications is read — never message text, names or content.", s.whatsappMonitoring, { on -> vm.edit { it.whatsappMonitoring(on) } })
        if (s.whatsappMonitoring && !perms.listenerEnabled) PrimaryButton("Grant notification access", vm::openListenerSettings)
        SecondaryButton("Open WhatsApp", vm::openWhatsApp)
        SectionTitle("What this can and cannot do")
        LimitationNote("SpyShield cannot tell whether the other person is recording a WhatsApp call. WhatsApp's end-to-end encryption is not touched, WhatsApp's data is not read, and SpyShield cannot mute, hide your camera in, or end a WhatsApp call — use WhatsApp's own controls.")
        LimitationNote("Voice versus video cannot be determined reliably from a notification, so a call is reported as: \"Communication activity detected — call type unknown.\"")
        Body("The screen-recording signal on Android 15+ covers SpyShield's own windows, not WhatsApp's.", muted = true)
    }
}

@Composable
fun CellularScreen(vm: AppViewModel, nav: NavHostController, snack: SnackbarHostState) {
    val state by vm.protection.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermissions() }
    val a = state.assessment
    val cell = a.calls.firstOrNull { it.kind == io.spyshield.detection.CallKind.CELLULAR }

    SpyScaffold("Phone call protection", onBack = { nav.popBackStack() }, snackbar = snack) {
        SpyCard(accent = a.threatLevel.color()) {
            InfoRow("Call state", if (cell == null) "No cellular call" else if (cell.incoming == true) "Incoming call connected" else "Outgoing call connected")
            InfoRow("Phone state permission", if (perms.phoneState) "Granted" else "Not granted")
            InfoRow("Apps capturing audio", state.captureClients.toString())
            InfoRow("Privacy status", a.headline)
            Body("Audio activity from another app is a weak indicator. It does not prove that your call is being recorded.", muted = true)
        }
        if (!perms.phoneState) PrimaryButton("Allow phone state", vm::openAppSettings)
        SectionTitle("During a call")
        PrimaryButton("Mute microphone", vm::muteMic, enabled = cell != null)
        PrimaryButton("End call", vm::endCall, enabled = cell != null && perms.answerCalls, danger = true)
        if (!perms.answerCalls) Body("To end calls from SpyShield, allow the optional \"End-call\" permission in Permissions.", muted = true)
        SecondaryButton("Permissions", { nav.navigate(Routes.PERMISSIONS) })
        LimitationNote("Call content, phone numbers and contacts are never read. Mobile networks do not let apps see whether the other side is recording, so an active call is always shown as \"cannot be verified\".")
    }
}

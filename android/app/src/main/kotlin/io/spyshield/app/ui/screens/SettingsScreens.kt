package io.spyshield.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.spyshield.app.BuildConfig
import io.spyshield.app.CrashReporter
import io.spyshield.app.data.RetentionPolicy
import io.spyshield.app.ui.AppViewModel
import io.spyshield.app.ui.components.Body
import io.spyshield.app.ui.components.InfoRow
import io.spyshield.app.ui.components.LimitationNote
import io.spyshield.app.ui.components.PrimaryButton
import io.spyshield.app.ui.components.SecondaryButton
import io.spyshield.app.ui.components.SectionTitle
import io.spyshield.app.ui.components.SpyCard
import io.spyshield.app.ui.components.SpyScaffold
import io.spyshield.app.ui.components.SwitchRow
import io.spyshield.detection.Sensitivity
import kotlinx.coroutines.launch

/** Public legal pages. Replace the host with the production domain before release (see docs/PRODUCTION_READINESS.md). */
object LegalLinks {
    const val PRIVACY = "https://spyshield.example/privacy"
    const val TERMS = "https://spyshield.example/terms"
    const val SUPPORT_EMAIL = "support@spyshield.example"
}

@Composable
fun PrivacySettingsScreen(vm: AppViewModel, nav: NavHostController, snack: SnackbarHostState) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val s = settings ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    SpyScaffold("Privacy settings", onBack = { nav.popBackStack() }, snackbar = snack) {
        SectionTitle("On this device")
        SwitchRow("Hide SpyShield from screenshots", "Blocks screenshots of SpyShield. Trade-off: if capture is blocked outright, Android may not report it as a recording.", s.blockScreenshots, { v -> vm.edit { it.blockScreenshots(v) } })
        SwitchRow("Emergency Privacy Mode", "Hides sensitive data and turns optional data collection off.", s.emergencyMode, { vm.setEmergency(it) })
        SwitchRow("Scan for recorder / remote-access apps", "Looks only for a short, published list of known packages. Presence is a risk indicator, not proof.", s.appScan, { v -> vm.edit { it.appScan(v) } })
        SwitchRow("Foreground app awareness", "Requires usage access. Checks whether a known recorder app is in front during calls.", s.foregroundMonitoring, { v -> vm.edit { it.foregroundMonitoring(v) } })

        SectionTitle("Optional data sharing (all off by default)")
        SwitchRow("Privacy-preserving analytics", "Aggregate, anonymous app-health counters. Never call, audio, contact or app-inventory data.", s.analyticsConsent && !s.emergencyMode, { vm.consent(analytics = it) }, enabled = !s.emergencyMode)
        SwitchRow("Multi-device sync (Premium)", "Syncs incident summaries (time, classification, source) to your account. No evidence text or app names.", s.accountSyncConsent && !s.emergencyMode, { vm.consent(sync = it) }, enabled = !s.emergencyMode)
        SwitchRow("Online security assistant", "Sends only the classification and indicator categories of an event to an AI model when you ask a question.", s.assistantRemoteConsent && !s.emergencyMode, { vm.consent(assistant = it) }, enabled = !s.emergencyMode)
        if (s.emergencyMode) Body("Emergency Privacy Mode is on, so optional data sharing is paused.", muted = true)

        SectionTitle("Account")
        if (signedIn) {
            Body("You are signed in.")
            SecondaryButton("Sign out", vm::signOut)
            if (!confirmDelete) SecondaryButton("Delete account and server data", { confirmDelete = true })
            else { Body("This permanently deletes your account, entitlements, devices and synced data. Local history on this phone is kept until you delete it below."); PrimaryButton("Confirm account deletion", { vm.deleteAccount { ok -> error = if (ok) null else "Could not delete the account. Check your connection and try again." ; confirmDelete = false } }, danger = true) }
        } else {
            Body("An account is optional and only needed for Premium sync. Protection works without one.", muted = true)
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password (12+ characters)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Sign in", { vm.authenticate(false, email.trim(), password) { error = it } }, Modifier.weight(1f))
                SecondaryButton("Create account", { vm.authenticate(true, email.trim(), password) { error = it } }, Modifier.weight(1f))
            }
        }
        error?.let { Body(it) }

        SectionTitle("Your data")
        SecondaryButton("Export local incident data", {
            scope.launch {
                val json = vm.exportLocal()
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, json), "Export SpyShield data").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        })
        SecondaryButton("Delete local incident history", vm::deleteLocalData)
        Body("Stored locally in an encrypted database. Retention: ${RetentionPolicy.FREE_DAYS} days (Free) or ${RetentionPolicy.PREMIUM_DAYS} days (Premium).", muted = true)
    }
}

@Composable
fun NotificationSettingsScreen(vm: AppViewModel, nav: NavHostController) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val premium by vm.premium.collectAsStateWithLifecycle()
    val s = settings ?: return
    SpyScaffold("Notification settings", onBack = { nav.popBackStack() }) {
        if (!perms.notifications) { LimitationNote("Notifications are disabled for SpyShield. Alerts will still appear in the app and incident history."); PrimaryButton("Open app settings", vm::openAppSettings) }
        SectionTitle("Alert sensitivity")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sensitivity.values().forEach { v ->
                FilterChip(s.sensitivity == v, { vm.setSensitivity(v) }, { Text(v.name.lowercase().replaceFirstChar { it.uppercase() }) })
            }
        }
        Body(when (s.sensitivity) {
            Sensitivity.LOW -> "Fewer alerts: three different indicators must appear together during a call."
            Sensitivity.MEDIUM -> "Balanced: two different indicators must appear together during a call."
            Sensitivity.HIGH -> "More alerts: a single indicator during a call raises a Suspicious alert. Expect more false positives."
        }, muted = true)
        Body("Confirmed screen-capture alerts are always sent regardless of sensitivity.", muted = true)
        SwitchRow("Vibration", null, s.vibrate, { v -> vm.edit { it.vibrate(v) } })
        SwitchRow("Sound", null, s.sound, { v -> vm.edit { it.sound(v) } })
        SwitchRow("Alert when a call cannot be verified", "A gentle notice at the start of calls: \"Your call privacy status cannot be verified.\"", s.alertOnUnknownInCall, { v -> vm.edit { it.alertOnUnknownInCall(v) } })
        Body(if (premium) "Premium: custom notification options are unlocked." else "Premium adds custom notification schedules and per-indicator alert rules.", muted = true)
        SectionTitle("Reliability")
        Body("Some manufacturers stop background apps aggressively. If protection stops, exclude SpyShield from battery optimisation.", muted = true)
        SecondaryButton("Battery optimisation settings", vm::openBattery)
    }
}

@Composable
fun SubscriptionScreen(vm: AppViewModel, nav: NavHostController) {
    val billing by vm.billingState.collectAsStateWithLifecycle()
    val activity = LocalContext.current as android.app.Activity
    SpyScaffold("Subscription", onBack = { nav.popBackStack() }) {
        SpyCard { SectionTitle("Free"); listOf("Basic privacy dashboard", "Supported screen-capture alerts", "Basic incident history (${RetentionPolicy.FREE_DAYS} days)", "Essential privacy recommendations").forEach { Body("• $it") } }
        SpyCard { SectionTitle("Premium"); listOf("Extended incident history (${RetentionPolicy.PREMIUM_DAYS} days)", "Advanced supported threat indicators", "Custom notifications", "Detailed security reports", "Multi-device account sync", "Premium privacy education").forEach { Body("• $it") } }
        LimitationNote("Premium never unlocks detection that the operating system does not allow. Core safety alerts are always free.")
        if (billing.premium) Body("Premium is active. Manage or cancel it in Google Play > Payments & subscriptions.")
        if (!billing.connected) Body(billing.message ?: "Connecting to Google Play…", muted = true)
        billing.plans.forEach { p ->
            SpyCard { Body(p.title); Body("${p.price} · billing period ${p.period}", muted = true); PrimaryButton("Subscribe", { vm.buy(activity, p) }) }
        }
        if (billing.connected && billing.plans.isEmpty()) Body("No plans are available in this region or build yet.", muted = true)
        billing.message?.let { Body(it) }
        SecondaryButton("Restore purchases", vm::restorePurchases)
        Body("Prices are set in Google Play and shown in your currency. You can cancel any time in Google Play.", muted = true)
    }
}

@Composable
fun HelpScreen(vm: AppViewModel, nav: NavHostController) {
    val ctx = LocalContext.current
    val crash = remember { CrashReporter(ctx).lastCrash() }
    SpyScaffold("Help & support", onBack = { nav.popBackStack() }) {
        SectionTitle("Common questions")
        Faq("Can SpyShield tell if someone is recording my WhatsApp or phone call?", "No. Phones do not let apps see recording on the other person's device. SpyShield shows only signals the OS allows and labels everything else \"cannot be verified\".")
        Faq("What does a Red status mean?", "Android 15+ reported that SpyShield's own screen is being recorded, cast or mirrored. It says nothing about other apps.")
        Faq("Why is my status Yellow during a call?", "Because no app can verify the privacy of a call. It is not an accusation.")
        Faq("What should I do if I suspect recording?", "Stop discussing sensitive information, consider ending the call, and move to a channel you trust. Check your own device for screen recorders or casts.")
        Faq("Why can't SpyShield mute or end my WhatsApp call?", "Android does not allow one app to control another app's call. SpyShield opens WhatsApp so you can do it yourself.")
        Faq("Which Android versions are supported?", "Android 10+. Screen-recording detection needs Android 15+.")
        SectionTitle("Contact")
        SecondaryButton("Email support", {
            ctx.startActivity(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:${LegalLinks.SUPPORT_EMAIL}")).putExtra(Intent.EXTRA_SUBJECT, "SpyShield ${BuildConfig.VERSION_NAME} support").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        if (crash != null) {
            SectionTitle("Last crash (stored on this device only)")
            SpyCard { Body("A sanitized stack trace (no personal data) is available. Share it only if you wish.", muted = true)
                SecondaryButton("Share crash details", { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, crash), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
            }
        }
    }
}

@Composable
private fun Faq(q: String, a: String) = SpyCard { Body(q); Body(a, muted = true) }

@Composable
fun AboutScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    SpyScaffold("About & legal", onBack = { nav.popBackStack() }) {
        SpyCard {
            InfoRow("App", "SpyShield AI"); InfoRow("Version", BuildConfig.VERSION_NAME); InfoRow("Environment", BuildConfig.ENVIRONMENT)
            Body("Know when your privacy may be at risk.", muted = true)
        }
        LimitationNote("SpyShield reports signals that Android permits apps to observe. It cannot guarantee detection of recording, and \"Clear\" never means recording is impossible. It is not a substitute for legal advice or for protecting yourself with caution.")
        SecondaryButton("Privacy policy", { open(ctx, LegalLinks.PRIVACY) })
        SecondaryButton("Terms of service", { open(ctx, LegalLinks.TERMS) })
        Body("SpyShield never records conversations, captures WhatsApp audio or video, reads messages, uses accessibility services, or uploads call information. It processes personal data in line with applicable data protection law, including the Nigeria Data Protection Act 2023.", muted = true)
        Body("WhatsApp is a trademark of its owner. SpyShield is not affiliated with or endorsed by WhatsApp.", muted = true)
    }
}

private fun open(ctx: android.content.Context, url: String) =
    ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

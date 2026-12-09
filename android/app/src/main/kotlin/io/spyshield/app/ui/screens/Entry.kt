package io.spyshield.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.spyshield.app.ui.AppViewModel
import io.spyshield.app.ui.Routes
import io.spyshield.app.ui.components.Body
import io.spyshield.app.ui.components.PrimaryButton
import io.spyshield.app.ui.components.SecondaryButton
import io.spyshield.app.ui.components.SpyCard
import io.spyshield.app.ui.components.SpyScaffold
import io.spyshield.app.ui.components.StatusPill
import io.spyshield.app.ui.goTop
import io.spyshield.app.ui.theme.SpyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(vm: AppViewModel, nav: NavHostController, incidentId: String?) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(settings?.onboardingDone) {
        val s = settings ?: return@LaunchedEffect
        delay(900)
        when {
            !s.onboardingDone -> nav.goTop(Routes.ONBOARDING)
            incidentId != null -> { nav.goTop(Routes.DASHBOARD); nav.navigate(Routes.alert(incidentId)) }
            else -> nav.goTop(Routes.DASHBOARD)
        }
    }
    Box(Modifier.fillMaxSize().background(SpyColors.Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Security, "SpyShield AI logo", tint = SpyColors.Electric, modifier = Modifier.size(96.dp))
            Text("SpyShield AI", style = MaterialTheme.typography.headlineLarge, color = SpyColors.Text)
            Text("Know when your privacy may be at risk.", color = SpyColors.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        }
    }
}

private data class OnboardingPage(val title: String, val body: String)

private val pages = listOf(
    OnboardingPage("Honest privacy visibility", "SpyShield shows the privacy signals your phone's operating system lets an app see — and tells you clearly when something cannot be seen."),
    OnboardingPage("What it can detect", "On Android 15+, the OS tells SpyShield when its own screen is being recorded or cast. It can also see call start/end, and some weak indicators around calls. These are labelled Confirmed, Suspicious, Unknown or Clear."),
    OnboardingPage("What it cannot do", "No app can detect whether someone else is recording a WhatsApp or phone call on their device, and SpyShield cannot mute, end or inspect other apps' calls. It never records audio, reads messages or uploads call information."),
)

@Composable
fun OnboardingScreen(vm: AppViewModel, nav: NavHostController) {
    val pager = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    SpyScaffold("Welcome") {
        Box(Modifier.fillMaxWidth().height(360.dp)) {
            HorizontalPager(pager) { i ->
                SpyCard(Modifier.padding(4.dp)) {
                    Text(pages[i].title, style = MaterialTheme.typography.headlineMedium, color = SpyColors.Text)
                    Spacer(Modifier.height(4.dp))
                    Text(pages[i].body, style = MaterialTheme.typography.bodyLarge, color = SpyColors.Muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(pages.size) { i ->
                Box(Modifier.padding(4.dp).size(if (pager.currentPage == i) 12.dp else 8.dp).background(if (pager.currentPage == i) SpyColors.Electric else SpyColors.Outline, CircleShape))
            }
        }
        if (pager.currentPage < pages.lastIndex) PrimaryButton("Next", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } })
        else PrimaryButton("Continue", { nav.navigate(Routes.PERMISSIONS) })
        SecondaryButton("Skip", { nav.navigate(Routes.PERMISSIONS) })
    }
}

@Composable
fun PermissionsScreen(vm: AppViewModel, nav: NavHostController) {
    val perms by vm.permissions.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshPermissions() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refreshPermissions() }

    SpyScaffold("Permissions", onBack = { nav.popBackStack() }) {
        Body("Every permission is optional and explained. SpyShield keeps working with what you allow and tells you what it cannot see.", muted = true)
        PermCard("Phone state", "Lets SpyShield know when a cellular call starts and ends. It does not read numbers, contacts, call logs or audio.", perms.phoneState, "Allow") {
            launcher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE))
        }
        PermCard("Notifications", "Needed to show alerts when a privacy indicator changes.", perms.notifications, "Allow") {
            if (Build.VERSION.SDK_INT >= 33) launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) else vm.openAppSettings()
        }
        PermCard("End-call quick action (optional)", "Allows the \"End call\" button to hang up a cellular call. It cannot end WhatsApp calls.", perms.answerCalls, "Allow") {
            launcher.launch(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS))
        }
        PermCard("WhatsApp call awareness (optional)", "Opens Android's notification-access screen. If you enable it, SpyShield only looks at whether WhatsApp shows an ongoing call notification. It never reads message text, names or content, and cannot tell voice from video.", perms.listenerEnabled, "Open settings") {
            vm.openListenerSettings()
        }
        PermCard("Foreground app awareness (optional)", "Opens Android's usage-access screen. During calls SpyShield checks whether a known recorder or remote-access app is in front. Nothing is stored.", perms.usageAccess, "Open settings") {
            vm.openUsageSettings()
        }
        PrimaryButton("Continue", { vm.completeOnboarding(); nav.goTop(Routes.DASHBOARD) })
    }
}

@Composable
private fun PermCard(title: String, why: String, granted: Boolean, action: String, onClick: () -> Unit) {
    SpyCard(accent = if (granted) SpyColors.Green else null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = SpyColors.Text, modifier = Modifier.weight(1f))
            StatusPill(if (granted) "Granted" else "Not granted", if (granted) SpyColors.Green else SpyColors.Yellow,
                if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning)
        }
        Body(why, muted = true)
        if (!granted) SecondaryButton(action, onClick)
    }
}

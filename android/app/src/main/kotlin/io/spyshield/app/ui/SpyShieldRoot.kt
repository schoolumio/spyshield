package io.spyshield.app.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.spyshield.app.ui.screens.AboutScreen
import io.spyshield.app.ui.screens.CellularScreen
import io.spyshield.app.ui.screens.DashboardScreen
import io.spyshield.app.ui.screens.HelpScreen
import io.spyshield.app.ui.screens.IncidentDetailScreen
import io.spyshield.app.ui.screens.IncidentHistoryScreen
import io.spyshield.app.ui.screens.LiveProtectionScreen
import io.spyshield.app.ui.screens.NotificationSettingsScreen
import io.spyshield.app.ui.screens.OnboardingScreen
import io.spyshield.app.ui.screens.PermissionsScreen
import io.spyshield.app.ui.screens.PrivacySettingsScreen
import io.spyshield.app.ui.screens.SplashScreen
import io.spyshield.app.ui.screens.SubscriptionScreen
import io.spyshield.app.ui.screens.ThreatAlertScreen
import io.spyshield.app.ui.screens.WhatsAppScreen
import io.spyshield.app.ui.theme.SpyShieldTheme

object Routes {
    const val SPLASH = "splash"; const val ONBOARDING = "onboarding"; const val PERMISSIONS = "permissions"
    const val DASHBOARD = "dashboard"; const val LIVE = "live"; const val WHATSAPP = "whatsapp"; const val CELLULAR = "cellular"
    const val ALERT = "alert/{id}"; const val HISTORY = "history"; const val DETAIL = "incident/{id}"
    const val PRIVACY = "privacy"; const val NOTIFICATIONS = "notifications"; const val SUBSCRIPTION = "subscription"
    const val HELP = "help"; const val ABOUT = "about"
    fun alert(id: String) = "alert/$id"; fun detail(id: String) = "incident/$id"
}

@Composable
fun SpyShieldRoot(initialIncidentId: String?) {
    SpyShieldTheme {
        val nav = rememberNavController()
        val vm: AppViewModel = hiltViewModel()
        val snack = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
        NavHost(nav, startDestination = Routes.SPLASH) {
            composable(Routes.SPLASH) { SplashScreen(vm, nav, initialIncidentId) }
            composable(Routes.ONBOARDING) { OnboardingScreen(vm, nav) }
            composable(Routes.PERMISSIONS) { PermissionsScreen(vm, nav) }
            composable(Routes.DASHBOARD) { DashboardScreen(vm, nav, snack) }
            composable(Routes.LIVE) { LiveProtectionScreen(vm, nav, snack) }
            composable(Routes.WHATSAPP) { WhatsAppScreen(vm, nav, snack) }
            composable(Routes.CELLULAR) { CellularScreen(vm, nav, snack) }
            composable(Routes.ALERT, listOf(navArgument("id") { type = NavType.StringType })) { ThreatAlertScreen(vm, nav, it.arguments?.getString("id").orEmpty(), snack) }
            composable(Routes.HISTORY) { IncidentHistoryScreen(vm, nav) }
            composable(Routes.DETAIL, listOf(navArgument("id") { type = NavType.StringType })) { IncidentDetailScreen(vm, nav, it.arguments?.getString("id").orEmpty()) }
            composable(Routes.PRIVACY) { PrivacySettingsScreen(vm, nav, snack) }
            composable(Routes.NOTIFICATIONS) { NotificationSettingsScreen(vm, nav) }
            composable(Routes.SUBSCRIPTION) { SubscriptionScreen(vm, nav) }
            composable(Routes.HELP) { HelpScreen(vm, nav) }
            composable(Routes.ABOUT) { AboutScreen(nav) }
        }
    }
}

fun NavHostController.goTop(route: String) = navigate(route) { popUpTo(0) { inclusive = true }; launchSingleTop = true }

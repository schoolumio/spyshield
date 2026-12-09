package io.spyshield.app.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.spyshield.app.actions.ActionResult
import io.spyshield.app.actions.PrivacyActions
import io.spyshield.app.billing.BillingRepository
import io.spyshield.app.billing.Plan
import io.spyshield.app.data.AppSettings
import io.spyshield.app.data.IncidentEntity
import io.spyshield.app.data.IncidentRepository
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.data.toEvent
import io.spyshield.app.monitor.ForegroundAppMonitor
import io.spyshield.app.network.ApiClient
import io.spyshield.app.network.ApiResult
import io.spyshield.app.protection.ProtectionCoordinator
import io.spyshield.app.protection.remoteAssistantAllowed
import io.spyshield.app.service.ProtectionService
import io.spyshield.detection.DetectionEvent
import io.spyshield.detection.EventExplainer
import io.spyshield.detection.AssistantGuard
import io.spyshield.detection.Sensitivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class PermissionSnapshot(
    val phoneState: Boolean = false,
    val answerCalls: Boolean = false,
    val notifications: Boolean = false,
    val listenerEnabled: Boolean = false,
    val usageAccess: Boolean = false,
)

data class AssistantReply(val text: String, val usedNetwork: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppViewModel @Inject constructor(
    private val app: Application,
    private val settingsRepo: SettingsRepository,
    private val incidentRepo: IncidentRepository,
    private val coordinator: ProtectionCoordinator,
    private val actions: PrivacyActions,
    private val billing: BillingRepository,
    private val api: ApiClient,
) : AndroidViewModel(app) {

    val settings: StateFlow<AppSettings?> = settingsRepo.settings.map<AppSettings, AppSettings?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val protection = coordinator.state
    val billingState = billing.state
    val premium: StateFlow<Boolean> = billing.state.map { it.premium }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val incidents: StateFlow<List<IncidentEntity>> = settingsRepo.settings.map { it.premiumCached }.distinctUntilChanged()
        .flatMapLatest { p -> incidentRepo.observe(p || premium.value) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions = _permissions.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _signedIn = MutableStateFlow(api.isSignedIn())
    val signedIn = _signedIn.asStateFlow()

    init { billing.connect() }

    fun refreshPermissions() {
        fun granted(p: String) = ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED
        _permissions.value = PermissionSnapshot(
            phoneState = granted(Manifest.permission.READ_PHONE_STATE),
            answerCalls = granted(Manifest.permission.ANSWER_PHONE_CALLS),
            notifications = NotificationManagerCompat.from(app).areNotificationsEnabled(),
            listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(app).contains(app.packageName),
            usageAccess = ForegroundAppMonitor(app, coordinator, System::currentTimeMillis).hasAccess(),
        )
    }

    // ---- settings ----
    fun edit(block: (SettingsRepository.MutablePrefs) -> Unit) = viewModelScope.launch { settingsRepo.update(block) }
    fun completeOnboarding() = edit { it.onboardingDone(true) }

    fun setProtection(enabled: Boolean) {
        edit { it.protectionEnabled(enabled) }
        if (enabled) ProtectionService.start(app) else ProtectionService.stop(app)
    }
    fun setSensitivity(s: Sensitivity) = edit { it.sensitivity(s) }
    fun setEmergency(on: Boolean) = coordinator.setEmergencyMode(on)

    fun consent(analytics: Boolean? = null, sync: Boolean? = null, assistant: Boolean? = null) {
        val now = System.currentTimeMillis()
        edit { p ->
            analytics?.let { p.analyticsConsent(it, now) }
            sync?.let { p.accountSyncConsent(it, now) }
            assistant?.let { p.assistantRemoteConsent(it, now) }
        }
        if (api.isSignedIn()) viewModelScope.launch(Dispatchers.IO) {
            val s = settingsRepo.settingsNow()
            api.putConsents(io.spyshield.app.network.Consents(s.analyticsConsent, s.accountSyncConsent, s.assistantRemoteConsent))
        }
    }

    // ---- actions ----
    private fun report(r: ActionResult) { _messages.tryEmit(r.message) }
    fun muteMic() = report(actions.muteMicrophone())
    fun unmuteMic() = actions.unmuteMicrophone()
    fun cameraPrivacy() = report(actions.openCameraPrivacy())
    fun endCall() = report(actions.endCellularCall())
    fun openWhatsApp() = report(actions.openWhatsApp())
    fun warnOtherParty() = report(actions.warnOtherParty())
    fun openListenerSettings() = actions.openNotificationListenerSettings()
    fun openUsageSettings() = actions.openUsageAccessSettings()
    fun openAppSettings() = actions.openAppSettings()
    fun openBattery() = actions.openBatteryOptimizationSettings()

    // ---- incidents & data ----
    suspend fun incident(id: String): IncidentEntity? = incidentRepo.get(id)
    suspend fun exportLocal(): String = incidentRepo.exportJson()
    fun deleteLocalData() = viewModelScope.launch { incidentRepo.deleteAll(); _messages.tryEmit("All local incident history was deleted.") }

    // ---- assistant: local grounded explanation first; optional remote model only with consent ----
    suspend fun ask(event: DetectionEvent, question: String?): AssistantReply {
        val local = EventExplainer.explain(event).let {
            it.summary + "\n\n" + it.whatItMeans + "\n\nWhat this does NOT mean: " + it.whatItDoesNotMean +
                "\n\nSuggested steps:\n" + it.nextSteps.joinToString("\n") { s -> "• $s" }
        }
        val s = settingsRepo.settingsNow()
        if (question == null || !s.remoteAssistantAllowed || !api.isSignedIn()) return AssistantReply(local, false)
        val res = withContext(Dispatchers.IO) {
            // Only classification metadata leaves the device: no evidence text, app names or call details.
            api.explain(event.classification.name, event.source.name, event.phase.name, event.indicators.map { it.name }, question)
        }
        return when (res) {
            is ApiResult.Ok -> if (AssistantGuard.isAcceptable(event.classification, res.value.answer)) AssistantReply(res.value.answer, true) else AssistantReply(local, false)
            else -> AssistantReply(local, false)
        }
    }

    // ---- account ----
    fun authenticate(register: Boolean, email: String, password: String, done: (String?) -> Unit) = viewModelScope.launch(Dispatchers.IO) {
        val r = if (register) api.register(email, password) else api.login(email, password)
        _signedIn.value = api.isSignedIn()
        done(when (r) { is ApiResult.Ok -> null; is ApiResult.Offline -> "You appear to be offline. On-device protection is unaffected."; is ApiResult.Failure -> "Could not sign in (${r.code})." })
    }
    fun signOut() = viewModelScope.launch(Dispatchers.IO) { api.logout(); _signedIn.value = false }
    fun deleteAccount(done: (Boolean) -> Unit) = viewModelScope.launch(Dispatchers.IO) {
        val r = api.deleteAccount(); _signedIn.value = api.isSignedIn(); done(r is ApiResult.Ok)
    }

    // ---- billing ----
    fun buy(activity: Activity, plan: Plan) = billing.purchase(activity, plan)
    fun restorePurchases() = viewModelScope.launch(Dispatchers.IO) { billing.restore() }
}

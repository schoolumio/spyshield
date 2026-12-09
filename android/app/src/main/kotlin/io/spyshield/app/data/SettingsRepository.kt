package io.spyshield.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.spyshield.detection.Sensitivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** All user-controlled settings. Defaults are privacy-preserving: optional data sharing is OFF. */
data class AppSettings(
    val onboardingDone: Boolean = false,
    val protectionEnabled: Boolean = false,
    val sensitivity: Sensitivity = Sensitivity.MEDIUM,
    val vibrate: Boolean = true,
    val sound: Boolean = false,
    val alertOnUnknownInCall: Boolean = true,
    val whatsappMonitoring: Boolean = false,
    val foregroundMonitoring: Boolean = false,
    val appScan: Boolean = true,
    val blockScreenshots: Boolean = false,
    val emergencyMode: Boolean = false,
    val analyticsConsent: Boolean = false,
    val assistantRemoteConsent: Boolean = false,
    val accountSyncConsent: Boolean = false,
    val consentRecordedAt: Long = 0L,
    val premiumCached: Boolean = false,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("spyshield_settings")

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.dataStore)

    val settings: Flow<AppSettings> = store.data.map { p ->
        val d = AppSettings()
        AppSettings(
            onboardingDone = p[ONBOARDING] ?: d.onboardingDone,
            protectionEnabled = p[PROTECTION] ?: d.protectionEnabled,
            sensitivity = p[SENSITIVITY]?.let { runCatching { Sensitivity.valueOf(it) }.getOrNull() } ?: d.sensitivity,
            vibrate = p[VIBRATE] ?: d.vibrate,
            sound = p[SOUND] ?: d.sound,
            alertOnUnknownInCall = p[ALERT_UNKNOWN] ?: d.alertOnUnknownInCall,
            whatsappMonitoring = p[WHATSAPP] ?: d.whatsappMonitoring,
            foregroundMonitoring = p[FOREGROUND] ?: d.foregroundMonitoring,
            appScan = p[APP_SCAN] ?: d.appScan,
            blockScreenshots = p[BLOCK_SHOTS] ?: d.blockScreenshots,
            emergencyMode = p[EMERGENCY] ?: d.emergencyMode,
            analyticsConsent = p[ANALYTICS] ?: d.analyticsConsent,
            assistantRemoteConsent = p[ASSISTANT] ?: d.assistantRemoteConsent,
            accountSyncConsent = p[SYNC] ?: d.accountSyncConsent,
            consentRecordedAt = p[CONSENT_AT] ?: d.consentRecordedAt,
            premiumCached = p[PREMIUM] ?: d.premiumCached,
        )
    }

    suspend fun settingsNow(): AppSettings = settings.first()
    suspend fun update(block: (MutablePrefs) -> Unit) = store.edit { block(MutablePrefs(it)) }
    suspend fun clear() = store.edit { it.clear() }

    class MutablePrefs(private val p: androidx.datastore.preferences.core.MutablePreferences) {
        fun onboardingDone(v: Boolean) { p[ONBOARDING] = v }
        fun protectionEnabled(v: Boolean) { p[PROTECTION] = v }
        fun sensitivity(v: Sensitivity) { p[SENSITIVITY] = v.name }
        fun vibrate(v: Boolean) { p[VIBRATE] = v }
        fun sound(v: Boolean) { p[SOUND] = v }
        fun alertOnUnknownInCall(v: Boolean) { p[ALERT_UNKNOWN] = v }
        fun whatsappMonitoring(v: Boolean) { p[WHATSAPP] = v }
        fun foregroundMonitoring(v: Boolean) { p[FOREGROUND] = v }
        fun appScan(v: Boolean) { p[APP_SCAN] = v }
        fun blockScreenshots(v: Boolean) { p[BLOCK_SHOTS] = v }
        fun emergencyMode(v: Boolean) { p[EMERGENCY] = v }
        fun analyticsConsent(v: Boolean, now: Long) { p[ANALYTICS] = v; p[CONSENT_AT] = now }
        fun assistantRemoteConsent(v: Boolean, now: Long) { p[ASSISTANT] = v; p[CONSENT_AT] = now }
        fun accountSyncConsent(v: Boolean, now: Long) { p[SYNC] = v; p[CONSENT_AT] = now }
        fun premiumCached(v: Boolean) { p[PREMIUM] = v }
    }

    companion object {
        fun storeFor(context: Context): DataStore<Preferences> = context.dataStore
        private val ONBOARDING = booleanPreferencesKey("onboarding_done")
        private val PROTECTION = booleanPreferencesKey("protection_enabled")
        private val SENSITIVITY = stringPreferencesKey("sensitivity")
        private val VIBRATE = booleanPreferencesKey("vibrate")
        private val SOUND = booleanPreferencesKey("sound")
        private val ALERT_UNKNOWN = booleanPreferencesKey("alert_unknown_in_call")
        private val WHATSAPP = booleanPreferencesKey("whatsapp_monitoring")
        private val FOREGROUND = booleanPreferencesKey("foreground_monitoring")
        private val APP_SCAN = booleanPreferencesKey("app_scan")
        private val BLOCK_SHOTS = booleanPreferencesKey("block_screenshots")
        private val EMERGENCY = booleanPreferencesKey("emergency_mode")
        private val ANALYTICS = booleanPreferencesKey("analytics_consent")
        private val ASSISTANT = booleanPreferencesKey("assistant_remote_consent")
        private val SYNC = booleanPreferencesKey("account_sync_consent")
        private val CONSENT_AT = longPreferencesKey("consent_recorded_at")
        private val PREMIUM = booleanPreferencesKey("premium_cached")
    }
}

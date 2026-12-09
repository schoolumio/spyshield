package io.spyshield.app

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.spyshield.app.data.AppSettings
import io.spyshield.app.data.IncidentRepository
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.data.SpyShieldDatabase
import io.spyshield.app.protection.AlertSink
import io.spyshield.app.protection.ProtectionCoordinator
import io.spyshield.detection.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Real Room (in-memory) + real DataStore + real engine; only the notification sink is a fake. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CoordinatorIntegrationTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: SpyShieldDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var repo: IncidentRepository
    private val alerts = mutableListOf<DetectionEvent>()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private var now = 1_700_000_000_000L
    private var n = 0
    private lateinit var coordinator: ProtectionCoordinator

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, SpyShieldDatabase::class.java).allowMainThreadQueries().setQueryExecutor { it.run() }.setTransactionExecutor { it.run() }.build()
        repo = IncidentRepository(db.incidents())
        settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { tmp.newFile("s.preferences_pb") })
        coordinator = ProtectionCoordinator(scope, settings, repo, AlertSink { e, _ -> alerts += e }, 35, "Android 15 (API 35)", { now }, { "id-${++n}" })
    }
    @After fun tearDown() = db.close()

    @Test fun os_screen_capture_report_is_persisted_alerted_and_red() = scope.runTest {
        coordinator.emit(Signal.ScreenCaptureState(now, true, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK))
        advanceUntilIdle()
        assertEquals(ThreatLevel.RED, coordinator.state.value.assessment.threatLevel)
        assertEquals(1, alerts.size); assertEquals(Classification.CONFIRMED, alerts[0].classification)
        val stored = repo.get(alerts[0].id)!!
        assertEquals("CONFIRMED", stored.classification); assertEquals("ANDROID_SCREEN_RECORDING_CALLBACK", stored.source)
        assertEquals("Android 15 (API 35)", stored.osVersion)
    }

    @Test fun resolving_capture_stores_a_resolved_event_without_alerting() = scope.runTest {
        coordinator.emit(Signal.ScreenCaptureState(now, true, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK))
        advanceUntilIdle()
        coordinator.emit(Signal.ScreenCaptureState(now, false, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK))
        advanceUntilIdle()
        assertEquals(1, alerts.size)
        assertEquals(2, repo.count())
        assertEquals(ThreatLevel.GREEN, coordinator.state.value.assessment.threatLevel)
    }

    @Test fun cellular_call_is_unknown_and_whatsapp_audio_baseline_avoids_false_positive() = scope.runTest {
        coordinator.onWhatsAppCall(true)
        advanceUntilIdle()
        assertEquals(Classification.UNKNOWN, coordinator.state.value.assessment.classification)
        coordinator.onAudioCaptureClients(1) // WhatsApp itself
        advanceUntilIdle()
        assertTrue(coordinator.state.value.assessment.activeIndicators.isEmpty())
        coordinator.onAudioCaptureClients(2) // plus another client
        advanceUntilIdle()
        assertTrue(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE in coordinator.state.value.assessment.activeIndicators)
        assertEquals(Classification.UNKNOWN, coordinator.state.value.assessment.classification) // one indicator at MEDIUM is not enough
    }

    @Test fun route_change_outside_a_call_is_ignored() = scope.runTest {
        coordinator.onAudioRouteChanged("Audio device connected: Bluetooth")
        advanceUntilIdle()
        assertEquals(Classification.CLEAR, coordinator.state.value.assessment.classification)
    }

    @Test fun two_indicators_in_a_call_become_suspicious_never_confirmed() = scope.runTest {
        coordinator.emit(Signal.CallState(now, CallKind.CELLULAR, true))
        advanceUntilIdle()
        coordinator.onAudioCaptureClients(1)
        advanceUntilIdle()
        coordinator.onAudioRouteChanged("Audio device connected: USB")
        advanceUntilIdle()
        assertEquals(Classification.SUSPICIOUS, coordinator.state.value.assessment.classification)
        assertTrue(alerts.any { it.classification == Classification.SUSPICIOUS })
        assertTrue(alerts.none { it.classification == Classification.CONFIRMED })
    }

    @Test fun emergency_mode_records_local_event_and_updates_state() = scope.runTest {
        coordinator.setEmergencyMode(true)
        advanceUntilIdle()
        assertTrue(coordinator.state.value.emergencyMode)
        assertTrue(settings.settings.first().emergencyMode)
        val all = db.incidents().all()
        assertEquals(1, all.size); assertEquals("USER_ACTION", all[0].kind)
        assertTrue(all[0].evidence.contains("Emergency Privacy Mode"))
    }

    @Test fun revoked_permission_surfaces_as_unknown_not_clear() = scope.runTest {
        coordinator.emit(Signal.Coverage(now, MonitorId.CALL_STATE, MonitorStatus.PERMISSION_DENIED))
        advanceUntilIdle()
        assertEquals(Classification.UNKNOWN, coordinator.state.value.assessment.classification)
    }

    @Test fun export_json_contains_stored_events_and_escapes_text() = scope.runTest {
        coordinator.emit(Signal.ScreenCaptureState(now, true, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK))
        advanceUntilIdle()
        val json = repo.exportJson()
        assertTrue(json.startsWith("[{") && json.endsWith("}]"))
        assertTrue(json.contains("\"classification\":\"CONFIRMED\""))
        org.json.JSONArray(json) // must parse
    }

    @Test fun retention_purge_removes_expired_events() = scope.runTest {
        coordinator.emit(Signal.ScreenCaptureState(now, true, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK))
        advanceUntilIdle()
        assertEquals(0, repo.purgeExpired(false, now + 10L * 24 * 3600 * 1000))
        assertEquals(1, repo.purgeExpired(false, now + 31L * 24 * 3600 * 1000))
    }

    @Test fun settings_roundtrip_and_defaults() = scope.runTest {
        assertEquals(AppSettings(), settings.settings.first())
        settings.update { it.sensitivity(Sensitivity.HIGH); it.protectionEnabled(true); it.analyticsConsent(true, 5L) }
        val s = settings.settings.first()
        assertEquals(Sensitivity.HIGH, s.sensitivity); assertTrue(s.protectionEnabled); assertTrue(s.analyticsConsent); assertEquals(5L, s.consentRecordedAt)
        settings.clear(); assertEquals(AppSettings(), settings.settings.first())
    }
}

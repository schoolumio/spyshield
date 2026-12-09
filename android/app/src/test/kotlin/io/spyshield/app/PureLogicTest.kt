package io.spyshield.app

import android.telephony.TelephonyManager
import io.spyshield.app.data.AppSettings
import io.spyshield.app.data.RetentionPolicy
import io.spyshield.app.monitor.AppCatalog
import io.spyshield.app.monitor.AppRole
import io.spyshield.app.monitor.AudioCaptureRule
import io.spyshield.app.monitor.CallStateTracker
import io.spyshield.app.monitor.WhatsAppNotificationClassifier
import io.spyshield.app.notify.AlertText
import io.spyshield.app.protection.AlertPolicy
import io.spyshield.app.protection.analyticsAllowed
import io.spyshield.app.protection.remoteAssistantAllowed
import io.spyshield.app.protection.syncAllowed
import io.spyshield.detection.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PureLogicTest {
    private fun event(c: Classification, phase: Phase = Phase.RAISED, ctx: String? = null) =
        DetectionEvent("id", 1L, DetectionSource.ENGINE, "Android 15", ctx, c, phase, Confidence.NONE, "e", "a")

    // ---- notification logic ----
    @Test fun alertPolicy_confirmed_and_suspicious_always_alert() {
        assertTrue(AlertPolicy.shouldAlert(event(Classification.CONFIRMED), AppSettings()))
        assertTrue(AlertPolicy.shouldAlert(event(Classification.SUSPICIOUS), AppSettings()))
    }
    @Test fun alertPolicy_resolved_and_clear_never_alert() {
        assertFalse(AlertPolicy.shouldAlert(event(Classification.CONFIRMED, Phase.RESOLVED), AppSettings()))
        assertFalse(AlertPolicy.shouldAlert(event(Classification.CLEAR), AppSettings()))
    }
    @Test fun alertPolicy_unknown_only_in_call_and_when_enabled() {
        assertTrue(AlertPolicy.shouldAlert(event(Classification.UNKNOWN, ctx = "Cellular call"), AppSettings()))
        assertFalse(AlertPolicy.shouldAlert(event(Classification.UNKNOWN, ctx = null), AppSettings()))
        assertFalse(AlertPolicy.shouldAlert(event(Classification.UNKNOWN, ctx = "Cellular call"), AppSettings(alertOnUnknownInCall = false)))
    }
    @Test fun alertText_matches_mandated_wording_and_never_overclaims() {
        assertEquals("Screen capture activity detected affecting SpyShield.", AlertText.body(event(Classification.CONFIRMED)))
        assertTrue(AlertText.body(event(Classification.SUSPICIOUS)).contains("not confirmed"))
        assertEquals("Your call privacy status cannot be verified. Exercise caution when sharing sensitive information.", AlertText.body(event(Classification.UNKNOWN)))
        assertFalse(AlertText.body(event(Classification.SUSPICIOUS)).contains("is being recorded"))
    }

    // ---- WhatsApp notification classifier ----
    @Test fun whatsapp_only_ongoing_call_category_from_whatsapp_counts() {
        assertTrue(WhatsAppNotificationClassifier.isCallNotification("com.whatsapp", "call", true))
        assertTrue(WhatsAppNotificationClassifier.isCallNotification("com.whatsapp.w4b", "call", true))
        assertFalse(WhatsAppNotificationClassifier.isCallNotification("com.whatsapp", "msg", true))
        assertFalse(WhatsAppNotificationClassifier.isCallNotification("com.whatsapp", "call", false))
        assertFalse(WhatsAppNotificationClassifier.isCallNotification("com.other", "call", true))
        assertFalse(WhatsAppNotificationClassifier.isCallNotification("com.whatsapp", null, true))
    }

    // ---- telephony ----
    @Test fun callTracker_outgoing_then_end() {
        val sink = RecordingSink(); var t = 0L
        val tr = CallStateTracker(sink) { ++t }
        tr.onState(TelephonyManager.CALL_STATE_OFFHOOK)
        tr.onState(TelephonyManager.CALL_STATE_IDLE)
        val calls = sink.signals.filterIsInstance<Signal.CallState>()
        assertEquals(2, calls.size)
        assertTrue(calls[0].active); assertEquals(false, calls[0].incoming)
        assertFalse(calls[1].active)
    }
    @Test fun callTracker_incoming_ring_then_answer() {
        val sink = RecordingSink(); val tr = CallStateTracker(sink) { 1L }
        tr.onState(TelephonyManager.CALL_STATE_RINGING)
        tr.onState(TelephonyManager.CALL_STATE_OFFHOOK)
        assertEquals(true, (sink.signals.single() as Signal.CallState).incoming)
    }
    @Test fun callTracker_missed_call_emits_nothing() {
        val sink = RecordingSink(); val tr = CallStateTracker(sink) { 1L }
        tr.onState(TelephonyManager.CALL_STATE_RINGING); tr.onState(TelephonyManager.CALL_STATE_IDLE)
        assertTrue(sink.signals.isEmpty())
    }

    // ---- audio capture baseline ----
    private fun ctx(kind: CallKind) = CallContext(kind, CallMedia.UNKNOWN, null)
    @Test fun audioRule_no_call_never_unexpected() = assertFalse(AudioCaptureRule.isUnexpected(3, emptyList()))
    @Test fun audioRule_cellular_baseline_zero() {
        assertFalse(AudioCaptureRule.isUnexpected(0, listOf(ctx(CallKind.CELLULAR))))
        assertTrue(AudioCaptureRule.isUnexpected(1, listOf(ctx(CallKind.CELLULAR))))
    }
    @Test fun audioRule_whatsapp_own_capture_is_expected_false_positive_control() {
        assertFalse(AudioCaptureRule.isUnexpected(1, listOf(ctx(CallKind.WHATSAPP))))
        assertTrue(AudioCaptureRule.isUnexpected(2, listOf(ctx(CallKind.WHATSAPP))))
    }

    // ---- retention ----
    @Test fun retention_free_vs_premium() {
        val now = 400L * RetentionPolicy.DAY
        assertEquals(now - 30 * RetentionPolicy.DAY, RetentionPolicy.cutoff(now, false))
        assertEquals(now - 365 * RetentionPolicy.DAY, RetentionPolicy.cutoff(now, true))
        assertTrue(RetentionPolicy.limit(true) > RetentionPolicy.limit(false))
    }

    // ---- optional data flows ----
    @Test fun emergency_mode_disables_optional_collection() {
        val s = AppSettings(analyticsConsent = true, assistantRemoteConsent = true, accountSyncConsent = true, emergencyMode = true)
        assertFalse(s.analyticsAllowed)
        assertFalse(s.remoteAssistantAllowed); assertFalse(s.syncAllowed)
        assertTrue(AppSettings(analyticsConsent = true).analyticsAllowed)
    }
    @Test fun defaults_are_privacy_preserving() {
        val d = AppSettings()
        assertFalse(d.analyticsConsent); assertFalse(d.assistantRemoteConsent); assertFalse(d.accountSyncConsent); assertFalse(d.protectionEnabled)
    }

    // ---- catalog vs manifest (package visibility must be exactly what we declare) ----
    @Test fun catalog_matches_manifest_queries_exactly() {
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.exists() }.readText()
        val queries = Regex("""<queries>(.*?)</queries>""", RegexOption.DOT_MATCHES_ALL).find(manifest)!!.groupValues[1]
        val declared = Regex("""<package android:name="([^"]+)"""").findAll(queries).map { it.groupValues[1] }.toSet()
        assertEquals(AppCatalog.apps.map { it.packageName }.toSet(), declared)
    }
    @Test fun manifest_never_requests_invasive_permissions() {
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.exists() }.readText()
        val perms = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        listOf("RECORD_AUDIO", "CAMERA", "READ_CONTACTS", "READ_CALL_LOG", "QUERY_ALL_PACKAGES", "SYSTEM_ALERT_WINDOW", "READ_SMS", "ACCESS_FINE_LOCATION", "BIND_ACCESSIBILITY_SERVICE").forEach { bad ->
            assertFalse("forbidden permission $bad", perms.any { it.endsWith(bad) })
        }
        assertFalse("accessibility service declared", manifest.contains("AccessibilityService"))
    }
    @Test fun catalog_roles_are_consistent() {
        assertTrue(AppCatalog.whatsappPackages.all { AppCatalog.find(it)?.role == AppRole.MESSENGER })
        assertTrue(AppCatalog.riskApps.none { it.role == AppRole.MESSENGER })
    }

    // ---- push ----
    @Test fun push_never_carries_detections() {
        assertFalse(io.spyshield.app.network.PushPolicy.isAllowed("detection"))
        assertTrue(io.spyshield.app.network.PushPolicy.isAllowed("subscription_update"))
    }

    // ---- crash reports ----
    @Test fun crash_sanitizer_drops_messages() {
        val s = CrashReporter.sanitize(IllegalStateException("secret user data 123"))
        assertFalse(s.contains("secret")); assertTrue(s.contains("IllegalStateException"))
    }
}

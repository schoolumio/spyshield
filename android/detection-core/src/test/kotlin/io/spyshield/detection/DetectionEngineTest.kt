package io.spyshield.detection

import kotlin.random.Random
import kotlin.test.*

class DetectionEngineTest {
    private var now = 1_000_000L
    private var seq = 0
    private fun engine(s: Sensitivity = Sensitivity.MEDIUM, window: Long = 300_000L) =
        DetectionEngine(EngineConfig("Android 15 (API 35)", s, window), { now }, { "evt-${++seq}" })

    private fun call(kind: CallKind = CallKind.CELLULAR, active: Boolean = true, media: CallMedia = CallMedia.UNKNOWN) =
        Signal.CallState(now, kind, active, media)

    private fun ind(c: IndicatorCategory, active: Boolean = true, app: String? = null) =
        Signal.Indicator(now, c, active, DetectionSource.INSTALLED_APP_SCAN, "test", app)

    private fun capture(active: Boolean) =
        Signal.ScreenCaptureState(now, active, DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK)

    // ---- CLEAR ----
    @Test fun `fresh engine is CLEAR and green with no events`() {
        val e = engine()
        assertEquals(Classification.CLEAR, e.assessment.classification)
        assertEquals(ThreatLevel.GREEN, e.assessment.threatLevel)
        assertTrue(e.tick().isEmpty())
    }

    @Test fun `CLEAR wording never claims recording is impossible`() {
        val m = engine().assessment.meaning
        assertTrue(m.contains("does not mean recording is impossible"))
    }

    @Test fun `unsupported OS API alone does not leave CLEAR`() {
        val e = engine()
        val ev = e.process(Signal.Coverage(now, MonitorId.SCREEN_RECORDING, MonitorStatus.UNSUPPORTED_OS))
        assertEquals(Classification.CLEAR, e.assessment.classification)
        assertTrue(ev.isEmpty())
        assertEquals(MonitorStatus.UNSUPPORTED_OS, e.assessment.monitorStatus[MonitorId.SCREEN_RECORDING])
    }

    @Test fun `installed recorder app alone outside a call is not suspicious (false positive control)`() {
        val e = engine(Sensitivity.HIGH)
        val ev = e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED))
        assertEquals(Classification.CLEAR, e.assessment.classification)
        assertTrue(ev.isEmpty())
    }

    // ---- UNKNOWN ----
    @Test fun `active call without indicators is UNKNOWN yellow not clear`() {
        val e = engine()
        val ev = e.process(call())
        assertEquals(Classification.UNKNOWN, e.assessment.classification)
        assertEquals(ThreatLevel.YELLOW, e.assessment.threatLevel)
        assertEquals(Confidence.NONE, e.assessment.confidence)
        assertEquals(1, ev.size)
        assertEquals(Classification.UNKNOWN, ev[0].classification)
        assertEquals(Phase.RAISED, ev[0].phase)
    }

    @Test fun `revoked permission on enabled monitor is UNKNOWN`() {
        val e = engine()
        val ev = e.process(Signal.Coverage(now, MonitorId.CALL_STATE, MonitorStatus.PERMISSION_DENIED))
        assertEquals(Classification.UNKNOWN, e.assessment.classification)
        assertEquals(DetectionSource.MONITOR_COVERAGE, ev.single().source)
    }

    @Test fun `monitor disabled by user does not degrade status`() {
        val e = engine()
        e.process(Signal.Coverage(now, MonitorId.FOREGROUND_APP, MonitorStatus.DISABLED_BY_USER))
        assertEquals(Classification.CLEAR, e.assessment.classification)
    }

    @Test fun `restoring permission returns to CLEAR with a resolved event`() {
        val e = engine()
        e.process(Signal.Coverage(now, MonitorId.CALL_STATE, MonitorStatus.PERMISSION_DENIED))
        val ev = e.process(Signal.Coverage(now, MonitorId.CALL_STATE, MonitorStatus.AVAILABLE))
        assertEquals(Classification.CLEAR, e.assessment.classification)
        assertEquals(Phase.RESOLVED, ev.single().phase)
    }

    @Test fun `unknown call type uses mandated wording`() {
        val e = engine()
        e.process(call(CallKind.WHATSAPP, media = CallMedia.UNKNOWN))
        assertEquals("Communication activity detected — call type unknown.", e.assessment.calls.single().label)
    }

    @Test fun `known WhatsApp media types are labelled`() {
        assertEquals("WhatsApp voice call", CallContext(CallKind.WHATSAPP, CallMedia.AUDIO, null).label)
        assertEquals("WhatsApp video call", CallContext(CallKind.WHATSAPP, CallMedia.VIDEO, null).label)
        assertEquals("Cellular call", CallContext(CallKind.CELLULAR, CallMedia.UNKNOWN, true).label)
    }

    // ---- SUSPICIOUS ----
    @Test fun `two distinct indicators during a call raise SUSPICIOUS at MEDIUM`() {
        val e = engine()
        e.process(call())
        e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED))
        assertEquals(Classification.UNKNOWN, e.assessment.classification)
        val ev = e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE))
        assertEquals(Classification.SUSPICIOUS, e.assessment.classification)
        assertEquals(ThreatLevel.YELLOW, e.assessment.threatLevel)
        val raised = ev.single()
        assertEquals(Classification.SUSPICIOUS, raised.classification)
        assertTrue(raised.evidence.contains("NOT confirmed"))
        assertEquals(2, raised.indicators.size)
    }

    @Test fun `same category from two apps counts once`() {
        val e = engine()
        e.process(call())
        e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED, app = "a"))
        e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED, app = "b"))
        assertEquals(Classification.UNKNOWN, e.assessment.classification)
    }

    @Test fun `LOW sensitivity needs three, HIGH needs one`() {
        val low = engine(Sensitivity.LOW)
        low.process(call()); low.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED)); low.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE))
        assertEquals(Classification.UNKNOWN, low.assessment.classification)
        low.process(ind(IndicatorCategory.AUDIO_ROUTE_CHANGE))
        assertEquals(Classification.SUSPICIOUS, low.assessment.classification)

        val high = engine(Sensitivity.HIGH)
        high.process(call()); high.process(ind(IndicatorCategory.AUDIO_ROUTE_CHANGE))
        assertEquals(Classification.SUSPICIOUS, high.assessment.classification)
    }

    @Test fun `changing sensitivity re-evaluates`() {
        val e = engine(Sensitivity.LOW)
        e.process(call()); e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED)); e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE))
        val ev = e.setSensitivity(Sensitivity.MEDIUM)
        assertEquals(Classification.SUSPICIOUS, e.assessment.classification)
        assertEquals(Classification.SUSPICIOUS, ev.last().classification)
    }

    @Test fun `indicators expire after the window`() {
        val e = engine(window = 60_000)
        e.process(call()); e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED)); e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE))
        assertEquals(Classification.SUSPICIOUS, e.assessment.classification)
        now += 61_000
        val ev = e.tick()
        assertEquals(Classification.UNKNOWN, e.assessment.classification)
        assertTrue(ev.any { it.phase == Phase.RESOLVED && it.classification == Classification.SUSPICIOUS })
    }

    @Test fun `ending the call drops SUSPICIOUS to CLEAR`() {
        val e = engine()
        e.process(call()); e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED)); e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE))
        e.process(call(active = false))
        assertEquals(Classification.CLEAR, e.assessment.classification)
    }

    @Test fun `growing indicator set emits another event, repeats do not`() {
        val e = engine()
        e.process(call()); e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED))
        assertEquals(1, e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE)).size)
        assertTrue(e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE)).isEmpty())
        assertEquals(1, e.process(ind(IndicatorCategory.AUDIO_ROUTE_CHANGE)).size)
    }

    // ---- CONFIRMED ----
    @Test fun `OS screen capture report is CONFIRMED red with high confidence`() {
        val e = engine()
        val ev = e.process(capture(true))
        assertEquals(Classification.CONFIRMED, e.assessment.classification)
        assertEquals(ThreatLevel.RED, e.assessment.threatLevel)
        assertEquals(Confidence.HIGH, e.assessment.confidence)
        assertTrue(e.assessment.screenCaptureActive)
        val evt = ev.single()
        assertEquals(DetectionSource.ANDROID_SCREEN_RECORDING_CALLBACK, evt.source)
        assertEquals("Android 15 (API 35)", evt.osVersion)
        assertTrue(evt.evidence.contains("own visible content"))
        assertTrue(evt.recommendedAction.isNotBlank())
    }

    @Test fun `CONFIRMED scope text never claims other apps are covered`() {
        val e = engine(); e.process(capture(true))
        assertTrue(e.assessment.meaning.contains("does not describe what is happening in other apps"))
    }

    @Test fun `capture stop resolves CONFIRMED`() {
        val e = engine(); e.process(capture(true))
        val ev = e.process(capture(false))
        assertEquals(Classification.CLEAR, e.assessment.classification)
        assertEquals(Phase.RESOLVED, ev.single().phase)
        assertEquals(Classification.CONFIRMED, ev.single().classification)
    }

    @Test fun `CONFIRMED outranks suspicious indicators and falls back to them afterwards`() {
        val e = engine()
        e.process(call()); e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED)); e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE))
        e.process(capture(true))
        assertEquals(Classification.CONFIRMED, e.assessment.classification)
        e.process(capture(false))
        assertEquals(Classification.SUSPICIOUS, e.assessment.classification)
    }

    @Test fun `repeated capture reports do not duplicate events`() {
        val e = engine(); e.process(capture(true))
        assertTrue(e.process(capture(true)).isEmpty())
    }

    // ---- invariant: suspicion is never promoted to confirmed ----
    @Test fun `no sequence of non-OS signals can ever produce CONFIRMED`() {
        val rnd = Random(42)
        repeat(300) {
            val e = engine(Sensitivity.values().random(rnd))
            repeat(60) {
                val sig: Signal = when (rnd.nextInt(5)) {
                    0 -> call(CallKind.values().random(rnd), rnd.nextBoolean(), CallMedia.values().random(rnd))
                    1, 2 -> ind(IndicatorCategory.values().random(rnd), rnd.nextBoolean(), listOf("a", "b", null).random(rnd))
                    3 -> Signal.Coverage(now, MonitorId.values().random(rnd), MonitorStatus.values().random(rnd))
                    else -> { now += rnd.nextLong(0, 200_000); Signal.Coverage(now, MonitorId.SCREEN_RECORDING, MonitorStatus.AVAILABLE) }
                }
                val ev = e.process(sig)
                assertNotEquals(Classification.CONFIRMED, e.assessment.classification)
                assertTrue(ev.none { it.classification == Classification.CONFIRMED })
            }
        }
    }

    @Test fun `every raised event has complete fields`() {
        val e = engine()
        val all = e.process(call()) + e.process(ind(IndicatorCategory.RECORDING_TOOL_INSTALLED)) +
            e.process(ind(IndicatorCategory.CONCURRENT_AUDIO_CAPTURE)) + e.process(capture(true))
        assertTrue(all.isNotEmpty())
        all.forEach {
            assertTrue(it.id.isNotBlank()); assertTrue(it.timestampMillis > 0); assertTrue(it.evidence.isNotBlank())
            assertTrue(it.recommendedAction.isNotBlank()); assertTrue(it.osVersion.isNotBlank())
        }
        assertEquals(all.size, all.map { it.id }.toSet().size)
    }
}

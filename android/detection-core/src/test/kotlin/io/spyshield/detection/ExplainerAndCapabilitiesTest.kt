package io.spyshield.detection

import kotlin.test.*

class ExplainerAndCapabilitiesTest {
    private fun event(c: Classification) = DetectionEvent(
        "1", 1L, DetectionSource.ENGINE, "Android 15", null, c, Phase.RAISED, Confidence.NONE,
        "evidence", "action", listOf(IndicatorCategory.AUDIO_ROUTE_CHANGE),
    )

    @Test fun `every classification has an explanation that states its limits`() {
        Classification.values().forEach { c ->
            val x = EventExplainer.explain(event(c))
            assertTrue(x.summary.isNotBlank()); assertTrue(x.whatItDoesNotMean.isNotBlank()); assertTrue(x.nextSteps.isNotEmpty())
        }
    }

    @Test fun `suspicious explanation says it is not confirmation`() {
        assertTrue(EventExplainer.explain(event(Classification.SUSPICIOUS)).whatItDoesNotMean.contains("NOT confirmation"))
    }

    @Test fun `guard rejects invented recording claims for non-confirmed events`() {
        listOf("Your call is being recorded.", "Someone is recording you.", "Recording is confirmed.", "We identified the recorder on their phone.")
            .forEach { assertFalse(AssistantGuard.isAcceptable(Classification.SUSPICIOUS, it), it) }
        assertFalse(AssistantGuard.isAcceptable(Classification.UNKNOWN, "You're recorded"), "short")
    }

    @Test fun `guard accepts hedged explanations and rejects external device identification even when confirmed`() {
        assertTrue(AssistantGuard.isAcceptable(Classification.SUSPICIOUS, "This is not proof of recording; consider avoiding sensitive topics."))
        assertTrue(AssistantGuard.isAcceptable(Classification.CONFIRMED, "The OS reported capture of SpyShield's screen."))
        assertFalse(AssistantGuard.isAcceptable(Classification.CONFIRMED, "We identified the recorder device nearby."))
        assertFalse(AssistantGuard.isAcceptable(Classification.CLEAR, "  "))
    }

    @Test fun `screen recording detection only on API 35 plus`() {
        assertFalse(PlatformCapabilities.isSupported(29, Feature.OWN_CONTENT_SCREEN_RECORDING))
        assertFalse(PlatformCapabilities.isSupported(34, Feature.OWN_CONTENT_SCREEN_RECORDING))
        assertTrue(PlatformCapabilities.isSupported(35, Feature.OWN_CONTENT_SCREEN_RECORDING))
    }

    @Test fun `impossible features are always UNSUPPORTED on every Android version`() {
        for (sdk in 29..36) {
            val f = PlatformCapabilities.androidFeatures(sdk).associateBy { it.feature }
            assertEquals(Support.UNSUPPORTED, f.getValue(Feature.REMOTE_RECORDING_DETECTION).support)
            assertEquals(Support.UNSUPPORTED, f.getValue(Feature.OTHER_APP_SCREEN_RECORDING).support)
        }
    }

    @Test fun `camera disable is never claimed as supported and call control is never fully supported for other apps`() {
        val a = PlatformCapabilities.androidActions(35).associateBy { it.action }
        assertEquals(Support.UNSUPPORTED, a.getValue(PrivacyAction.DISABLE_CAMERA).support)
        assertEquals(Support.PARTIAL, a.getValue(PrivacyAction.END_CELLULAR_CALL).support)
        assertEquals(Support.PARTIAL, a.getValue(PrivacyAction.MUTE_MICROPHONE).support)
    }

    @Test fun `every feature and action is described`() {
        assertEquals(Feature.values().size, PlatformCapabilities.androidFeatures(35).size)
        assertEquals(PrivacyAction.values().size, PlatformCapabilities.androidActions(35).size)
    }
}

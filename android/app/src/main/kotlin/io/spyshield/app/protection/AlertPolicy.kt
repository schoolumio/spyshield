package io.spyshield.app.protection

import io.spyshield.app.data.AppSettings
import io.spyshield.detection.Classification
import io.spyshield.detection.DetectionEvent
import io.spyshield.detection.Phase

/** Decides which events interrupt the user. Resolutions and visibility gaps never do. */
object AlertPolicy {
    fun shouldAlert(event: DetectionEvent, settings: AppSettings): Boolean {
        if (event.phase == Phase.RESOLVED) return false
        return when (event.classification) {
            Classification.CONFIRMED, Classification.SUSPICIOUS -> true
            Classification.UNKNOWN -> settings.alertOnUnknownInCall && event.appContext != null
            Classification.CLEAR -> false
        }
    }
}

/** Optional data flows are always off while Emergency Privacy Mode is on. */
val AppSettings.analyticsAllowed get() = analyticsConsent && !emergencyMode
val AppSettings.remoteAssistantAllowed get() = assistantRemoteConsent && !emergencyMode
val AppSettings.syncAllowed get() = accountSyncConsent && !emergencyMode

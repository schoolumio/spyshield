package io.spyshield.app.network

/**
 * Push handling placeholder boundary: FCM payloads carry only account/subscription notices
 * (never detections). Wire firebase-messaging + google-services.json per docs/DEPLOYMENT.md; the
 * on-device detection path does not depend on it.
 */
object PushPolicy {
    private val allowedTypes = setOf("subscription_update", "account_notice", "security_tip")
    fun isAllowed(type: String?) = type in allowedTypes
}

package io.spyshield.app.ui.screens

import io.spyshield.app.data.AppSettings
import io.spyshield.app.protection.ProtectionState
import io.spyshield.app.ui.PermissionSnapshot
import io.spyshield.detection.Classification
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus

/** Recommendations derived only from real state; nothing is invented. Pure so it is unit-tested. */
object Recommendations {
    fun build(state: ProtectionState, perms: PermissionSnapshot, settings: AppSettings, deviceSecure: Boolean): List<String> = buildList {
        val a = state.assessment
        if (a.classification == Classification.CONFIRMED) add("Stop viewing sensitive information in SpyShield and check Quick Settings for an active screen recorder or cast.")
        if (a.classification == Classification.SUSPICIOUS) add("Avoid sharing sensitive details on your current call and review the indicators in the alert.")
        if (a.isCallActive && a.classification == Classification.UNKNOWN) add("Treat this call as unverified: SpyShield cannot see whether anyone is recording it.")
        if (!settings.protectionEnabled) add("Turn on protection so SpyShield can watch supported indicators in the background.")
        if (settings.protectionEnabled && !perms.phoneState) add("Allow Phone state so cellular calls can be recognised.")
        if (!perms.notifications) add("Enable notifications so you are alerted immediately.")
        if (!deviceSecure) add("Set a screen lock. Without one, anyone holding your phone can see everything on it.")
        if (state.whatsappInstalled && !perms.listenerEnabled && settings.whatsappMonitoring) add("Enable notification access to let SpyShield notice WhatsApp call notifications.")
        if (state.assessment.monitorStatus[MonitorId.SCREEN_RECORDING] == MonitorStatus.UNSUPPORTED_OS)
            add("Your Android version cannot report screen recording to apps. Updating to Android 15 or later adds that signal.")
        if (isEmpty()) add("No action needed. Remember that no app can rule out recording by someone else.")
    }
}

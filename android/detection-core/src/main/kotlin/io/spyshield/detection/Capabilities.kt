package io.spyshield.detection

enum class Support { SUPPORTED, PARTIAL, UNSUPPORTED }

enum class Feature(val label: String) {
    OWN_CONTENT_SCREEN_RECORDING("Screen-recording detection (SpyShield's own content)"),
    CELLULAR_CALL_STATE("Cellular call start/end"),
    AUDIO_ROUTING("Audio routing changes"),
    AUDIO_CAPTURE_ACTIVITY("Concurrent audio-capture activity"),
    WHATSAPP_PRESENCE("WhatsApp installed"),
    WHATSAPP_CALL_ACTIVITY("WhatsApp call activity (notification listener)"),
    WHATSAPP_CALL_TYPE("WhatsApp audio vs video"),
    APP_CATEGORY_SCAN("Recorder / remote-access app categories"),
    REMOTE_RECORDING_DETECTION("Detecting recording on another person's device"),
    OTHER_APP_SCREEN_RECORDING("Detecting recording of other apps' screens"),
}

enum class PrivacyAction(val label: String) {
    MUTE_MICROPHONE("Mute microphone"),
    DISABLE_CAMERA("Disable camera"),
    END_CELLULAR_CALL("End cellular call"),
    OPEN_WHATSAPP("Open WhatsApp"),
    WARN_OTHER_PARTY("Warn the other person"),
    EMERGENCY_PRIVACY_MODE("Emergency privacy mode"),
    SHOW_PRIVACY_WARNING("Show privacy warning"),
}

data class FeatureSupport(val feature: Feature, val support: Support, val note: String)
data class ActionSupport(val action: PrivacyAction, val support: Support, val note: String)

/** Single source of truth for what is and is not possible; the UI, docs and tests all read this. */
object PlatformCapabilities {
    const val ANDROID_SCREEN_RECORDING_API = 35
    const val ANDROID_MIN_SDK = 29

    fun androidFeatures(sdk: Int): List<FeatureSupport> = listOf(
        if (sdk >= ANDROID_SCREEN_RECORDING_API)
            FeatureSupport(Feature.OWN_CONTENT_SCREEN_RECORDING, Support.SUPPORTED,
                "Reports when SpyShield's own windows are visible in a screen recording.")
        else FeatureSupport(Feature.OWN_CONTENT_SCREEN_RECORDING, Support.UNSUPPORTED,
            "Requires Android 15 (API 35). Not available on this version."),
        FeatureSupport(Feature.CELLULAR_CALL_STATE, Support.SUPPORTED, "Needs READ_PHONE_STATE (runtime permission)."),
        if (sdk >= 31) FeatureSupport(Feature.AUDIO_ROUTING, Support.SUPPORTED, "Communication-device change listener.")
        else FeatureSupport(Feature.AUDIO_ROUTING, Support.PARTIAL, "Device add/remove callbacks only."),
        FeatureSupport(Feature.AUDIO_CAPTURE_ACTIVITY, Support.PARTIAL,
            "Reports that some app is capturing audio; the OS hides which app for other clients."),
        FeatureSupport(Feature.WHATSAPP_PRESENCE, Support.SUPPORTED, "Declared <queries> package visibility."),
        FeatureSupport(Feature.WHATSAPP_CALL_ACTIVITY, Support.PARTIAL,
            "Only via a notification listener the user enables; depends on WhatsApp's call notification."),
        FeatureSupport(Feature.WHATSAPP_CALL_TYPE, Support.PARTIAL,
            "Only when the call notification clearly indicates voice or video; otherwise unknown."),
        FeatureSupport(Feature.APP_CATEGORY_SCAN, Support.PARTIAL,
            "Only a declared list of known packages; presence is a risk indicator, not proof."),
        FeatureSupport(Feature.REMOTE_RECORDING_DETECTION, Support.UNSUPPORTED,
            "No OS API exposes whether another person's device is recording."),
        FeatureSupport(Feature.OTHER_APP_SCREEN_RECORDING, Support.UNSUPPORTED,
            "The OS only reports recording of the calling app's own windows."),
    )

    fun androidActions(sdk: Int): List<ActionSupport> = listOf(
        ActionSupport(PrivacyAction.MUTE_MICROPHONE, Support.PARTIAL,
            "Requests the system microphone mute. Other apps' calls are not guaranteed to respect it; manage mute inside the call app."),
        ActionSupport(PrivacyAction.DISABLE_CAMERA, Support.UNSUPPORTED,
            "Apps cannot disable the camera. Opens system privacy settings instead (Android 12+ has a camera toggle in Quick Settings)."),
        ActionSupport(PrivacyAction.END_CELLULAR_CALL, Support.PARTIAL,
            "Uses TelecomManager.endCall with ANSWER_PHONE_CALLS permission; cellular calls only, may be refused by the OS or OEM."),
        ActionSupport(PrivacyAction.OPEN_WHATSAPP, Support.SUPPORTED,
            "Opens WhatsApp so you can manage the call yourself. SpyShield cannot control WhatsApp calls."),
        ActionSupport(PrivacyAction.WARN_OTHER_PARTY, Support.SUPPORTED,
            "Opens the share sheet with a ready-made message. YOU choose the app and press send; SpyShield never contacts anyone itself and cannot see your chats."),
        ActionSupport(PrivacyAction.EMERGENCY_PRIVACY_MODE, Support.SUPPORTED,
            "Hides sensitive data inside SpyShield and shows guidance. It cannot stop external recording."),
        ActionSupport(PrivacyAction.SHOW_PRIVACY_WARNING, Support.SUPPORTED, "Displays an in-app warning."),
    )

    fun isSupported(sdk: Int, feature: Feature) =
        androidFeatures(sdk).first { it.feature == feature }.support != Support.UNSUPPORTED
}

package io.spyshield.detection

/**
 * Classification of a privacy assessment. Assigned ONLY by [DetectionEngine] rules.
 * Nothing outside the engine (including AI features) may construct or upgrade one.
 */
enum class Classification(val rank: Int) {
    /** No supported threat indicators detected. Does NOT mean recording is impossible. */
    CLEAR(0),

    /** The app cannot determine whether recording is taking place. */
    UNKNOWN(1),

    /** Multiple permitted indicators suggest potential risk; recording is NOT confirmed. */
    SUSPICIOUS(2),

    /** A supported operating-system API explicitly reported the relevant event. */
    CONFIRMED(3),
}

/** Dashboard traffic light. */
enum class ThreatLevel { GREEN, YELLOW, RED }

enum class Confidence { NONE, LOW, MEDIUM, HIGH }

enum class DetectionSource(val displayName: String) {
    ANDROID_SCREEN_RECORDING_CALLBACK("Android screen-recording callback (API 35+)"),
    IOS_SCREEN_CAPTURE_STATE("iOS scene capture state"),
    TELEPHONY_CALL_STATE("Telephony call state"),
    AUDIO_ROUTING("Audio routing"),
    AUDIO_RECORDING_CALLBACK("Android audio-recording callback"),
    NOTIFICATION_LISTENER("Call notification (user-consented listener)"),
    FOREGROUND_APP("Foreground app (usage access, user-consented)"),
    INSTALLED_APP_SCAN("Installed app categories (declared package visibility)"),
    MONITOR_COVERAGE("Monitor coverage"),
    USER_ACTION("User action"),
    ENGINE("Detection engine"),
}

/** Kind of communication session, when known. */
enum class CallKind { CELLULAR, WHATSAPP, OTHER_APP }
enum class CallMedia { AUDIO, VIDEO, UNKNOWN }

/**
 * Indicator categories. Each is weak evidence on its own; they never imply recording
 * unless an OS API explicitly reports it (that path is [Signal.ScreenCaptureState]).
 */
enum class IndicatorCategory(val label: String) {
    RECORDING_TOOL_FOREGROUND("A screen-recording or screen-sharing app is in the foreground"),
    RECORDING_TOOL_INSTALLED("A screen-recording or recording utility is installed"),
    REMOTE_ACCESS_TOOL_INSTALLED("A remote-access or screen-sharing tool is installed"),
    CONCURRENT_AUDIO_CAPTURE("Another client is capturing audio while a call is active"),
    AUDIO_ROUTE_CHANGE("The audio route changed unexpectedly during a call"),
}

enum class MonitorId(val label: String) {
    SCREEN_RECORDING("Screen-recording detection"),
    CALL_STATE("Cellular call state"),
    AUDIO_ROUTING("Audio routing"),
    AUDIO_CAPTURE("Audio capture activity"),
    WHATSAPP_NOTIFICATIONS("WhatsApp call notifications"),
    FOREGROUND_APP("Foreground app"),
    INSTALLED_APPS("Installed app categories"),
}

enum class MonitorStatus {
    AVAILABLE,
    /** The OS version does not offer the API. Not an error; reported as a limitation. */
    UNSUPPORTED_OS,
    /** User declined or later revoked a required permission / special access. */
    PERMISSION_DENIED,
    /** User turned this monitor off. */
    DISABLED_BY_USER,
    ERROR,
}

/** Inputs produced by platform adapters. Adapters report only what the OS reported. */
sealed interface Signal {
    val atMillis: Long

    /**
     * The OS explicitly reported whether SpyShield's OWN visible content is being captured
     * (Android 15+ screen-recording callback, iOS UIScene capture state). This is the only
     * signal that can produce CONFIRMED. It says nothing about other apps' content.
     */
    data class ScreenCaptureState(
        override val atMillis: Long,
        val active: Boolean,
        val source: DetectionSource,
    ) : Signal

    data class CallState(
        override val atMillis: Long,
        val kind: CallKind,
        val active: Boolean,
        val media: CallMedia = CallMedia.UNKNOWN,
        val incoming: Boolean? = null,
    ) : Signal

    /** One weak indicator turning on or off. [detail] is a short human-readable description. */
    data class Indicator(
        override val atMillis: Long,
        val category: IndicatorCategory,
        val active: Boolean,
        val source: DetectionSource,
        val detail: String,
        val appContext: String? = null,
    ) : Signal

    data class Coverage(
        override val atMillis: Long,
        val monitor: MonitorId,
        val status: MonitorStatus,
    ) : Signal
}

enum class Phase { RAISED, RESOLVED }

/** Immutable record of a classification change. Contains no call content, contacts or audio. */
data class DetectionEvent(
    val id: String,
    val timestampMillis: Long,
    val source: DetectionSource,
    val osVersion: String,
    val appContext: String?,
    val classification: Classification,
    val phase: Phase,
    val confidence: Confidence,
    val evidence: String,
    val recommendedAction: String,
    /** Indicator categories that contributed (empty for CONFIRMED / CLEAR). */
    val indicators: List<IndicatorCategory> = emptyList(),
)

data class CallContext(val kind: CallKind, val media: CallMedia, val incoming: Boolean?) {
    val label: String
        get() {
            val who = when (kind) {
                CallKind.CELLULAR -> "Cellular call"
                CallKind.WHATSAPP -> when (media) {
                    CallMedia.AUDIO -> "WhatsApp voice call"
                    CallMedia.VIDEO -> "WhatsApp video call"
                    CallMedia.UNKNOWN -> return "Communication activity detected — call type unknown."
                }
                CallKind.OTHER_APP -> return "Communication activity detected — call type unknown."
            }
            return who
        }
}

data class Assessment(
    val classification: Classification,
    val threatLevel: ThreatLevel,
    val confidence: Confidence,
    val headline: String,
    /** Plain-language statement of what this status does and does not mean. */
    val meaning: String,
    val activeIndicators: Set<IndicatorCategory>,
    val monitorStatus: Map<MonitorId, MonitorStatus>,
    val screenCaptureActive: Boolean,
    val calls: List<CallContext>,
) {
    val isCallActive: Boolean get() = calls.isNotEmpty()
}

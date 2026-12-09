package io.spyshield.detection

enum class Sensitivity(val distinctIndicatorsRequired: Int) {
    /** Needs three distinct indicator categories before raising SUSPICIOUS. */
    LOW(3),
    MEDIUM(2),
    /** One indicator during a call is enough to raise SUSPICIOUS. */
    HIGH(1),
}

data class EngineConfig(
    val osVersion: String,
    val sensitivity: Sensitivity = Sensitivity.MEDIUM,
    /** Indicators older than this (relative to the clock) stop counting. */
    val indicatorWindowMillis: Long = 5 * 60_000L,
    /** Indicators only count while a call is active, to avoid false positives from idle devices. */
    val requireCallForSuspicion: Boolean = true,
)

/**
 * Deterministic, side-effect-free rule engine. Not thread-safe: callers serialise access
 * (the Android layer confines it to a single-threaded dispatcher).
 *
 * Rules, in precedence order:
 *  1. CONFIRMED  - an OS-reported ScreenCaptureState(active = true) is currently held.
 *  2. SUSPICIOUS - >= N distinct indicator categories active within the window during a call.
 *  3. UNKNOWN    - a call is active (remote recording cannot be observed) or a monitor the user
 *                  enabled lost permission / errored (visibility is incomplete).
 *  4. CLEAR      - none of the above.
 *
 * SUSPICIOUS can never become CONFIRMED by accumulating indicators; only rule 1 yields CONFIRMED.
 */
class DetectionEngine(
    private val config: EngineConfig,
    private val clock: () -> Long,
    private val idGenerator: () -> String,
) {
    private var sensitivity = config.sensitivity
    private var screenCapture: Signal.ScreenCaptureState? = null
    private val calls = linkedMapOf<CallKind, Signal.CallState>()
    private val indicators = linkedMapOf<Pair<IndicatorCategory, String>, Signal.Indicator>()
    private val coverage = linkedMapOf<MonitorId, MonitorStatus>()

    private var lastClassification = Classification.CLEAR
    private var lastIndicatorSet: Set<IndicatorCategory> = emptySet()
    private var lastUnknownReason: String? = null

    var assessment: Assessment = evaluate()
        private set

    fun setSensitivity(value: Sensitivity): List<DetectionEvent> {
        sensitivity = value
        return recompute(null)
    }

    /** Feed one signal; returns any events produced by the resulting classification change. */
    fun process(signal: Signal): List<DetectionEvent> {
        when (signal) {
            is Signal.ScreenCaptureState -> screenCapture = signal
            is Signal.CallState -> if (signal.active) calls[signal.kind] = signal else calls.remove(signal.kind)
            is Signal.Indicator -> {
                val key = signal.category to (signal.appContext ?: "")
                if (signal.active) indicators[key] = signal else indicators.remove(key)
            }
            is Signal.Coverage -> coverage[signal.monitor] = signal.status
        }
        return recompute(signal)
    }

    /** Re-evaluate with the current clock so expired indicators drop out. */
    fun tick(): List<DetectionEvent> = recompute(null)

    private fun activeIndicators(): List<Signal.Indicator> {
        val now = clock()
        return indicators.values.filter { now - it.atMillis <= config.indicatorWindowMillis }
    }

    private fun evaluate(): Assessment {
        val callContexts = calls.values.map { CallContext(it.kind, it.media, it.incoming) }
        val inCall = callContexts.isNotEmpty()
        val live = activeIndicators()
        val categories = live.map { it.category }.toSet()
        val counted = if (config.requireCallForSuspicion && !inCall) emptySet() else categories
        val captureActive = screenCapture?.active == true
        val gaps = coverage.filterValues { it == MonitorStatus.PERMISSION_DENIED || it == MonitorStatus.ERROR }

        return when {
            captureActive -> Assessment(
                Classification.CONFIRMED, ThreatLevel.RED, Confidence.HIGH,
                "Screen capture confirmed by the operating system",
                "Android/iOS reported that SpyShield's own visible content is being captured or recorded. " +
                    "This does not describe what is happening in other apps or on other people's devices.",
                counted, coverage.toMap(), true, callContexts,
            )
            counted.size >= sensitivity.distinctIndicatorsRequired && counted.isNotEmpty() -> Assessment(
                Classification.SUSPICIOUS, ThreatLevel.YELLOW,
                if (counted.size >= 3) Confidence.MEDIUM else Confidence.LOW,
                "Suspicious activity — recording is not confirmed",
                "Several permitted indicators appeared together during a call. They suggest a possible privacy risk " +
                    "but are not proof that anyone is recording.",
                counted, coverage.toMap(), false, callContexts,
            )
            inCall -> Assessment(
                Classification.UNKNOWN, ThreatLevel.YELLOW, Confidence.NONE,
                "Call privacy cannot be verified",
                "Phones do not let apps observe whether the other participant (or anyone else) is recording a call. " +
                    "No supported indicator was detected, but that does not mean the call is private.",
                counted, coverage.toMap(), false, callContexts,
            )
            gaps.isNotEmpty() -> Assessment(
                Classification.UNKNOWN, ThreatLevel.YELLOW, Confidence.NONE,
                "Protection visibility is incomplete",
                "Some monitors you enabled cannot run: " + gaps.keys.joinToString { it.label } +
                    ". Restore the required permission to regain visibility.",
                counted, coverage.toMap(), false, callContexts,
            )
            else -> Assessment(
                Classification.CLEAR, ThreatLevel.GREEN, Confidence.NONE,
                "No supported recording indicators detected",
                "None of the signals SpyShield is allowed to observe indicate a problem. " +
                    "This does not mean recording is impossible — many methods are invisible to apps.",
                counted, coverage.toMap(), false, callContexts,
            )
        }
    }

    private fun recompute(trigger: Signal?): List<DetectionEvent> {
        val next = evaluate()
        assessment = next
        val events = mutableListOf<DetectionEvent>()
        val now = clock()
        val cls = next.classification
        val ctx = next.calls.firstOrNull()?.label

        val unknownReason = if (cls == Classification.UNKNOWN) next.headline else null
        val changed = cls != lastClassification
        val grew = !changed && cls == Classification.SUSPICIOUS && next.activeIndicators.size > lastIndicatorSet.size
        val reasonChanged = !changed && cls == Classification.UNKNOWN && unknownReason != lastUnknownReason

        // Close out the previous condition when a serious state ends/is replaced, or anything returns to CLEAR.
        if (changed && lastClassification != Classification.CLEAR &&
            (lastClassification.rank >= Classification.SUSPICIOUS.rank || cls == Classification.CLEAR)
        ) {
            events += resolved(now, lastClassification, ctx)
        }
        if (cls != Classification.CLEAR && (changed || grew || reasonChanged)) {
            events += raised(now, next, trigger, ctx)
        }

        lastClassification = cls
        lastIndicatorSet = next.activeIndicators
        lastUnknownReason = unknownReason
        return events
    }

    private fun resolved(now: Long, previous: Classification, ctx: String?) = DetectionEvent(
        id = idGenerator(), timestampMillis = now, source = DetectionSource.ENGINE, osVersion = config.osVersion,
        appContext = ctx, classification = previous, phase = Phase.RESOLVED, confidence = Confidence.NONE,
        evidence = "The condition that raised a ${previous.name} status is no longer reported.",
        recommendedAction = "No action required. Continue to treat sensitive conversations with care.",
    )

    private fun raised(now: Long, a: Assessment, trigger: Signal?, ctx: String?): DetectionEvent {
        val source = when (trigger) {
            is Signal.ScreenCaptureState -> trigger.source
            is Signal.CallState -> DetectionSource.TELEPHONY_CALL_STATE
            is Signal.Indicator -> trigger.source
            is Signal.Coverage -> DetectionSource.MONITOR_COVERAGE
            null -> DetectionSource.ENGINE
        }
        return when (a.classification) {
            Classification.CONFIRMED -> DetectionEvent(
                idGenerator(), now, (screenCapture?.source ?: source), config.osVersion, "SpyShield",
                Classification.CONFIRMED, Phase.RAISED, Confidence.HIGH,
                "The operating system reported that SpyShield's own visible content is being captured or recorded " +
                    "(screen recording, casting or mirroring). Other apps and other devices are not covered by this signal.",
                "Stop sensitive activity on this screen. If you did not start a recording or cast, check Quick Settings and " +
                    "recently installed apps, then consider Emergency Privacy Mode.",
            )
            Classification.SUSPICIOUS -> DetectionEvent(
                idGenerator(), now, source, config.osVersion, ctx, Classification.SUSPICIOUS, Phase.RAISED, a.confidence,
                "${a.activeIndicators.size} indicator(s) present during an active call: " +
                    a.activeIndicators.joinToString("; ") { it.label } + ". Recording is NOT confirmed.",
                "Avoid sharing sensitive information on this call. Review the indicators and end the call if you are uneasy.",
                a.activeIndicators.toList(),
            )
            Classification.UNKNOWN -> DetectionEvent(
                idGenerator(), now, source, config.osVersion, ctx, Classification.UNKNOWN, Phase.RAISED, Confidence.NONE,
                a.meaning,
                if (a.isCallActive) "Exercise caution when sharing sensitive information on this call."
                else "Open Protection settings and restore the missing permission.",
            )
            Classification.CLEAR -> error("CLEAR does not raise events")
        }
    }
}

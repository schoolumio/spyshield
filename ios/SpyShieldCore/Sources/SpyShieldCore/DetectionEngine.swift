import Foundation

public enum Sensitivity: String, Sendable, Codable, CaseIterable {
    case low, medium, high
    /// Distinct indicator categories required before raising SUSPICIOUS.
    public var distinctIndicatorsRequired: Int { switch self { case .low: return 3; case .medium: return 2; case .high: return 1 } }
}

public struct EngineConfig: Sendable {
    public var osVersion: String
    public var sensitivity: Sensitivity
    public var indicatorWindowMillis: Int64
    /// Indicators only count while a call is active, to avoid false positives from idle devices.
    public var requireCallForSuspicion: Bool
    public init(osVersion: String, sensitivity: Sensitivity = .medium, indicatorWindowMillis: Int64 = 5 * 60_000, requireCallForSuspicion: Bool = true) {
        self.osVersion = osVersion; self.sensitivity = sensitivity
        self.indicatorWindowMillis = indicatorWindowMillis; self.requireCallForSuspicion = requireCallForSuspicion
    }
}

/// Deterministic rule engine, identical in behaviour to the Kotlin engine on Android. Not thread-safe:
/// the app confines it to one actor.
///
/// Rules, in precedence order:
///  1. CONFIRMED  - an OS-reported screen-capture state (active) is currently held.
///  2. SUSPICIOUS - >= N distinct indicator categories active within the window during a call.
///  3. UNKNOWN    - a call is active, or a monitor the user enabled lost permission / errored.
///  4. CLEAR      - none of the above.
/// SUSPICIOUS can never become CONFIRMED by accumulating indicators.
public final class DetectionEngine {
    private let config: EngineConfig
    private let clock: () -> Int64
    private let idGenerator: () -> String
    private var sensitivity: Sensitivity

    private var screenCapture: (active: Bool, source: DetectionSource)?
    private var calls: [(kind: CallKind, signal: CallContext)] = []
    private var indicators: [String: (category: IndicatorCategory, at: Int64)] = [:]
    private var coverage: [MonitorId: MonitorStatus] = [:]

    private var lastClassification: Classification = .clear
    private var lastIndicatorCount = 0
    private var lastUnknownReason: String?

    public private(set) var assessment: Assessment

    public init(config: EngineConfig, clock: @escaping () -> Int64, idGenerator: @escaping () -> String) {
        self.config = config; self.clock = clock; self.idGenerator = idGenerator; self.sensitivity = config.sensitivity
        self.assessment = Assessment(classification: .clear, threatLevel: .green, confidence: .none, headline: "", meaning: "",
                                     activeIndicators: [], monitorStatus: [:], screenCaptureActive: false, calls: [])
        self.assessment = evaluate()
    }

    @discardableResult
    public func setSensitivity(_ value: Sensitivity) -> [DetectionEvent] { sensitivity = value; return recompute(trigger: nil) }

    /// Feed one signal; returns any events produced by the resulting classification change.
    @discardableResult
    public func process(_ signal: Signal) -> [DetectionEvent] {
        switch signal {
        case let .screenCaptureState(_, active, source): screenCapture = (active, source)
        case let .callState(_, kind, active, media, incoming):
            calls.removeAll { $0.kind == kind }
            if active { calls.append((kind, CallContext(kind: kind, media: media, incoming: incoming))) }
        case let .indicator(at, category, active, _, _, appContext):
            let key = "\(category.rawValue)|\(appContext ?? "")"
            if active { indicators[key] = (category, at) } else { indicators.removeValue(forKey: key) }
        case let .coverage(_, monitor, status): coverage[monitor] = status
        }
        return recompute(trigger: signal)
    }

    /// Re-evaluate with the current clock so expired indicators drop out.
    @discardableResult public func tick() -> [DetectionEvent] { recompute(trigger: nil) }

    private func liveCategories() -> Set<IndicatorCategory> {
        let now = clock()
        return Set(indicators.values.filter { now - $0.at <= config.indicatorWindowMillis }.map(\.category))
    }

    private func evaluate() -> Assessment {
        let contexts = calls.map(\.signal)
        let inCall = !contexts.isEmpty
        let categories = liveCategories()
        let counted: Set<IndicatorCategory> = (config.requireCallForSuspicion && !inCall) ? [] : categories
        let captureActive = screenCapture?.active == true
        let gaps = coverage.filter { $0.value == .permissionDenied || $0.value == .error }.map(\.key)

        if captureActive {
            return Assessment(classification: .confirmed, threatLevel: .red, confidence: .high,
                headline: "Screen capture confirmed by the operating system",
                meaning: "iOS reported that SpyShield's own visible content is being captured, recorded or mirrored. This does not describe what is happening in other apps or on other people's devices.",
                activeIndicators: counted, monitorStatus: coverage, screenCaptureActive: true, calls: contexts)
        }
        if !counted.isEmpty && counted.count >= sensitivity.distinctIndicatorsRequired {
            return Assessment(classification: .suspicious, threatLevel: .yellow, confidence: counted.count >= 3 ? .medium : .low,
                headline: "Suspicious activity \u{2014} recording is not confirmed",
                meaning: "Several permitted indicators appeared together during a call. They suggest a possible privacy risk but are not proof that anyone is recording.",
                activeIndicators: counted, monitorStatus: coverage, screenCaptureActive: false, calls: contexts)
        }
        if inCall {
            return Assessment(classification: .unknown, threatLevel: .yellow, confidence: .none,
                headline: "Call privacy cannot be verified",
                meaning: "Phones do not let apps observe whether the other participant (or anyone else) is recording a call. No supported indicator was detected, but that does not mean the call is private.",
                activeIndicators: counted, monitorStatus: coverage, screenCaptureActive: false, calls: contexts)
        }
        if !gaps.isEmpty {
            let names = gaps.map(\.label).sorted().joined(separator: ", ")
            return Assessment(classification: .unknown, threatLevel: .yellow, confidence: .none,
                headline: "Protection visibility is incomplete",
                meaning: "Some monitors you enabled cannot run: \(names). Restore the required permission to regain visibility.",
                activeIndicators: counted, monitorStatus: coverage, screenCaptureActive: false, calls: contexts)
        }
        return Assessment(classification: .clear, threatLevel: .green, confidence: .none,
            headline: "No supported recording indicators detected",
            meaning: "None of the signals SpyShield is allowed to observe indicate a problem. This does not mean recording is impossible \u{2014} many methods are invisible to apps.",
            activeIndicators: counted, monitorStatus: coverage, screenCaptureActive: false, calls: contexts)
    }

    private func recompute(trigger: Signal?) -> [DetectionEvent] {
        let next = evaluate()
        assessment = next
        var events: [DetectionEvent] = []
        let now = clock()
        let cls = next.classification
        let ctx = next.calls.first?.label
        let unknownReason: String? = cls == .unknown ? next.headline : nil
        let changed = cls != lastClassification
        let grew = !changed && cls == .suspicious && next.activeIndicators.count > lastIndicatorCount
        let reasonChanged = !changed && cls == .unknown && unknownReason != lastUnknownReason

        if changed && lastClassification != .clear && (lastClassification >= .suspicious || cls == .clear) {
            events.append(resolved(now, lastClassification, ctx))
        }
        if cls != .clear && (changed || grew || reasonChanged) { events.append(raised(now, next, trigger, ctx)) }

        lastClassification = cls
        lastIndicatorCount = next.activeIndicators.count
        lastUnknownReason = unknownReason
        return events
    }

    private func resolved(_ now: Int64, _ previous: Classification, _ ctx: String?) -> DetectionEvent {
        DetectionEvent(id: idGenerator(), timestampMillis: now, source: .engine, osVersion: config.osVersion, appContext: ctx,
            classification: previous, phase: .resolved, confidence: .none,
            evidence: "The condition that raised a \(previous.name) status is no longer reported.",
            recommendedAction: "No action required. Continue to treat sensitive conversations with care.")
    }

    private func source(for trigger: Signal?) -> DetectionSource {
        switch trigger {
        case let .screenCaptureState(_, _, s)?: return s
        case .callState?: return .telephonyCallState
        case let .indicator(_, _, _, s, _, _)?: return s
        case .coverage?: return .monitorCoverage
        case nil: return .engine
        }
    }

    private func raised(_ now: Int64, _ a: Assessment, _ trigger: Signal?, _ ctx: String?) -> DetectionEvent {
        let src = source(for: trigger)
        switch a.classification {
        case .confirmed:
            return DetectionEvent(id: idGenerator(), timestampMillis: now, source: screenCapture?.source ?? src, osVersion: config.osVersion,
                appContext: "SpyShield", classification: .confirmed, phase: .raised, confidence: .high,
                evidence: "The operating system reported that SpyShield's own visible content is being captured or recorded (screen recording, casting or mirroring). Other apps and other devices are not covered by this signal.",
                recommendedAction: "Stop sensitive activity on this screen. If you did not start a recording or cast, check Control Centre and recently installed apps, then consider Emergency Privacy Mode.")
        case .suspicious:
            let sorted = a.activeIndicators.sorted { $0.rawValue < $1.rawValue }
            return DetectionEvent(id: idGenerator(), timestampMillis: now, source: src, osVersion: config.osVersion, appContext: ctx,
                classification: .suspicious, phase: .raised, confidence: a.confidence,
                evidence: "\(sorted.count) indicator(s) present during an active call: " + sorted.map(\.label).joined(separator: "; ") + ". Recording is NOT confirmed.",
                recommendedAction: "Avoid sharing sensitive information on this call. Review the indicators and end the call if you are uneasy.",
                indicators: sorted)
        case .unknown:
            return DetectionEvent(id: idGenerator(), timestampMillis: now, source: src, osVersion: config.osVersion, appContext: ctx,
                classification: .unknown, phase: .raised, confidence: .none, evidence: a.meaning,
                recommendedAction: a.isCallActive ? "Exercise caution when sharing sensitive information on this call." : "Open Protection settings and restore the missing permission.")
        case .clear:
            preconditionFailure("CLEAR does not raise events")
        }
    }
}

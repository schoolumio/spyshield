import XCTest
@testable import SpyShieldCore

final class DetectionEngineTests: XCTestCase {
    private var now: Int64 = 1_000_000
    private var seq = 0

    private func engine(_ s: Sensitivity = .medium, window: Int64 = 300_000) -> DetectionEngine {
        DetectionEngine(config: EngineConfig(osVersion: "iOS 17.5", sensitivity: s, indicatorWindowMillis: window), clock: { self.now }, idGenerator: { self.seq += 1; return "evt-\(self.seq)" })
    }
    private func call(_ kind: CallKind = .cellular, active: Bool = true, media: CallMedia = .unknown) -> Signal { .callState(at: now, kind: kind, active: active, media: media, incoming: nil) }
    private func ind(_ c: IndicatorCategory, active: Bool = true, app: String? = nil) -> Signal {
        .indicator(at: now, category: c, active: active, source: .installedAppScan, detail: "test", appContext: app)
    }
    private func capture(_ active: Bool) -> Signal { .screenCaptureState(at: now, active: active, source: .iosScreenCaptureState) }

    // CLEAR
    func testFreshEngineIsClearGreenWithNoEvents() {
        let e = engine()
        XCTAssertEqual(e.assessment.classification, .clear); XCTAssertEqual(e.assessment.threatLevel, .green)
        XCTAssertTrue(e.tick().isEmpty)
        XCTAssertTrue(e.assessment.meaning.contains("does not mean recording is impossible"))
    }
    func testUnsupportedOSAloneDoesNotLeaveClear() {
        let e = engine()
        XCTAssertTrue(e.process(.coverage(at: now, monitor: .screenRecording, status: .unsupportedOS)).isEmpty)
        XCTAssertEqual(e.assessment.classification, .clear)
    }
    func testIndicatorOutsideCallIsIgnored() {
        let e = engine(.high)
        XCTAssertTrue(e.process(ind(.recordingToolInstalled)).isEmpty)
        XCTAssertEqual(e.assessment.classification, .clear)
    }

    // UNKNOWN
    func testActiveCallIsUnknownYellow() {
        let e = engine()
        let ev = e.process(call())
        XCTAssertEqual(e.assessment.classification, .unknown); XCTAssertEqual(e.assessment.threatLevel, .yellow)
        XCTAssertEqual(ev.count, 1); XCTAssertEqual(ev[0].phase, .raised)
    }
    func testRevokedPermissionIsUnknownAndRestoreResolves() {
        let e = engine()
        e.process(.coverage(at: now, monitor: .callState, status: .permissionDenied))
        XCTAssertEqual(e.assessment.classification, .unknown)
        let ev = e.process(.coverage(at: now, monitor: .callState, status: .available))
        XCTAssertEqual(e.assessment.classification, .clear); XCTAssertEqual(ev.first?.phase, .resolved)
    }
    func testDisabledByUserDoesNotDegrade() {
        let e = engine(); e.process(.coverage(at: now, monitor: .foregroundApp, status: .disabledByUser))
        XCTAssertEqual(e.assessment.classification, .clear)
    }
    func testUnknownCallTypeWording() {
        let e = engine(); e.process(call(.whatsapp))
        XCTAssertEqual(e.assessment.calls.first?.label, "Communication activity detected \u{2014} call type unknown.")
        XCTAssertEqual(CallContext(kind: .whatsapp, media: .video, incoming: nil).label, "WhatsApp video call")
    }

    // SUSPICIOUS
    func testTwoDistinctIndicatorsInCallAreSuspicious() {
        let e = engine(); e.process(call()); e.process(ind(.recordingToolInstalled))
        XCTAssertEqual(e.assessment.classification, .unknown)
        let ev = e.process(ind(.concurrentAudioCapture))
        XCTAssertEqual(e.assessment.classification, .suspicious)
        XCTAssertTrue(ev.last!.evidence.contains("NOT confirmed")); XCTAssertEqual(ev.last!.indicators.count, 2)
    }
    func testSameCategoryFromTwoAppsCountsOnce() {
        let e = engine(); e.process(call()); e.process(ind(.recordingToolInstalled, app: "a")); e.process(ind(.recordingToolInstalled, app: "b"))
        XCTAssertEqual(e.assessment.classification, .unknown)
    }
    func testSensitivityThresholds() {
        let low = engine(.low); low.process(call()); low.process(ind(.recordingToolInstalled)); low.process(ind(.concurrentAudioCapture))
        XCTAssertEqual(low.assessment.classification, .unknown)
        low.process(ind(.audioRouteChange)); XCTAssertEqual(low.assessment.classification, .suspicious)
        let high = engine(.high); high.process(call()); high.process(ind(.audioRouteChange))
        XCTAssertEqual(high.assessment.classification, .suspicious)
    }
    func testIndicatorsExpire() {
        let e = engine(window: 60_000); e.process(call()); e.process(ind(.recordingToolInstalled)); e.process(ind(.concurrentAudioCapture))
        now += 61_000
        let ev = e.tick()
        XCTAssertEqual(e.assessment.classification, .unknown)
        XCTAssertTrue(ev.contains { $0.phase == .resolved && $0.classification == .suspicious })
    }
    func testGrowingSetEmitsAgainRepeatsDoNot() {
        let e = engine(); e.process(call()); e.process(ind(.recordingToolInstalled))
        XCTAssertEqual(e.process(ind(.concurrentAudioCapture)).count, 1)
        XCTAssertTrue(e.process(ind(.concurrentAudioCapture)).isEmpty)
        XCTAssertEqual(e.process(ind(.audioRouteChange)).count, 1)
    }

    // CONFIRMED
    func testOSCaptureIsConfirmedRedHigh() {
        let e = engine(); let ev = e.process(capture(true))
        XCTAssertEqual(e.assessment.classification, .confirmed); XCTAssertEqual(e.assessment.threatLevel, .red); XCTAssertEqual(e.assessment.confidence, .high)
        XCTAssertEqual(ev.single?.source, .iosScreenCaptureState); XCTAssertEqual(ev.single?.osVersion, "iOS 17.5")
        XCTAssertTrue(e.assessment.meaning.contains("does not describe what is happening in other apps"))
    }
    func testCaptureStopResolvesAndFallsBackToSuspicious() {
        let e = engine(); e.process(call()); e.process(ind(.recordingToolInstalled)); e.process(ind(.concurrentAudioCapture))
        e.process(capture(true)); XCTAssertEqual(e.assessment.classification, .confirmed)
        let ev = e.process(capture(false))
        XCTAssertEqual(e.assessment.classification, .suspicious); XCTAssertEqual(ev.first?.classification, .confirmed); XCTAssertEqual(ev.first?.phase, .resolved)
    }
    func testRepeatedCaptureReportsDoNotDuplicate() { let e = engine(); e.process(capture(true)); XCTAssertTrue(e.process(capture(true)).isEmpty) }

    // Invariant: suspicion is never promoted to confirmed
    func testNoSequenceOfNonOSSignalsEverConfirms() {
        var rng = SystemRandomNumberGenerator()
        for _ in 0..<200 {
            let e = engine(Sensitivity.allCases.randomElement(using: &rng)!)
            for _ in 0..<60 {
                let sig: Signal
                switch Int.random(in: 0..<5, using: &rng) {
                case 0: sig = call(.cellular, active: Bool.random(using: &rng))
                case 1, 2: sig = ind(IndicatorCategory.allCases.randomElement(using: &rng)!, active: Bool.random(using: &rng))
                case 3: sig = .coverage(at: now, monitor: MonitorId.allCases.randomElement(using: &rng)!, status: .permissionDenied)
                default: now += Int64.random(in: 0..<200_000, using: &rng); sig = .coverage(at: now, monitor: .screenRecording, status: .available)
                }
                let ev = e.process(sig)
                XCTAssertNotEqual(e.assessment.classification, .confirmed)
                XCTAssertTrue(ev.allSatisfy { $0.classification != .confirmed })
            }
        }
    }

    // Explainer, guard, capabilities
    func testEveryClassificationHasAnExplanationWithLimits() {
        for c in Classification.allCases {
            let x = EventExplainer.explain(DetectionEvent(id: "1", timestampMillis: 1, source: .engine, osVersion: "iOS", appContext: nil, classification: c, phase: .raised, confidence: .none, evidence: "e", recommendedAction: "a", indicators: [.audioRouteChange]))
            XCTAssertFalse(x.whatItDoesNotMean.isEmpty); XCTAssertFalse(x.nextSteps.isEmpty)
        }
    }
    func testGuardRejectsInventedClaims() {
        for t in ["Your call is being recorded.", "Someone is recording you.", "Recording is confirmed.", "We identified the recorder on their phone."] {
            XCTAssertFalse(AssistantGuard.isAcceptable(.suspicious, t), t)
        }
        XCTAssertTrue(AssistantGuard.isAcceptable(.suspicious, "This is not proof of recording."))
        XCTAssertFalse(AssistantGuard.isAcceptable(.confirmed, "We identified the recorder device nearby."))
        XCTAssertFalse(AssistantGuard.isAcceptable(.clear, "   "))
    }
    func testImpossibleFeaturesNeverClaimedOnIOS() {
        for v in [16, 17, 18] {
            let f = IOSCapabilities.features(osMajor: v)
            XCTAssertEqual(f.first { $0.name.hasPrefix("Detecting recording on another") }?.support, .unsupported)
            XCTAssertEqual(f.first { $0.name.hasPrefix("WhatsApp call detection") }?.support, .unsupported)
        }
    }
}

private extension Array { var single: Element? { count == 1 ? first : nil } }

import Foundation
import SwiftData
import SwiftUI
import UserNotifications
import SpyShieldCore

/// Owns the detection engine (single-threaded via MainActor), persists events and raises alerts.
@MainActor
final class ProtectionModel: ObservableObject {
    @Published private(set) var assessment: Assessment
    @Published private(set) var lastEvent: DetectionEvent?
    @Published var settings: AppSettings { didSet { settingsStore.save(settings); engine.setSensitivity(settings.sensitivity); assessment = engine.assessment } }
    @Published private(set) var isCaptured = false
    @Published private(set) var premium = false
    @Published var banner: String?

    private let engine: DetectionEngine
    private let settingsStore: SettingsStore
    private let context: ModelContext
    private let notifier: Notifier
    private var callObserver: CallObserver?
    private let osVersion: String
    private var screenshotTask: Task<Void, Never>?
    private var tickTask: Task<Void, Never>?

    static func now() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    init(container: ModelContainer, settingsStore: SettingsStore = SettingsStore(), notifier: Notifier = Notifier()) {
        let s = settingsStore.load()
        let v = ProcessInfo.processInfo.operatingSystemVersion
        osVersion = "iOS \(v.majorVersion).\(v.minorVersion)"
        engine = DetectionEngine(config: EngineConfig(osVersion: osVersion, sensitivity: s.sensitivity), clock: { ProtectionModel.now() }, idGenerator: { UUID().uuidString })
        self.settingsStore = settingsStore; self.settings = s; self.notifier = notifier
        context = ModelContext(container); assessment = engine.assessment
        engine.process(.coverage(at: Self.now(), monitor: .screenRecording, status: .available))
        engine.process(.coverage(at: Self.now(), monitor: .whatsappNotifications, status: .unsupportedOS)) // not possible on iOS
        engine.process(.coverage(at: Self.now(), monitor: .installedApps, status: .unsupportedOS))
        engine.process(.coverage(at: Self.now(), monitor: .foregroundApp, status: .unsupportedOS))
        assessment = engine.assessment
    }

    func startMonitoring() {
        guard callObserver == nil else { return }
        callObserver = CallObserver { [weak self] signal in Task { @MainActor in self?.handle(signal) } }
        NotificationCenter.default.addObserver(forName: UIApplication.userDidTakeScreenshotNotification, object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.screenshotTaken() }
        }
        tickTask = Task { [weak self] in
            while !Task.isCancelled { try? await Task.sleep(for: .seconds(15)); self?.apply(self?.engine.tick() ?? []) }
        }
    }

    /// Called by the capture probe whenever iOS reports the scene capture state.
    func sceneCaptureChanged(_ active: Bool) {
        isCaptured = active
        handle(.screenCaptureState(at: Self.now(), active: active, source: .iosScreenCaptureState))
    }

    /// A screenshot already happened and cannot be prevented. Shown as a brief confirmed capture event.
    private func screenshotTaken() {
        handle(.screenCaptureState(at: Self.now(), active: true, source: .iosScreenCaptureState))
        screenshotTask?.cancel()
        screenshotTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(10))
            guard !Task.isCancelled, let self, !self.isCaptured else { return }
            self.handle(.screenCaptureState(at: Self.now(), active: false, source: .iosScreenCaptureState))
        }
    }

    private func handle(_ signal: Signal) { apply(engine.process(signal)) }

    private func apply(_ events: [DetectionEvent]) {
        for e in events {
            lastEvent = e
            context.insert(IncidentRecord(e))
            if AlertPolicy.shouldAlert(e, settings) { notifier.alert(e, settings: settings) }
        }
        if !events.isEmpty { try? context.save() }
        assessment = engine.assessment
    }

    // MARK: user actions
    func setEmergencyMode(_ on: Bool) {
        settings.emergencyMode = on
        let e = DetectionEvent(id: UUID().uuidString, timestampMillis: Self.now(), source: .userAction, osVersion: osVersion, appContext: nil,
            classification: .clear, phase: .raised, confidence: .none,
            evidence: on ? "You turned on Emergency Privacy Mode. Sensitive data is hidden and optional data collection is off." : "You turned off Emergency Privacy Mode.",
            recommendedAction: "Emergency Privacy Mode cannot stop external recording. Consider ending the call.")
        context.insert(IncidentRecord(e, kind: .userAction)); try? context.save()
    }

    func setPremium(_ value: Bool) { premium = value }
    func deleteAllLocalData() { try? context.delete(model: IncidentRecord.self); try? context.save() }
    func exportJSON() -> Data? { try? IncidentStore.exportJSON(context) }
    func purgeExpired() { IncidentStore.purge(context, premium: premium, now: Self.now()) }
}

/// Local notifications only. Wording mirrors Android and never overclaims.
final class Notifier {
    func requestAuthorization() async -> Bool { (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])) ?? false }

    func alert(_ e: DetectionEvent, settings: AppSettings) {
        let c = UNMutableNotificationContent()
        switch e.classification {
        case .confirmed: c.title = "Screen capture detected"; c.body = "Screen capture activity detected affecting SpyShield."
        case .suspicious: c.title = "Potential privacy risk"; c.body = "Potential privacy risk: your device's recording visibility has changed. Recording is not confirmed."
        case .unknown: c.title = "Call privacy cannot be verified"; c.body = "Your call privacy status cannot be verified. Exercise caution when sharing sensitive information."
        case .clear: return
        }
        c.sound = settings.sound ? .default : nil
        c.userInfo = ["incidentId": e.id]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: e.id, content: c, trigger: nil))
    }
}

import Foundation
import SpyShieldCore

/// User settings. Defaults are privacy-preserving: every optional data flow is OFF.
struct AppSettings: Codable, Equatable {
    var onboardingDone = false
    var sensitivity: Sensitivity = .medium
    var haptics = true
    var sound = false
    var alertOnUnknownInCall = true
    var obscureWhenCaptured = true
    var emergencyMode = false
    var analyticsConsent = false
    var assistantRemoteConsent = false
    var accountSyncConsent = false
    var consentRecordedAt: Date?

    var analyticsAllowed: Bool { analyticsConsent && !emergencyMode }
    var remoteAssistantAllowed: Bool { assistantRemoteConsent && !emergencyMode }
    var syncAllowed: Bool { accountSyncConsent && !emergencyMode }
}

final class SettingsStore {
    private let key = "spyshield.settings.v1"
    private let defaults: UserDefaults
    init(defaults: UserDefaults = .standard) { self.defaults = defaults }
    func load() -> AppSettings { defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(AppSettings.self, from: $0) } ?? AppSettings() }
    func save(_ s: AppSettings) { if let d = try? JSONEncoder().encode(s) { defaults.set(d, forKey: key) } }
    func clear() { defaults.removeObject(forKey: key) }
}

/// Which events interrupt the user. Resolutions and visibility gaps never do.
enum AlertPolicy {
    static func shouldAlert(_ e: DetectionEvent, _ s: AppSettings) -> Bool {
        if e.phase == .resolved { return false }
        switch e.classification {
        case .confirmed, .suspicious: return true
        case .unknown: return s.alertOnUnknownInCall && e.appContext != nil
        case .clear: return false
        }
    }
}

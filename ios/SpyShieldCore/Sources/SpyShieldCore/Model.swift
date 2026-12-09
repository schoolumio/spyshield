import Foundation

/// Classification of a privacy assessment. Assigned ONLY by `DetectionEngine` rules.
public enum Classification: Int, Comparable, Sendable, CaseIterable, Codable {
    /// No supported threat indicators detected. Does NOT mean recording is impossible.
    case clear = 0
    /// The app cannot determine whether recording is taking place.
    case unknown = 1
    /// Multiple permitted indicators suggest potential risk; recording is NOT confirmed.
    case suspicious = 2
    /// A supported operating-system API explicitly reported the relevant event.
    case confirmed = 3

    public static func < (a: Classification, b: Classification) -> Bool { a.rawValue < b.rawValue }
    public var name: String { ["CLEAR", "UNKNOWN", "SUSPICIOUS", "CONFIRMED"][rawValue] }
}

public enum ThreatLevel: String, Sendable, Codable { case green, yellow, red }
public enum Confidence: String, Sendable, Codable { case none, low, medium, high }

public enum DetectionSource: String, Sendable, Codable, CaseIterable {
    case androidScreenRecordingCallback = "ANDROID_SCREEN_RECORDING_CALLBACK"
    case iosScreenCaptureState = "IOS_SCREEN_CAPTURE_STATE"
    case telephonyCallState = "TELEPHONY_CALL_STATE"
    case audioRouting = "AUDIO_ROUTING"
    case audioRecordingCallback = "AUDIO_RECORDING_CALLBACK"
    case notificationListener = "NOTIFICATION_LISTENER"
    case foregroundApp = "FOREGROUND_APP"
    case installedAppScan = "INSTALLED_APP_SCAN"
    case monitorCoverage = "MONITOR_COVERAGE"
    case userAction = "USER_ACTION"
    case engine = "ENGINE"

    public var displayName: String {
        switch self {
        case .androidScreenRecordingCallback: return "Android screen-recording callback (API 35+)"
        case .iosScreenCaptureState: return "iOS scene capture state"
        case .telephonyCallState: return "Call state (CallKit observer)"
        case .audioRouting: return "Audio routing"
        case .audioRecordingCallback: return "Audio-recording callback"
        case .notificationListener: return "Call notification"
        case .foregroundApp: return "Foreground app"
        case .installedAppScan: return "Installed app categories"
        case .monitorCoverage: return "Monitor coverage"
        case .userAction: return "User action"
        case .engine: return "Detection engine"
        }
    }
}

public enum CallKind: String, Sendable, Codable { case cellular = "CELLULAR", whatsapp = "WHATSAPP", otherApp = "OTHER_APP", unknownCallKit = "UNKNOWN_CALLKIT" }
public enum CallMedia: String, Sendable, Codable { case audio = "AUDIO", video = "VIDEO", unknown = "UNKNOWN" }

public enum IndicatorCategory: String, Sendable, Codable, CaseIterable {
    case recordingToolForeground = "RECORDING_TOOL_FOREGROUND"
    case recordingToolInstalled = "RECORDING_TOOL_INSTALLED"
    case remoteAccessToolInstalled = "REMOTE_ACCESS_TOOL_INSTALLED"
    case concurrentAudioCapture = "CONCURRENT_AUDIO_CAPTURE"
    case audioRouteChange = "AUDIO_ROUTE_CHANGE"

    public var label: String {
        switch self {
        case .recordingToolForeground: return "A screen-recording or screen-sharing app is in the foreground"
        case .recordingToolInstalled: return "A screen-recording or recording utility is installed"
        case .remoteAccessToolInstalled: return "A remote-access or screen-sharing tool is installed"
        case .concurrentAudioCapture: return "Another client is capturing audio while a call is active"
        case .audioRouteChange: return "The audio route changed unexpectedly during a call"
        }
    }
}

public enum MonitorId: String, Sendable, Codable, CaseIterable {
    case screenRecording = "SCREEN_RECORDING", callState = "CALL_STATE", audioRouting = "AUDIO_ROUTING"
    case audioCapture = "AUDIO_CAPTURE", whatsappNotifications = "WHATSAPP_NOTIFICATIONS", foregroundApp = "FOREGROUND_APP", installedApps = "INSTALLED_APPS"

    public var label: String {
        switch self {
        case .screenRecording: return "Screen-capture detection"
        case .callState: return "Call state"
        case .audioRouting: return "Audio routing"
        case .audioCapture: return "Audio capture activity"
        case .whatsappNotifications: return "WhatsApp call notifications"
        case .foregroundApp: return "Foreground app"
        case .installedApps: return "Installed app categories"
        }
    }
}

public enum MonitorStatus: String, Sendable, Codable {
    case available = "AVAILABLE"
    /// The OS version does not offer the API. Not an error; reported as a limitation.
    case unsupportedOS = "UNSUPPORTED_OS"
    case permissionDenied = "PERMISSION_DENIED"
    case disabledByUser = "DISABLED_BY_USER"
    case error = "ERROR"
}

/// Inputs produced by platform adapters. Adapters report only what the OS reported.
public enum Signal: Sendable {
    /// The OS explicitly reported whether SpyShield's OWN content is being captured. The only signal that can
    /// produce `.confirmed`. It says nothing about other apps.
    case screenCaptureState(at: Int64, active: Bool, source: DetectionSource)
    case callState(at: Int64, kind: CallKind, active: Bool, media: CallMedia = .unknown, incoming: Bool? = nil)
    case indicator(at: Int64, category: IndicatorCategory, active: Bool, source: DetectionSource, detail: String, appContext: String? = nil)
    case coverage(at: Int64, monitor: MonitorId, status: MonitorStatus)
}

public enum Phase: String, Sendable, Codable { case raised = "RAISED", resolved = "RESOLVED" }

/// Immutable record of a classification change. Contains no call content, contacts or audio.
public struct DetectionEvent: Sendable, Equatable, Codable, Identifiable {
    public let id: String
    public let timestampMillis: Int64
    public let source: DetectionSource
    public let osVersion: String
    public let appContext: String?
    public let classification: Classification
    public let phase: Phase
    public let confidence: Confidence
    public let evidence: String
    public let recommendedAction: String
    public let indicators: [IndicatorCategory]

    public init(id: String, timestampMillis: Int64, source: DetectionSource, osVersion: String, appContext: String?,
                classification: Classification, phase: Phase, confidence: Confidence, evidence: String,
                recommendedAction: String, indicators: [IndicatorCategory] = []) {
        self.id = id; self.timestampMillis = timestampMillis; self.source = source; self.osVersion = osVersion
        self.appContext = appContext; self.classification = classification; self.phase = phase
        self.confidence = confidence; self.evidence = evidence; self.recommendedAction = recommendedAction
        self.indicators = indicators
    }
}

public struct CallContext: Sendable, Equatable {
    public let kind: CallKind, media: CallMedia, incoming: Bool?
    public init(kind: CallKind, media: CallMedia, incoming: Bool?) { self.kind = kind; self.media = media; self.incoming = incoming }

    public var label: String {
        switch kind {
        case .cellular: return "Cellular call"
        case .whatsapp:
            switch media {
            case .audio: return "WhatsApp voice call"
            case .video: return "WhatsApp video call"
            case .unknown: return "Communication activity detected \u{2014} call type unknown."
            }
        case .otherApp, .unknownCallKit: return "Communication activity detected \u{2014} call type unknown."
        }
    }
}

public struct Assessment: Sendable, Equatable {
    public let classification: Classification
    public let threatLevel: ThreatLevel
    public let confidence: Confidence
    public let headline: String
    /// Plain-language statement of what this status does and does not mean.
    public let meaning: String
    public let activeIndicators: Set<IndicatorCategory>
    public let monitorStatus: [MonitorId: MonitorStatus]
    public let screenCaptureActive: Bool
    public let calls: [CallContext]
    public var isCallActive: Bool { !calls.isEmpty }
}

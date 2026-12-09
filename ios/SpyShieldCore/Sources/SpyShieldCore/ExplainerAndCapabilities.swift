import Foundation

public struct Explanation: Sendable, Equatable {
    public let summary: String, whatItMeans: String, whatItDoesNotMean: String, nextSteps: [String]
}

/// On-device, deterministic, evidence-grounded explanations. Reads events; cannot change them.
public enum EventExplainer {
    public static func explain(_ e: DetectionEvent) -> Explanation {
        switch e.classification {
        case .confirmed:
            return Explanation(summary: "The operating system reported screen capture affecting SpyShield.",
                whatItMeans: "A documented iOS API told SpyShield that its own visible content is being recorded, captured or mirrored.",
                whatItDoesNotMean: "It does not show that WhatsApp, a phone call or any other app is being recorded, and it cannot identify who is recording.",
                nextSteps: ["Stop viewing sensitive information in SpyShield.", "Check Control Centre for an active screen recording or mirroring.", "Review recently installed apps.", "Use Emergency Privacy Mode if you are unsure."])
        case .suspicious:
            let list = e.indicators.map(\.label).joined(separator: "; ")
            return Explanation(summary: "Several privacy indicators appeared during a call.",
                whatItMeans: "Indicators: " + (list.isEmpty ? "see evidence" : list) + ".",
                whatItDoesNotMean: "It is NOT confirmation that anyone is recording. These indicators can also come from legitimate apps.",
                nextSteps: ["Avoid sharing sensitive details on this call.", "Check whether you started a recording or screen share yourself.", "Consider ending the call or moving the conversation to a channel you trust."])
        case .unknown:
            return Explanation(summary: "SpyShield cannot verify the privacy of this situation.", whatItMeans: e.evidence,
                whatItDoesNotMean: "It does not mean recording is happening. It means no app on a phone can see whether the other side is recording.",
                nextSteps: ["Exercise caution with sensitive information.", "If a permission is missing, restore it in Protection settings."])
        case .clear:
            return Explanation(summary: "No supported indicators are present.", whatItMeans: "None of the signals SpyShield may observe suggest a problem.",
                whatItDoesNotMean: "It does not mean recording is impossible.",
                nextSteps: ["Keep protection enabled.", "Treat sensitive conversations with care regardless of this status."])
        }
    }
}

/// Guard for text produced by any language model: it may never assert more certainty than the engine did.
public enum AssistantGuard {
    private static let patterns: [String] = [
        #"\b(you are|you're|your (call|screen|conversation) (is|was|has been)) (being )?(recorded|recording)\b"#,
        #"\bsomeone is recording\b"#,
        #"\brecording (is|has been|was) confirmed\b"#,
        #"\b(identified|detected|located|found) (the|an?|your) (recording|recorder|spy|eavesdropper|device)\b"#,
    ]
    public static func isAcceptable(_ c: Classification, _ text: String) -> Bool {
        if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return false }
        let rules = c == .confirmed ? Array(patterns.dropFirst(3)) : patterns
        return !rules.contains { text.range(of: $0, options: [.regularExpression, .caseInsensitive]) != nil }
    }
}

public enum Support: String, Sendable { case supported, partial, unsupported }
public struct FeatureSupport: Sendable { public let name: String; public let support: Support; public let note: String }

/// What iOS does and does not allow. Used by the UI, docs and tests.
public enum IOSCapabilities {
    public static func features(osMajor: Int) -> [FeatureSupport] {
        [
            osMajor >= 17
                ? FeatureSupport(name: "Screen capture state (SpyShield's own content)", support: .supported, note: "UITraitCollection.sceneCaptureState reports recording, AirPlay and mirroring that include SpyShield's scene.")
                : FeatureSupport(name: "Screen capture state (SpyShield's own content)", support: .partial, note: "Uses UIScreen.isCaptured on iOS 16 and earlier."),
            FeatureSupport(name: "Screenshot taken", support: .supported, note: "userDidTakeScreenshotNotification fires after a screenshot of SpyShield; it cannot be prevented."),
            FeatureSupport(name: "Call start/end", support: .partial, note: "CXCallObserver sees calls handled by CallKit (cellular and most VoIP incl. WhatsApp) without identifying the app or the other party."),
            FeatureSupport(name: "WhatsApp call detection", support: .unsupported, note: "iOS has no notification-listener or foreground-app API for third-party apps."),
            FeatureSupport(name: "Installed recorder / remote-access apps", support: .unsupported, note: "iOS does not let apps list installed apps; only canOpenURL for declared schemes, which is unreliable and not used."),
            FeatureSupport(name: "Microphone / camera usage by other apps", support: .unsupported, note: "iOS shows an orange/green dot but does not expose it to apps."),
            FeatureSupport(name: "Detecting recording on another person's device", support: .unsupported, note: "No OS API exposes this on any platform."),
            FeatureSupport(name: "Muting, ending or inspecting other apps' calls", support: .unsupported, note: "Not permitted. SpyShield can open WhatsApp's own screen only via its URL scheme if the user chooses."),
        ]
    }
}

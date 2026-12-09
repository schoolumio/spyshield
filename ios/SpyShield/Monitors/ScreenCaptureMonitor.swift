import SwiftUI
import UIKit
import SpyShieldCore

/// iOS 17+: `UITraitCollection.sceneCaptureState` is the supported way to learn that THIS scene's content is being
/// recorded, AirPlayed or mirrored. It says nothing about other apps. Screenshots are reported separately by
/// `userDidTakeScreenshotNotification` after the fact (iOS cannot prevent them).
final class CaptureProbeView: UIView {
    var onChange: ((Bool) -> Void)?

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        isAccessibilityElement = false
        registerForTraitChanges([UITraitSceneCaptureState.self]) { (view: CaptureProbeView, _) in
            view.report()
        }
    }
    @available(*, unavailable) required init?(coder: NSCoder) { fatalError() }

    override func didMoveToWindow() { super.didMoveToWindow(); report() }

    private func report() {
        // `.unspecified` means the OS has not told us; treat it as "not captured" but not as a guarantee.
        onChange?(traitCollection.sceneCaptureState == .active)
    }
}

struct CaptureProbe: UIViewRepresentable {
    let onChange: (Bool) -> Void
    func makeUIView(context: Context) -> CaptureProbeView { let v = CaptureProbeView(); v.onChange = onChange; return v }
    func updateUIView(_ uiView: CaptureProbeView, context: Context) { uiView.onChange = onChange }
}

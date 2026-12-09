import CallKit
import AVFoundation
import SpyShieldCore

/// `CXCallObserver` reports start/end of calls that the system's CallKit stack handles (cellular and most VoIP apps,
/// including WhatsApp). It identifies neither the app nor the other party, so every call is reported as
/// "Communication activity detected \u{2014} call type unknown." No microphone permission is needed or requested.
final class CallObserver: NSObject, CXCallObserverDelegate {
    private let observer = CXCallObserver()
    private var connected: Set<UUID> = []
    private let sink: @Sendable (Signal) -> Void
    private let clock: @Sendable () -> Int64

    init(clock: @escaping @Sendable () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }, sink: @escaping @Sendable (Signal) -> Void) {
        self.sink = sink; self.clock = clock
        super.init()
        observer.setDelegate(self, queue: .main)
        sink(.coverage(at: clock(), monitor: .callState, status: .available))
        NotificationCenter.default.addObserver(self, selector: #selector(routeChanged(_:)), name: AVAudioSession.routeChangeNotification, object: nil)
    }

    func callObserver(_ callObserver: CXCallObserver, callChanged call: CXCall) {
        let before = !connected.isEmpty
        if call.hasEnded { connected.remove(call.uuid) } else if call.hasConnected { connected.insert(call.uuid) }
        let after = !connected.isEmpty
        if before != after {
            sink(.callState(at: clock(), kind: .unknownCallKit, active: after, media: .unknown, incoming: after ? !call.isOutgoing : nil))
        }
    }

    /// Weak indicator only: a new external audio device appeared. The engine ignores it outside calls.
    @objc private func routeChanged(_ n: Notification) {
        guard let raw = n.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
              AVAudioSession.RouteChangeReason(rawValue: raw) == .newDeviceAvailable, !connected.isEmpty else { return }
        sink(.indicator(at: clock(), category: .audioRouteChange, active: true, source: .audioRouting, detail: "An audio device was connected during the call."))
    }
}

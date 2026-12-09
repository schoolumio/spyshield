package io.spyshield.app.monitor

import io.spyshield.detection.Signal

/** Where platform monitors deliver what the OS reported. Implemented by ProtectionCoordinator. */
interface SignalSink {
    fun emit(signal: Signal)
    /** Raw count of other clients capturing audio; the coordinator decides if it is unexpected. */
    fun onAudioCaptureClients(count: Int)
    /** An audio device appeared mid-session; the coordinator decides if it counts (only during calls). */
    fun onAudioRouteChanged(detail: String)
}

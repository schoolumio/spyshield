package io.spyshield.app

import io.spyshield.app.monitor.SignalSink
import io.spyshield.detection.Signal

class RecordingSink : SignalSink {
    val signals = mutableListOf<Signal>()
    var captureCounts = mutableListOf<Int>()
    var routes = mutableListOf<String>()
    override fun emit(signal: Signal) { signals += signal }
    override fun onAudioCaptureClients(count: Int) { captureCounts += count }
    override fun onAudioRouteChanged(detail: String) { routes += detail }
}

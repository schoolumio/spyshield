package io.spyshield.app.protection

import io.spyshield.app.data.AppSettings
import io.spyshield.app.data.IncidentKind
import io.spyshield.app.data.IncidentRepository
import io.spyshield.app.data.SettingsRepository
import io.spyshield.app.monitor.AudioCaptureRule
import io.spyshield.app.monitor.CatalogApp
import io.spyshield.app.monitor.ScanResult
import io.spyshield.app.monitor.SignalSink
import io.spyshield.detection.CallKind
import io.spyshield.detection.CallMedia
import io.spyshield.detection.Classification
import io.spyshield.detection.Confidence
import io.spyshield.detection.DetectionEngine
import io.spyshield.detection.DetectionEvent
import io.spyshield.detection.DetectionSource
import io.spyshield.detection.EngineConfig
import io.spyshield.detection.IndicatorCategory
import io.spyshield.detection.MonitorId
import io.spyshield.detection.MonitorStatus
import io.spyshield.detection.Phase
import io.spyshield.detection.Signal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

fun interface AlertSink { fun alert(event: DetectionEvent, settings: AppSettings) }

data class ProtectionState(
    val assessment: io.spyshield.detection.Assessment,
    val protectionRunning: Boolean = false,
    val emergencyMode: Boolean = false,
    val captureClients: Int = 0,
    val whatsappInstalled: Boolean = false,
    val whatsappListenerConnected: Boolean = false,
    val riskApps: List<CatalogApp> = emptyList(),
    val lastEvent: DetectionEvent? = null,
    val sdkInt: Int = 0,
)

/**
 * The only owner of the DetectionEngine. All signals funnel through [scope], which must be confined
 * to a single thread (the engine is not thread-safe). Persists events locally and raises alerts.
 */
class ProtectionCoordinator(
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val incidents: IncidentRepository,
    private val alerts: AlertSink,
    private val sdkInt: Int,
    osVersion: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : SignalSink {

    private val engine = DetectionEngine(EngineConfig(osVersion), clock, newId)
    private val _state = MutableStateFlow(ProtectionState(engine.assessment, sdkInt = sdkInt))
    val state: StateFlow<ProtectionState> = _state.asStateFlow()

    private var captureClients = 0
    private var scan = ScanResult(emptySet(), emptyList())
    private var listenerConnected = false
    private var running = false
    private var lastEvent: DetectionEvent? = null
    /** Latest settings, pushed by the app's settings collector; avoids touching disk on the signal path. */
    private var current = AppSettings()

    override fun emit(signal: Signal) { scope.launch { apply(signal) } }

    override fun onAudioCaptureClients(count: Int) {
        scope.launch {
            captureClients = count
            val unexpected = AudioCaptureRule.isUnexpected(count, engine.assessment.calls)
            apply(
                Signal.Indicator(
                    clock(), IndicatorCategory.CONCURRENT_AUDIO_CAPTURE, unexpected, DetectionSource.AUDIO_RECORDING_CALLBACK,
                    "$count app(s) are capturing audio while a call is active. The OS does not say which app, " +
                        "and this does not prove recording.",
                ),
            )
        }
    }

    override fun onAudioRouteChanged(detail: String) {
        scope.launch {
            if (!engine.assessment.isCallActive) return@launch // only meaningful during a call
            apply(Signal.Indicator(clock(), IndicatorCategory.AUDIO_ROUTE_CHANGE, true, DetectionSource.AUDIO_ROUTING, detail))
        }
    }

    fun onWhatsAppCall(active: Boolean) =
        emit(Signal.CallState(clock(), CallKind.WHATSAPP, active, CallMedia.UNKNOWN))

    fun onWhatsAppListenerConnected(connected: Boolean) {
        scope.launch {
            listenerConnected = connected
            apply(
                Signal.Coverage(
                    clock(), MonitorId.WHATSAPP_NOTIFICATIONS,
                    if (connected) MonitorStatus.AVAILABLE else MonitorStatus.DISABLED_BY_USER,
                ),
            )
        }
    }

    fun onScan(result: ScanResult, signals: List<Signal.Indicator>) {
        scope.launch {
            scan = result
            signals.forEach { apply(it) }
        }
    }

    fun setRunning(value: Boolean) { scope.launch { running = value; publish() } }

    fun tick() { scope.launch { handle(engine.tick()) } }

    fun applySettings(s: AppSettings) {
        scope.launch { current = s; handle(engine.setSensitivity(s.sensitivity)) }
    }

    /** User-initiated. Records a local USER_ACTION incident and persists the flag. */
    fun setEmergencyMode(on: Boolean) {
        scope.launch {
            settings.update { it.emergencyMode(on) }
            current = current.copy(emergencyMode = on)
            val e = DetectionEvent(
                newId(), clock(), DetectionSource.USER_ACTION, "", null, Classification.CLEAR, Phase.RAISED, Confidence.NONE,
                if (on) "You turned on Emergency Privacy Mode. Sensitive data is hidden and optional data collection is off."
                else "You turned off Emergency Privacy Mode.",
                "Emergency Privacy Mode cannot stop external recording. Consider ending the call.",
            ).let { it.copy(osVersion = osVersionString) }
            incidents.record(e, IncidentKind.USER_ACTION)
            publish()
        }
    }

    private val osVersionString = osVersion

    private suspend fun apply(signal: Signal) {
        handle(engine.process(signal))
    }

    private suspend fun handle(events: List<DetectionEvent>) {
        if (events.isNotEmpty()) {
            val s = current
            events.forEach { e ->
                lastEvent = e
                incidents.record(e)
                if (AlertPolicy.shouldAlert(e, s)) alerts.alert(e, s)
            }
        }
        publish()
    }

    private fun publish() {
        val em = current.emergencyMode
        _state.value = ProtectionState(
            assessment = engine.assessment,
            protectionRunning = running,
            emergencyMode = em,
            captureClients = captureClients,
            whatsappInstalled = scan.whatsappInstalled.isNotEmpty(),
            whatsappListenerConnected = listenerConnected,
            riskApps = scan.riskApps,
            lastEvent = lastEvent,
            sdkInt = sdkInt,
        )
    }

}

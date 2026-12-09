package io.spyshield.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.spyshield.app.data.IncidentEntity
import io.spyshield.app.data.RetentionPolicy
import io.spyshield.app.data.toEvent
import io.spyshield.app.ui.AppViewModel
import io.spyshield.app.ui.Routes
import io.spyshield.app.ui.components.Body
import io.spyshield.app.ui.components.InfoRow
import io.spyshield.app.ui.components.LimitationNote
import io.spyshield.app.ui.components.PrimaryButton
import io.spyshield.app.ui.components.SecondaryButton
import io.spyshield.app.ui.components.SectionTitle
import io.spyshield.app.ui.components.SpyCard
import io.spyshield.app.ui.components.SpyScaffold
import io.spyshield.app.ui.components.StatusPill
import io.spyshield.app.ui.components.color
import io.spyshield.app.ui.components.icon
import io.spyshield.app.ui.theme.SpyColors
import io.spyshield.detection.Classification
import io.spyshield.detection.EventExplainer
import kotlinx.coroutines.launch

@Composable
fun ThreatAlertScreen(vm: AppViewModel, nav: NavHostController, id: String, snack: SnackbarHostState) {
    val state by vm.protection.collectAsStateWithLifecycle()
    val incident by produceState<IncidentEntity?>(null, id) { value = vm.incident(id) }
    val e = incident?.toEvent()
    val cls = e?.classification ?: state.assessment.classification

    SpyScaffold("Privacy alert", onBack = { nav.popBackStack() }, snackbar = snack) {
        SpyCard(accent = cls.color()) {
            StatusPill(cls.name.lowercase().replaceFirstChar { it.uppercase() }, cls.color(), cls.icon())
            Body(e?.evidence ?: state.assessment.meaning)
            if (e != null) Body(formatTime(e.timestampMillis), muted = true)
        }
        if (cls == Classification.SUSPICIOUS || cls == Classification.UNKNOWN) Body("This is not confirmation that anyone is recording.", muted = true)
        e?.let { Body("Recommended: ${it.recommendedAction}") }
        PrimaryButton("Turn on Emergency Privacy Mode", { vm.setEmergency(true) }, danger = cls == Classification.CONFIRMED)
        SecondaryButton("Mute microphone", vm::muteMic)
        SecondaryButton("See evidence", { nav.navigate(Routes.detail(id)) })
        SecondaryButton("Dismiss", { nav.popBackStack() })
    }
}

private val filters = listOf<Pair<String, (IncidentEntity) -> Boolean>>(
    "All" to { true },
    "Confirmed" to { it.classification == "CONFIRMED" && it.kind == "DETECTION" },
    "Suspicious" to { it.classification == "SUSPICIOUS" && it.kind == "DETECTION" },
    "Unknown" to { it.classification == "UNKNOWN" && it.kind == "DETECTION" },
    "My actions" to { it.kind == "USER_ACTION" },
)

@Composable
fun IncidentHistoryScreen(vm: AppViewModel, nav: NavHostController) {
    val incidents by vm.incidents.collectAsStateWithLifecycle()
    val premium by vm.premium.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(0) }
    SpyScaffold("Incident history", onBack = { nav.popBackStack() }) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filters.forEachIndexed { i, (name, _) -> FilterChip(filter == i, { filter = i }, { Text(name) }) }
        }
        val shown = incidents.filter(filters[filter].second)
        if (shown.isEmpty()) SpyCard { Body("Nothing to show. Only events SpyShield genuinely observed are listed — there is no sample data.", muted = true) }
        shown.forEach { IncidentRow(it) { nav.navigate(Routes.detail(it.id)) } }
        Body(
            if (premium) "Premium keeps up to ${RetentionPolicy.PREMIUM_DAYS} days of history on this device."
            else "Free keeps ${RetentionPolicy.FREE_DAYS} days / ${RetentionPolicy.FREE_MAX_ITEMS} events. Premium extends this.",
            muted = true,
        )
        if (!premium) SecondaryButton("See Premium", { nav.navigate(Routes.SUBSCRIPTION) })
    }
}

@Composable
fun IncidentDetailScreen(vm: AppViewModel, nav: NavHostController, id: String) {
    val incident by produceState<IncidentEntity?>(null, id) { value = vm.incident(id) }
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var network by remember { mutableStateOf(false) }

    SpyScaffold("Incident report", onBack = { nav.popBackStack() }) {
        val i = incident
        if (i == null) { Body("Loading… or this event is no longer stored."); return@SpyScaffold }
        val e = i.toEvent()
        val x = EventExplainer.explain(e)
        SpyCard(accent = e.classification.color()) {
            StatusPill(e.classification.name.lowercase().replaceFirstChar { it.uppercase() }, e.classification.color(), e.classification.icon())
            InfoRow("Event ID", e.id.take(8))
            InfoRow("Time", formatTime(e.timestampMillis))
            InfoRow("State", if (e.phase.name == "RAISED") "Raised" else "Ended")
            InfoRow("Source", e.source.displayName)
            InfoRow("OS version", e.osVersion.ifBlank { "n/a" })
            InfoRow("App context", e.appContext ?: "Not known")
            InfoRow("Confidence", e.confidence.name.lowercase().replaceFirstChar { it.uppercase() })
        }
        SectionTitle("Evidence")
        SpyCard { Body(e.evidence); e.indicators.forEach { Body("• ${it.label}", muted = true) } }
        SectionTitle("Recommended action")
        SpyCard { Body(e.recommendedAction) }
        SectionTitle("What this means")
        SpyCard { Body(x.whatItMeans); Body("What it does NOT mean: " + x.whatItDoesNotMean, muted = true); x.nextSteps.forEach { Body("• $it") } }

        SectionTitle("Ask the security assistant (optional)")
        LimitationNote("The assistant only explains the evidence above. It cannot detect recording, identify devices, or change this classification.")
        OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), label = { Text("e.g. What should I do if I suspect recording?") })
        PrimaryButton("Explain", {
            scope.launch { val r = vm.ask(e, question.ifBlank { null }); answer = r.text; network = r.usedNetwork }
        })
        answer?.let { SpyCard { Body(it); Body(if (network) "Generated by the optional online assistant from classification data only." else "Explained on this device from the recorded evidence.", muted = true) } }
    }
}

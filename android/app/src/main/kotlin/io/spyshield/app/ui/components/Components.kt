package io.spyshield.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.spyshield.app.ui.theme.SpyColors
import io.spyshield.detection.Classification
import io.spyshield.detection.ThreatLevel

fun ThreatLevel.color(): Color = when (this) { ThreatLevel.GREEN -> SpyColors.Green; ThreatLevel.YELLOW -> SpyColors.Yellow; ThreatLevel.RED -> SpyColors.Red }
fun ThreatLevel.icon(): ImageVector = when (this) { ThreatLevel.GREEN -> Icons.Filled.CheckCircle; ThreatLevel.YELLOW -> Icons.Filled.Warning; ThreatLevel.RED -> Icons.Filled.ErrorOutline }
fun ThreatLevel.word() = when (this) { ThreatLevel.GREEN -> "Green"; ThreatLevel.YELLOW -> "Yellow"; ThreatLevel.RED -> "Red" }
fun Classification.color(): Color = when (this) {
    Classification.CLEAR -> SpyColors.Green; Classification.UNKNOWN, Classification.SUSPICIOUS -> SpyColors.Yellow; Classification.CONFIRMED -> SpyColors.Red
}
fun Classification.icon(): ImageVector = when (this) {
    Classification.CLEAR -> Icons.Filled.CheckCircle; Classification.UNKNOWN -> Icons.Filled.HelpOutline
    Classification.SUSPICIOUS -> Icons.Filled.Warning; Classification.CONFIRMED -> Icons.Filled.ErrorOutline
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpyScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    snackbar: SnackbarHostState? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(SpyColors.Background)) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { snackbar?.let { SnackbarHost(it) } },
            topBar = {
                TopAppBar(
                    title = { Text(title, modifier = Modifier.semantics { heading() }) },
                    navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    actions = { actions() },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = SpyColors.Text, navigationIconContentColor = SpyColors.Text, actionIconContentColor = SpyColors.Text),
                )
            },
        ) { pad ->
            Column(
                Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
fun SpyCard(modifier: Modifier = Modifier, accent: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SpyColors.Surface),
        border = BorderStroke(1.dp, accent?.copy(alpha = 0.6f) ?: SpyColors.Outline),
    ) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
}

@Composable fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = SpyColors.ElectricSoft, modifier = Modifier.padding(top = 8.dp).semantics { heading() })

@Composable fun Body(text: String, muted: Boolean = false, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (muted) SpyColors.Muted else SpyColors.Text, modifier = modifier)

/** Colour is never the only signal: every status also carries an icon and a word. */
@Composable
fun StatusPill(label: String, color: Color, icon: ImageVector, modifier: Modifier = Modifier) {
    Row(
        modifier.background(color.copy(alpha = 0.15f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp).semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) =
    Button(
        onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (danger) SpyColors.Red else SpyColors.Electric),
    ) { Text(text, fontWeight = FontWeight.SemiBold) }

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    OutlinedButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SpyColors.Electric), colors = ButtonDefaults.outlinedButtonColors(contentColor = SpyColors.ElectricSoft),
    ) { Text(text) }

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChecked: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics(mergeDescendants = true) {
            role = Role.Switch; stateDescription = if (checked) "On" else "Off"
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = SpyColors.Text)
            if (subtitle != null) Body(subtitle, muted = true)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChecked, enabled = enabled)
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = SpyColors.Text) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = SpyColors.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
fun LimitationNote(text: String) = SpyCard(accent = SpyColors.Yellow) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Warning, null, tint = SpyColors.Yellow, modifier = Modifier.size(20.dp))
        Body(text)
    }
}

val ScreenPadding = PaddingValues(16.dp)

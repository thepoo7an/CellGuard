package io.github.thepoo7an.cellguard.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.thepoo7an.cellguard.domain.model.DefaultEndpoints
import io.github.thepoo7an.cellguard.domain.model.MonitoringProfile
import io.github.thepoo7an.cellguard.ui.components.MetricKeyValue
import io.github.thepoo7an.cellguard.ui.components.TelemetryCard
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.RadarSurface
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val settings = state.settings

  var probeUrlDraft by remember(settings.probeUrl) { mutableStateOf(settings.probeUrl) }
  var downloadUrlDraft by remember(settings.downloadUrl) { mutableStateOf(settings.downloadUrl) }
  var showClearDialog by remember { mutableStateOf(false) }

  if (showClearDialog) {
    AlertDialog(
      onDismissRequest = { showClearDialog = false },
      containerColor = RadarSurface,
      title = { Text("Clear Completed Sessions?") },
      text = {
        Text(
          "This permanently deletes all completed local sessions, signal samples, and event timelines from Room. Active sessions are preserved.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showClearDialog = false
            viewModel.clearCompletedSessions()
          },
          colors = ButtonDefaults.buttonColors(containerColor = FaultCrimson),
          modifier = Modifier.testTag("confirm_clear_history_button"),
        ) {
          Text("Clear All")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearDialog = false }) {
          Text("Cancel")
        }
      },
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("settings_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column {
        Text(
          text = "CONFIGURATION",
          style = MaterialTheme.typography.labelMedium,
          color = TacticalAmber,
        )
        Text(
          text = "Monitoring & Alert Settings",
          style = MaterialTheme.typography.headlineSmall,
        )
      }
    }

    state.feedbackMessage?.let { msg ->
      item {
        TelemetryCard(
          borderColor = SignalEmerald.copy(alpha = 0.6f),
          containerColor = SignalEmeraldContainer.copy(alpha = 0.5f),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(text = msg, style = MaterialTheme.typography.bodySmall, color = SignalEmerald)
            TextButton(onClick = viewModel::clearFeedback) {
              Text("OK", color = SignalEmerald)
            }
          }
        }
      }
    }

    // Monitoring Profiles & Sampling Interval
    item {
      TelemetryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Tune, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Default Monitoring Profile", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          MonitoringProfile.entries.forEach { profile ->
            FilterChip(
              selected = settings.defaultProfile == profile,
              onClick = { viewModel.setDefaultProfile(profile) },
              label = { Text(profile.title) },
              modifier = Modifier.weight(1f),
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = TacticalAmberContainer,
                selectedLabelColor = TacticalAmber,
              ),
            )
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Pause Between Download-Profile Batches", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          Text("${settings.downloadIntervalSec}s", style = MaterialTheme.typography.labelMedium, color = TacticalAmber)
        }
        Slider(
          value = settings.downloadIntervalSec.toFloat(),
          onValueChange = { viewModel.setDownloadInterval(it.roundToInt()) },
          valueRange = 5f..60f,
          steps = 10,
          colors = SliderDefaults.colors(
            thumbColor = TacticalAmber,
            activeTrackColor = TacticalAmber,
          ),
        )
      }
    }

    // Probe & Download Custom URLs
    item {
      TelemetryCard {
        Text("Probe & Download Endpoints", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Use standard HTTPS presets or enter your own test server URL.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
          value = probeUrlDraft,
          onValueChange = { probeUrlDraft = it },
          label = { Text("Stability Probe HTTPS URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("probe_url_input"),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DefaultEndpoints.probePresets.take(2).forEach { preset ->
            FilterChip(
              selected = probeUrlDraft == preset.url,
              onClick = { probeUrlDraft = preset.url },
              label = { Text(preset.name.substringBefore(" (")) },
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
          value = downloadUrlDraft,
          onValueChange = { downloadUrlDraft = it },
          label = { Text("Download Simulator HTTPS URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("download_url_input"),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DefaultEndpoints.downloadPresets.forEach { preset ->
            FilterChip(
              selected = downloadUrlDraft == preset.url,
              onClick = { downloadUrlDraft = preset.url },
              label = { Text(preset.name.substringBefore(" ")) },
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Button(
          onClick = { viewModel.saveEndpoints(probeUrlDraft, downloadUrlDraft) },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_endpoints_button"),
          colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber),
        ) {
          Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Save Endpoints")
        }
      }
    }

    // P1 Alert Thresholds
    item {
      TelemetryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            Icons.Filled.NotificationsActive,
            contentDescription = null,
            tint = TacticalAmber,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Quality & Cell-Change Alerts", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Quality Degradation Alerts", style = MaterialTheme.typography.bodyMedium)
            Text("Notify on slow HTTPS responses, probe failures, or overheating", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          }
          Switch(
            checked = settings.qualityAlertsEnabled,
            onCheckedChange = viewModel::toggleQualityAlerts,
            modifier = Modifier.testTag("toggle_quality_alerts"),
            colors = SwitchDefaults.colors(checkedThumbColor = TacticalAmber, checkedTrackColor = TacticalAmberContainer),
          )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Serving Cell Change Alerts", style = MaterialTheme.typography.bodyMedium)
            Text("Alert when the modem-reported serving Cell ID changes", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          }
          Switch(
            checked = settings.cellChangeAlertEnabled,
            onCheckedChange = viewModel::toggleCellChangeAlerts,
            modifier = Modifier.testTag("toggle_cell_alerts"),
            colors = SwitchDefaults.colors(checkedThumbColor = TacticalAmber, checkedTrackColor = TacticalAmberContainer),
          )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Slow HTTPS Response Threshold", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          Text("${settings.latencyAlertThresholdMs} ms", style = MaterialTheme.typography.labelMedium, color = TacticalAmber)
        }
        Slider(
          value = settings.latencyAlertThresholdMs.toFloat(),
          onValueChange = {
            viewModel.updateAlertThresholds(
              latencyMs = it.roundToInt(),
              failurePct = settings.probeFailureAlertThresholdPct,
              tempC = settings.highTempThresholdC,
            )
          },
          valueRange = 80f..400f,
          colors = SliderDefaults.colors(thumbColor = TacticalAmber, activeTrackColor = TacticalAmber),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("HTTPS Probe Failure Threshold", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          Text("${settings.probeFailureAlertThresholdPct}%", style = MaterialTheme.typography.labelMedium, color = FaultCrimson)
        }
        Slider(
          value = settings.probeFailureAlertThresholdPct.toFloat(),
          onValueChange = {
            viewModel.updateAlertThresholds(
              latencyMs = settings.latencyAlertThresholdMs,
              failurePct = it.roundToInt(),
              tempC = settings.highTempThresholdC,
            )
          },
          valueRange = 2f..25f,
          colors = SliderDefaults.colors(thumbColor = FaultCrimson, activeTrackColor = FaultCrimson),
        )
      }
    }

    // Local Room Storage & Hotspot Shortcut
    item {
      TelemetryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Outlined.Storage, contentDescription = null, tint = SignalEmerald, modifier = Modifier.size(20.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Offline Storage & Retention", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MetricKeyValue(label = "Signal Rows", value = state.totalSignalSamples.toString(), modifier = Modifier.weight(1f))
          MetricKeyValue(label = "Network Rows", value = state.totalNetworkSamples.toString(), modifier = Modifier.weight(1f))
          MetricKeyValue(label = "Retention", value = "${settings.retentionDays} days", modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(7, 14, 30).forEach { days ->
            FilterChip(
              selected = settings.retentionDays == days,
              onClick = { viewModel.setRetentionDays(days) },
              label = { Text("$days d") },
            )
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(
            onClick = viewModel::pruneOldSessions,
            modifier = Modifier.weight(1f).testTag("prune_sessions_button"),
            border = BorderStroke(1.dp, RadarOutline),
          ) {
            Text("Prune Old")
          }
          OutlinedButton(
            onClick = { showClearDialog = true },
            modifier = Modifier.weight(1f).testTag("clear_sessions_button"),
            border = BorderStroke(1.dp, FaultCrimson.copy(alpha = 0.6f)),
          ) {
            Icon(Icons.Filled.CleaningServices, contentDescription = null, tint = FaultCrimson, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Clear History", color = FaultCrimson)
          }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
          onClick = { runCatching { context.startActivity(viewModel.createHotspotSettingsIntent()) } },
          modifier = Modifier.fillMaxWidth().testTag("settings_hotspot_shortcut"),
          border = BorderStroke(1.dp, RadarOutline),
        ) {
          Icon(Icons.Outlined.Router, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Open System Hotspot & Tethering Settings")
          Spacer(modifier = Modifier.width(6.dp))
          Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
        }
      }
    }
  }
}

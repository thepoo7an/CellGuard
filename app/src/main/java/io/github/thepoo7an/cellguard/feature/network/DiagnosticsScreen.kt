package io.github.thepoo7an.cellguard.feature.network

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.thepoo7an.cellguard.R
import io.github.thepoo7an.cellguard.domain.model.DefaultEndpoints
import io.github.thepoo7an.cellguard.domain.model.ProbeAttempt
import io.github.thepoo7an.cellguard.ui.components.MetricKeyValue
import io.github.thepoo7an.cellguard.ui.components.StatusPill
import io.github.thepoo7an.cellguard.ui.components.TelemetryCard
import io.github.thepoo7an.cellguard.ui.components.TelemetryLineChart
import io.github.thepoo7an.cellguard.ui.components.formatShortTime
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimsonContainer
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.RadarSurface
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricLarge
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricSmall
import io.github.thepoo7an.cellguard.ui.theme.TextMuted
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary

@Composable
fun DiagnosticsScreen(
  viewModel: DiagnosticsViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  if (state.showDownloadConfirmDialog) {
    DownloadConfirmDialog(
      sizeMb = state.selectedDownloadSizeMb,
      targetUrl = state.selectedDownloadUrl,
      isMetered = state.network.isMetered,
      onConfirm = viewModel::startConfirmedDownloadTest,
      onDismiss = viewModel::dismissDownloadConfirmation,
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("diagnostics_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Column {
        Text(
          text = "NETWORK DIAGNOSTICS",
          style = MaterialTheme.typography.labelMedium,
          color = TacticalAmber,
        )
        Text(
          text = "Stability Probe & Download Test",
          style = MaterialTheme.typography.headlineSmall,
        )
      }
    }

    // Explicit Separation Switcher between Network Diagnostic Test & Download Performance Test
    item {
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
          selected = state.selectedTab == DiagnosticTab.STABILITY_PROBE,
          onClick = { viewModel.selectTab(DiagnosticTab.STABILITY_PROBE) },
          shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          modifier = Modifier.testTag("tab_stability_probe"),
          colors = SegmentedButtonDefaults.colors(
            activeContainerColor = TacticalAmberContainer,
            activeContentColor = TacticalAmber,
          ),
        ) {
          Text("Stability Probe")
        }
        SegmentedButton(
          selected = state.selectedTab == DiagnosticTab.DOWNLOAD_SIMULATOR,
          onClick = { viewModel.selectTab(DiagnosticTab.DOWNLOAD_SIMULATOR) },
          shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          modifier = Modifier.testTag("tab_download_simulator"),
          colors = SegmentedButtonDefaults.colors(
            activeContainerColor = TacticalAmberContainer,
            activeContentColor = TacticalAmber,
          ),
        ) {
          Text("Download Sim")
        }
      }
    }

    // Internet Validation vs Transport Status Strip (AC-03)
    item {
      TelemetryCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          MetricKeyValue(
            label = "Transport",
            value = state.network.transportType,
          )
          MetricKeyValue(
            label = "Internet Check",
            value = if (state.network.internetValidated) "VALIDATED" else "UNVALIDATED",
            valueColor = if (state.network.internetValidated) SignalEmerald else FaultCrimson,
          )
          MetricKeyValue(
            label = "Metered",
            value = if (state.network.isMetered) "Yes" else "No",
          )
        }
      }
    }

    if (state.selectedTab == DiagnosticTab.STABILITY_PROBE) {
      item {
        StabilityProbeSection(
          state = state,
          onSelectProbeCount = viewModel::selectProbeCount,
          onSelectProbeUrl = viewModel::selectProbeUrl,
          onRun = viewModel::runStabilityProbe,
          onCancel = viewModel::cancelStabilityProbe,
        )
      }
    } else {
      item {
        DownloadSimulatorSection(
          state = state,
          onSelectSizeMb = viewModel::selectDownloadSizeMb,
          onSelectDownloadUrl = viewModel::selectDownloadUrl,
          onRequestStart = viewModel::requestDownloadConfirmation,
          onCancel = viewModel::cancelDownloadTest,
        )
      }
    }

    // Recent Disruption Log
    item {
      TelemetryCard {
        Text(
          text = "Recent Disruption & Handover Log",
          style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (state.recentEvents.isEmpty()) {
          Text(
            text = "No disruptions logged yet. Start a monitoring session to record outages, unvalidated intervals, and cell changes.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        } else {
          state.recentEvents.take(8).forEachIndexed { idx, ev ->
            if (idx > 0) {
              HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = RadarOutline)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(text = ev.title, style = MaterialTheme.typography.titleSmall)
                Text(
                  text = ev.details,
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = formatShortTime(ev.timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StabilityProbeSection(
  state: DiagnosticsUiState,
  onSelectProbeCount: (Int) -> Unit,
  onSelectProbeUrl: (String) -> Unit,
  onRun: () -> Unit,
  onCancel: () -> Unit,
) {
  TelemetryCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Filled.NetworkCheck,
        contentDescription = "Stability probe",
        tint = TacticalAmber,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text("HTTPS Stability Probe", style = MaterialTheme.typography.titleMedium)
    }

    Spacer(modifier = Modifier.height(10.dp))
    Text("TARGET ENDPOINT", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    Spacer(modifier = Modifier.height(6.dp))

    val options = buildList {
      addAll(DefaultEndpoints.probePresets)
      if (none { it.url == state.settings.probeUrl }) {
        add(
          io.github.thepoo7an.cellguard.domain.model.PresetEndpoint(
            name = "Custom URL",
            url = state.settings.probeUrl,
            description = "Configured in Settings",
          )
        )
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      options.forEach { preset ->
        FilterChip(
          selected = state.selectedProbeUrl == preset.url,
          onClick = { onSelectProbeUrl(preset.url) },
          label = { Text("${preset.name} (${preset.url.removePrefix("https://").take(26)})", maxLines = 1) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = TacticalAmberContainer,
            selectedLabelColor = TacticalAmber,
          ),
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))
    Text("PROBE COUNT", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(5, 8, 12).forEach { count ->
        FilterChip(
          selected = state.probeCount == count,
          onClick = { onSelectProbeCount(count) },
          label = { Text("$count probes") },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = SignalEmeraldContainer,
            selectedLabelColor = SignalEmerald,
          ),
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
    if (state.isProbeRunning) {
      OutlinedButton(
        onClick = onCancel,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cancel_probe_button"),
        border = BorderStroke(1.dp, FaultCrimson),
      ) {
        Icon(Icons.Filled.Stop, contentDescription = null, tint = FaultCrimson)
        Spacer(modifier = Modifier.width(6.dp))
        Text("Cancel Probe (${state.liveAttempts.size}/${state.probeCount})", color = FaultCrimson)
      }
    } else {
      Button(
        onClick = onRun,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_stability_probe_button"),
        colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber),
      ) {
        Text("Run Stability Probe")
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    if (state.liveAttempts.isNotEmpty()) {
      ProbeBarChart(attempts = state.liveAttempts)
      Spacer(modifier = Modifier.height(12.dp))
    }

    val result = state.latestProbeResult
    if (result != null) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MetricKeyValue(
          label = "HTTPS Median",
          value = result.medianLatencyMs?.let { "${it.toInt()} ms" } ?: "Failed",
          valueColor = SignalEmerald,
          modifier = Modifier.weight(1f),
        )
        MetricKeyValue(
          label = "HTTPS P95",
          value = result.p95LatencyMs?.let { "${it.toInt()} ms" } ?: "--",
          modifier = Modifier.weight(1f),
        )
        MetricKeyValue(
          label = "Variation",
          value = result.jitterMs?.let { "${"%.1f".format(it)} ms" } ?: "--",
          modifier = Modifier.weight(1f),
        )
        MetricKeyValue(
          label = "Failures",
          value = "${"%.0f".format(result.probeFailurePercent)}%",
          valueColor = if (result.probeFailurePercent == 0.0) SignalEmerald else FaultCrimson,
          modifier = Modifier.weight(0.8f),
        )
      }
      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceContainer)
          .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Outlined.Info,
          contentDescription = "Methodology",
          tint = TextSecondary,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Method: ${result.methodology} • Data used: ${"%.1f".format(result.bytesTransferred / 1024.0)} KB",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }
    }
  }
}

@Composable
private fun ProbeBarChart(attempts: List<ProbeAttempt>) {
  val maxMs = (attempts.mapNotNull { it.responseTimeMs }.maxOrNull() ?: 100.0).coerceAtLeast(50.0)
  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(84.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(MaterialTheme.colorScheme.surfaceContainer)
      .padding(horizontal = 10.dp, vertical = 10.dp),
  ) {
    val gap = 6.dp.toPx()
    val count = attempts.size.coerceAtLeast(1)
    val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(6f)

    attempts.forEachIndexed { idx, attempt ->
      val left = idx * (barWidth + gap)
      if (!attempt.success || attempt.responseTimeMs == null) {
        drawRoundRect(
          color = FaultCrimson,
          topLeft = Offset(left, size.height * 0.25f),
          size = Size(barWidth, size.height * 0.75f),
          cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
      } else {
        val frac = (attempt.responseTimeMs / maxMs).toFloat().coerceIn(0.12f, 1f)
        val barH = size.height * frac
        val color = when {
          attempt.responseTimeMs < 110.0 -> SignalEmerald
          attempt.responseTimeMs < 200.0 -> TacticalAmber
          else -> FaultCrimson
        }
        drawRoundRect(
          color = color,
          topLeft = Offset(left, size.height - barH),
          size = Size(barWidth, barH),
          cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
      }
    }
  }
}

@Composable
private fun DownloadSimulatorSection(
  state: DiagnosticsUiState,
  onSelectSizeMb: (Int) -> Unit,
  onSelectDownloadUrl: (String) -> Unit,
  onRequestStart: () -> Unit,
  onCancel: () -> Unit,
) {
  val dl = state.downloadProgress

  TelemetryCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Filled.CloudDownload,
        contentDescription = "Download simulator",
        tint = SignalEmerald,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text("Download Performance Simulator", style = MaterialTheme.typography.titleMedium)
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = stringResource(R.string.disclaimer_download_scope),
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
    )

    Spacer(modifier = Modifier.height(10.dp))
    Text("TRANSFER PAYLOAD SIZE", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(10, 25, 50, 100).forEach { mb ->
        FilterChip(
          selected = state.selectedDownloadSizeMb == mb,
          onClick = { onSelectSizeMb(mb) },
          enabled = !dl.isRunning,
          label = { Text("${mb} MB") },
          modifier = Modifier.testTag("dl_size_${mb}"),
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = TacticalAmberContainer,
            selectedLabelColor = TacticalAmber,
          ),
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text("TEST SERVER", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    val dlOptions = buildList {
      addAll(DefaultEndpoints.downloadPresets)
      if (none { it.url == state.settings.downloadUrl }) {
        add(
          io.github.thepoo7an.cellguard.domain.model.PresetEndpoint(
            name = "Custom Download URL",
            url = state.settings.downloadUrl,
            description = "Configured in Settings",
          )
        )
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      dlOptions.forEach { preset ->
        FilterChip(
          selected = state.selectedDownloadUrl == preset.url,
          onClick = { onSelectDownloadUrl(preset.url) },
          enabled = !dl.isRunning,
          label = { Text(preset.name, maxLines = 1) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = SignalEmeraldContainer,
            selectedLabelColor = SignalEmerald,
          ),
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
    if (dl.isRunning) {
      OutlinedButton(
        onClick = onCancel,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cancel_download_button"),
        border = BorderStroke(1.dp, FaultCrimson),
      ) {
        Icon(Icons.Filled.Stop, contentDescription = null, tint = FaultCrimson)
        Spacer(modifier = Modifier.width(6.dp))
        Text("Cancel Download", color = FaultCrimson)
      }
    } else {
      Button(
        onClick = onRequestStart,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_download_sim_button"),
        colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald),
      ) {
        Text("Start ${state.selectedDownloadSizeMb} MB Download Test")
      }
    }

    if (dl.isRunning || dl.downloadedBytes > 0 || dl.errorMessage != null) {
      Spacer(modifier = Modifier.height(14.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
      ) {
        Column {
          Text("THROUGHPUT", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
          Text(
            text = "${"%.2f".format(if (dl.isRunning) dl.currentMbps else dl.avgMbps)} Mbps",
            style = TelemetryMetricLarge,
            color = SignalEmerald,
          )
        }
        val pct = if (dl.targetBytes > 0) {
          (dl.downloadedBytes.toFloat() / dl.targetBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f
        StatusPill(
          text = "${"%.1f".format(dl.downloadedBytes / (1024.0 * 1024.0))} / ${state.selectedDownloadSizeMb} MB",
          accentColor = TacticalAmber,
          containerColor = TacticalAmberContainer,
        )
      }

      Spacer(modifier = Modifier.height(8.dp))
      val progress = if (dl.targetBytes > 0) {
        (dl.downloadedBytes.toFloat() / dl.targetBytes.toFloat()).coerceIn(0f, 1f)
      } else 0f
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
        color = SignalEmerald,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      )

      Spacer(modifier = Modifier.height(12.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MetricKeyValue(label = "Average", value = "${"%.1f".format(dl.avgMbps)} Mbps", modifier = Modifier.weight(1f))
        MetricKeyValue(label = "Peak", value = "${"%.1f".format(dl.peakMbps)} Mbps", modifier = Modifier.weight(1f))
        MetricKeyValue(label = "Min", value = "${"%.1f".format(dl.minMbps)} Mbps", modifier = Modifier.weight(1f))
        MetricKeyValue(
          label = "Handovers",
          value = dl.cellHandoversDuringTest.toString(),
          valueColor = if (dl.cellHandoversDuringTest > 0) TacticalAmber else SignalEmerald,
          modifier = Modifier.weight(0.9f),
        )
      }

      Spacer(modifier = Modifier.height(10.dp))
      TelemetryLineChart(
        values = dl.speedHistory.map { it.speedMbps },
        lineColor = SignalEmerald,
        emptyLabel = "Measuring streaming speed curve…",
      )

      dl.errorMessage?.let { err ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = err, style = MaterialTheme.typography.bodySmall, color = FaultCrimson)
      }
    }
  }
}

@Composable
private fun DownloadConfirmDialog(
  sizeMb: Int,
  targetUrl: String,
  isMetered: Boolean,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = RadarSurface,
    icon = {
      Icon(
        imageVector = Icons.Outlined.WarningAmber,
        contentDescription = "Data usage warning",
        tint = TacticalAmber,
      )
    },
    title = { Text("Confirm Download Data Usage") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "This simulation will download up to $sizeMb MB over your active ${if (isMetered) "metered cellular" else "network"} connection.",
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          text = "Endpoint: $targetUrl",
          style = TelemetryMetricSmall,
          color = TacticalAmber,
        )
        Text(
          text = stringResource(R.string.disclaimer_download_scope),
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber),
        modifier = Modifier.testTag("confirm_download_data_button"),
      ) {
        Text("Download $sizeMb MB")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

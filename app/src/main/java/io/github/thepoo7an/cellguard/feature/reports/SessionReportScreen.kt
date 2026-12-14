package io.github.thepoo7an.cellguard.feature.reports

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.thepoo7an.cellguard.domain.model.AlertSeverity
import io.github.thepoo7an.cellguard.domain.model.DiagnosisFinding
import io.github.thepoo7an.cellguard.domain.model.EventType
import io.github.thepoo7an.cellguard.feature.sessions.SessionReportUiState
import io.github.thepoo7an.cellguard.feature.sessions.SessionsViewModel
import io.github.thepoo7an.cellguard.ui.components.MetricKeyValue
import io.github.thepoo7an.cellguard.ui.components.RatioArcGauge
import io.github.thepoo7an.cellguard.ui.components.StatusPill
import io.github.thepoo7an.cellguard.ui.components.TelemetryCard
import io.github.thepoo7an.cellguard.ui.components.TelemetryLineChart
import io.github.thepoo7an.cellguard.ui.components.formatDurationSeconds
import io.github.thepoo7an.cellguard.ui.components.formatShortTime
import io.github.thepoo7an.cellguard.ui.components.formatTimestamp
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimsonContainer
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TextMuted
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary

@Composable
fun SessionReportScreen(
  sessionId: String,
  viewModel: SessionsViewModel,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val reportFlow = remember(sessionId) { viewModel.observeReport(sessionId) }
  val state by reportFlow.collectAsStateWithLifecycle(initialValue = SessionReportUiState())

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("session_report_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onNavigateBack,
          modifier = Modifier.testTag("report_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back to sessions",
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column {
          Text(
            text = "SESSION DIAGNOSTIC REPORT",
            style = MaterialTheme.typography.labelMedium,
            color = TacticalAmber,
          )
          Text(
            text = state.session?.let { "${it.operatorName ?: "Cellular"} • ${it.profile}" } ?: "Session Report",
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }
    }

    val summary = state.summary
    val session = state.session
    if (summary == null || session == null) {
      item {
        TelemetryCard {
          Text(
            text = if (state.isLoading) "Computing local report…" else "Session not found in local database.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
        }
      }
      return@LazyColumn
    }

    if (!summary.hasSufficientData) {
      item {
        TelemetryCard(borderColor = TacticalAmber.copy(alpha = 0.55f)) {
          Text("INSUFFICIENT NETWORK SAMPLES", style = MaterialTheme.typography.labelMedium, color = TacticalAmber)
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            "At least three network samples are required before CellGuard presents validated-route ratios or root-cause conclusions.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      }
    }

    // Hero KPI: usable network sample ratio and platform-validated availability
    item {
      TelemetryCard(borderColor = TacticalAmber.copy(alpha = 0.55f)) {
        Text(
          text = formatTimestamp(session.startedAt),
          style = MaterialTheme.typography.labelMedium,
          color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          RatioArcGauge(
            ratioPct = summary.usableNetworkSampleRatioPct.takeIf { summary.hasSufficientData },
            label = if (summary.hasSufficientData) "USABLE CHECKS" else "NO DATA",
            size = 122.dp,
          )
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            MetricKeyValue(
              label = "Active Duration",
              value = formatDurationSeconds(summary.durationMs / 1000L),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              MetricKeyValue(
                label = "Validated Checks",
                value = if (summary.hasSufficientData) "${"%.1f".format(summary.validatedCheckRatioPct)}%" else "--",
                valueColor = if (summary.validatedCheckRatioPct >= 95.0) SignalEmerald else TacticalAmber,
                modifier = Modifier.weight(1f),
              )
              MetricKeyValue(
                label = "Path Events / Hr",
                value = "${"%.1f".format(summary.outagesPerHour)}",
                valueColor = if (summary.outageCount == 0) SignalEmerald else FaultCrimson,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }

    // Network Diagnosis Engine Output
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "PROBABLE ROOT-CAUSE DIAGNOSIS",
          style = MaterialTheme.typography.labelMedium,
          color = TacticalAmber,
        )
        summary.findings.forEach { finding ->
          DiagnosisFindingCard(finding = finding)
        }
      }
    }

    // Complete Metrics Grid
    item {
      TelemetryCard {
        Text("Latency, Signal & Handover Metrics", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricKeyValue(
            label = "Median HTTPS",
            value = summary.medianLatencyMs?.let { "${it.toInt()} ms" } ?: "--",
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "P95 HTTPS",
            value = summary.p95LatencyMs?.let { "${it.toInt()} ms" } ?: "--",
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Avg Variation",
            value = summary.avgJitterMs?.let { "${"%.1f".format(it)} ms" } ?: "--",
            modifier = Modifier.weight(1f),
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricKeyValue(
            label = "Probe Failure",
            value = summary.avgProbeFailurePct?.let { "${"%.1f".format(it)}%" } ?: "--",
            valueColor = if ((summary.avgProbeFailurePct ?: 0.0) < 3.0) SignalEmerald else FaultCrimson,
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Avg / Min RSRP",
            value = "${summary.avgRsrpDbm ?: "--"} / ${summary.minRsrpDbm ?: "--"}",
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Peak Temp",
            value = summary.maxTempC?.let { "${"%.1f".format(it)}°C" } ?: "--",
            modifier = Modifier.weight(1f),
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          MetricKeyValue(
            label = "Cell Changes",
            value = summary.cellChangeCount.toString(),
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Drop-Correlated",
            value = summary.correlatedHandoverDrops.toString(),
            valueColor = if (summary.correlatedHandoverDrops > 0) FaultCrimson else SignalEmerald,
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Samples",
            value = "${state.signalSamples.size} sig / ${state.networkSamples.size} net",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // Time-series Charts with Vertical Amber Cell-Change Markers
    item {
      val start = session.startedAt
      val span = summary.durationMs.coerceAtLeast(1L).toFloat()
      val cellChangeFractions = state.events
        .filter { it.eventType == EventType.CELL_CHANGED.name }
        .map { ((it.timestamp - start).toFloat() / span).coerceIn(0f, 1f) }

      TelemetryCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Telemetry Trends", style = MaterialTheme.typography.titleMedium)
          if (cellChangeFractions.isNotEmpty()) {
            StatusPill(
              text = "AMBER LINES = CELL CHANGE",
              accentColor = TacticalAmber,
              containerColor = TacticalAmberContainer,
            )
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text("RSRP SIGNAL (dBm)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        TelemetryLineChart(
          values = state.signalSamples.mapNotNull { it.rsrp?.toDouble() },
          lineColor = SignalEmerald,
          markerFractions = cellChangeFractions,
          emptyLabel = "Not enough RSRP samples in this session",
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text("HTTPS RESPONSE TIME (ms)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Spacer(modifier = Modifier.height(6.dp))
        TelemetryLineChart(
          values = state.networkSamples.mapNotNull { it.latencyMs },
          lineColor = TacticalAmber,
          markerFractions = cellChangeFractions,
          emptyLabel = "Not enough latency probe samples in this session",
        )
      }
    }

    // Monitoring Resource Overhead Card (AC-10)
    item {
      TelemetryCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.BatteryStd,
            contentDescription = "Monitoring overhead",
            tint = SignalEmerald,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Monitoring Overhead", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MetricKeyValue(
            label = "Est. Test Traffic",
            value = "${"%.1f".format(summary.monitoringDataKb)} KB",
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Battery Level Δ",
            value = summary.batteryLevelDeltaPct?.let { delta ->
              "${if (delta > 0) "+" else ""}$delta%"
            } ?: "--",
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Δ / Wall Hour",
            value = summary.batteryLevelDeltaPerWallHour?.let { delta ->
              "${if (delta > 0) "+" else ""}${"%.1f".format(delta)}%/hr"
            } ?: "--",
            modifier = Modifier.weight(1f),
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          "Battery delta covers the full wall-clock session and is not an app-only power measurement.",
          style = MaterialTheme.typography.bodySmall,
          color = TextMuted,
        )
      }
    }

    // Chronological Events Timeline
    item {
      TelemetryCard {
        Text("Session Event Timeline (${state.events.size})", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(8.dp))
        if (state.events.isEmpty()) {
          Text(
            text = "No disruption events occurred during this session.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        } else {
          state.events.forEachIndexed { idx, ev ->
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
private fun DiagnosisFindingCard(finding: DiagnosisFinding) {
  val (bg, accent, icon) = when (finding.severity) {
    AlertSeverity.CRITICAL -> Triple(FaultCrimsonContainer, FaultCrimson, Icons.Filled.Error)
    AlertSeverity.WARNING -> Triple(TacticalAmberContainer, TacticalAmber, Icons.Filled.Warning)
    AlertSeverity.INFO -> Triple(SignalEmeraldContainer, SignalEmerald, Icons.Filled.CheckCircle)
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = bg.copy(alpha = 0.65f),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = icon,
          contentDescription = finding.category.title,
          tint = accent,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = finding.headline,
          style = MaterialTheme.typography.titleMedium,
          color = accent,
        )
      }
      Text(
        text = finding.evidence,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "Action: ${finding.recommendation}",
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
      )
    }
  }
}

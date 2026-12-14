package io.github.thepoo7an.cellguard.feature.signal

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.thepoo7an.cellguard.ui.components.FreshnessChip
import io.github.thepoo7an.cellguard.ui.components.MetricKeyValue
import io.github.thepoo7an.cellguard.ui.components.PermissionPromptCard
import io.github.thepoo7an.cellguard.ui.components.RadarSignalGauge
import io.github.thepoo7an.cellguard.ui.components.StatusPill
import io.github.thepoo7an.cellguard.ui.components.TelemetryCard
import io.github.thepoo7an.cellguard.ui.components.TelemetryLineChart
import io.github.thepoo7an.cellguard.ui.components.formatShortTime
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimsonContainer
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricSmall
import io.github.thepoo7an.cellguard.ui.theme.TextMuted
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary

@Composable
fun CellularScreen(
  viewModel: CellularViewModel,
  missingPermissionsSummary: String?,
  onRequestPermissions: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val cell = state.snapshot

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("cellular_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = "CELLULAR TELEMETRY",
            style = MaterialTheme.typography.labelMedium,
            color = TacticalAmber,
          )
          Text(
            text = "Serving Cell & Radio Link",
            style = MaterialTheme.typography.headlineSmall,
          )
        }
        IconButton(
          onClick = viewModel::refreshModem,
          modifier = Modifier.testTag("cellular_refresh_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = "Request cell info update",
            tint = TacticalAmber,
          )
        }
      }
    }

    if (missingPermissionsSummary != null) {
      item {
        PermissionPromptCard(
          missingSummary = missingPermissionsSummary,
          onRequestPermissions = onRequestPermissions,
        )
      }
    }

    // Serving Cell Identity Card
    item {
      TelemetryCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.CellTower,
              contentDescription = "Serving cell",
              tint = SignalEmerald,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = cell.operatorName ?: "Operator Unavailable",
              style = MaterialTheme.typography.titleMedium,
            )
          }
          FreshnessChip(freshness = cell.freshness)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          RadarSignalGauge(
            rsrpDbm = cell.rsrp,
            qualityLabel = cell.qualityLabel,
            networkType = cell.networkType,
            size = 128.dp,
          )

          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              MetricKeyValue(
                label = "Cell ID",
                value = cell.cellId?.toString() ?: "Unavailable",
                modifier = Modifier.weight(1f),
              )
              MetricKeyValue(
                label = "PCI",
                value = cell.pci?.toString() ?: "--",
                modifier = Modifier.weight(0.7f),
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              MetricKeyValue(
                label = "Band",
                value = cell.band?.let { "Band $it" } ?: "--",
                valueColor = TacticalAmber,
                modifier = Modifier.weight(1f),
              )
              MetricKeyValue(
                label = "ARFCN",
                value = cell.earfcn?.toString() ?: "--",
                modifier = Modifier.weight(0.7f),
              )
            }
            MetricKeyValue(
              label = "Last Updated",
              value = formatShortTime(cell.timestamp),
              valueColor = TextSecondary,
            )
          }
        }
      }
    }

    // Radio Quality Breakdown Card (RSRP / RSRQ / SINR / Level)
    item {
      TelemetryCard {
        Text(
          text = "Signal Quality Breakdown",
          style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(12.dp))
        SignalThresholdBar(
          label = "RSRP (Reference Signal Power)",
          valueText = cell.rsrp?.let { "$it dBm" } ?: "Not reported",
          fraction = cell.rsrp?.let { ((it + 130f) / 70f).coerceIn(0f, 1f) } ?: 0f,
          goodRangeHint = "Target >= -98 dBm",
        )
        Spacer(modifier = Modifier.height(10.dp))
        SignalThresholdBar(
          label = "RSRQ (Signal Quality / Load)",
          valueText = cell.rsrq?.let { "$it dB" } ?: "Not reported",
          fraction = cell.rsrq?.let { ((it + 20f) / 17f).coerceIn(0f, 1f) } ?: 0f,
          goodRangeHint = "Target >= -11 dB",
        )
        Spacer(modifier = Modifier.height(10.dp))
        SignalThresholdBar(
          label = "SINR (Signal-to-Noise Ratio)",
          valueText = cell.sinr?.let { "${"%.1f".format(it)} dB" } ?: "Not reported",
          fraction = cell.sinr?.let { ((it.toFloat() + 5f) / 35f).coerceIn(0f, 1f) } ?: 0f,
          goodRangeHint = "Target >= 10 dB",
        )
        Spacer(modifier = Modifier.height(12.dp))
        TelemetryLineChart(
          values = state.rsrpHistory,
          lineColor = SignalEmerald,
          emptyLabel = "Start a monitoring session to plot RSRP stability over time",
        )
      }
    }

    // P1 Cell Handover History Card
    item {
      TelemetryCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.SwapHoriz,
              contentDescription = "Cell handover history",
              tint = TacticalAmber,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Cell ID Handover History",
              style = MaterialTheme.typography.titleMedium,
            )
          }
          StatusPill(
            text = "${state.cellChangeHistory.size} CHANGES",
            accentColor = TacticalAmber,
            containerColor = TacticalAmberContainer,
          )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (state.cellChangeHistory.isEmpty()) {
          Text(
            text = "No serving Cell ID changes observed yet. CellGuard logs each detected transition with its timestamp and RSRP.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        } else {
          state.cellChangeHistory.take(10).forEachIndexed { idx, record ->
            if (idx > 0) {
              HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = RadarOutline,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${record.previousCellId ?: "?"} → ${record.newCellId ?: "?"}",
                  style = TelemetryMetricSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "${formatShortTime(record.timestamp)} • PCI ${record.newPci ?: "--"} • RSRP ${record.rsrpAtChange ?: "--"} dBm",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
              if (record.correlatedDegradation) {
                StatusPill(
                  text = "WEAK TARGET",
                  accentColor = FaultCrimson,
                  containerColor = FaultCrimsonContainer,
                )
              }
            }
          }
        }
      }
    }

    // Neighbor Cells Table
    item {
      TelemetryCard {
        Text(
          text = "Neighbor Cells (${cell.neighbors.size})",
          style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Modem-reported neighbors are informational only; unrooted Android cannot force-lock to a specific tower.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
          )
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (cell.neighbors.isEmpty()) {
          Text(
            text = "No neighbor cells reported by modem.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        } else {
          cell.neighbors.forEachIndexed { idx, n ->
            if (idx > 0) {
              HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = RadarOutline)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "${n.networkType} • PCI ${n.pci ?: "--"}",
                style = TelemetryMetricSmall,
              )
              Text(
                text = "RSRP ${n.rsrp ?: "--"} dBm • ARFCN ${n.earfcn ?: "--"}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SignalThresholdBar(
  label: String,
  valueText: String,
  fraction: Float,
  goodRangeHint: String,
) {
  val barColor = when {
    fraction >= 0.6f -> SignalEmerald
    fraction >= 0.35f -> TacticalAmber
    fraction > 0f -> FaultCrimson
    else -> TextMuted
  }
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
      Text(text = valueText, style = TelemetryMetricSmall, color = barColor)
    }
    Spacer(modifier = Modifier.height(4.dp))
    LinearProgressIndicator(
      progress = { fraction },
      modifier = Modifier
        .fillMaxWidth()
        .height(6.dp)
        .clip(RoundedCornerShape(4.dp)),
      color = barColor,
      trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(text = goodRangeHint, style = MaterialTheme.typography.labelSmall, color = TextMuted)
  }
}

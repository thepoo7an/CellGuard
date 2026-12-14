package io.github.thepoo7an.cellguard.feature.dashboard

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.thepoo7an.cellguard.R
import io.github.thepoo7an.cellguard.domain.model.AdvicePriority
import io.github.thepoo7an.cellguard.domain.model.HotspotState
import io.github.thepoo7an.cellguard.domain.model.MonitoringProfile
import io.github.thepoo7an.cellguard.domain.model.OptimizationAdvice
import io.github.thepoo7an.cellguard.domain.model.SessionStatus
import io.github.thepoo7an.cellguard.ui.components.AlertBannerCard
import io.github.thepoo7an.cellguard.ui.components.FreshnessChip
import io.github.thepoo7an.cellguard.ui.components.MetricKeyValue
import io.github.thepoo7an.cellguard.ui.components.PermissionPromptCard
import io.github.thepoo7an.cellguard.ui.components.RadarSignalGauge
import io.github.thepoo7an.cellguard.ui.components.StatusPill
import io.github.thepoo7an.cellguard.ui.components.TelemetryCard
import io.github.thepoo7an.cellguard.ui.components.TelemetryLineChart
import io.github.thepoo7an.cellguard.ui.components.formatDurationSeconds
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimsonContainer
import io.github.thepoo7an.cellguard.ui.theme.RadarBackground
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.RadarSurface
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricLarge
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricMedium
import io.github.thepoo7an.cellguard.ui.theme.TextMuted
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
  viewModel: DashboardViewModel,
  missingPermissionsSummary: String?,
  onRequestPermissions: () -> Unit,
  onOpenDiagnostics: () -> Unit,
  onOpenActiveReport: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("dashboard_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Hero Session Radar Control Card
    item {
      SessionControlHeroCard(
        state = state,
        onSelectProfile = viewModel::selectProfile,
        onStart = viewModel::startSession,
        onPause = viewModel::pauseSession,
        onResume = viewModel::resumeSession,
        onStop = viewModel::stopSession,
        onRefresh = viewModel::refreshHotspotAndNetwork,
        onViewActiveReport = { state.activeSession?.id?.let(onOpenActiveReport) },
      )
    }

    // Non-blocking Permission Rationale Card if needed (AC-02)
    if (missingPermissionsSummary != null) {
      item {
        PermissionPromptCard(
          missingSummary = missingPermissionsSummary,
          onRequestPermissions = onRequestPermissions,
        )
      }
    }

    // Live P1 Alerts Stack
    items(state.liveAlerts, key = { it.id }) { alert ->
      AnimatedVisibility(visible = true) {
        AlertBannerCard(
          alert = alert,
          onDismiss = { viewModel.dismissAlert(alert.id) },
        )
      }
    }

    // Signal Radar + Internet Path Split Card
    item {
      SignalAndInternetCard(state = state)
    }

    if (state.optimizationAdvice.isNotEmpty()) {
      item {
        OptimizationAdviceCard(
          advice = state.optimizationAdvice,
          onOpenMobileNetworkSettings = {
            runCatching { context.startActivity(viewModel.createMobileNetworkSettingsIntent()) }
          },
        )
      }
    }

    // Hotspot Monitor Card (CG-05 Honest Rootless Reporting)
    item {
      HotspotStatusCard(
        state = state,
        onOpenHotspotSettings = { launchHotspotSettings(context, viewModel) },
      )
    }

    // Quick Stability Probe + Live Latency Sparkline
    item {
      QuickStabilityCard(
        state = state,
        onRunQuickProbe = viewModel::runQuickProbe,
        onOpenDiagnostics = onOpenDiagnostics,
      )
    }
  }
}

@Composable
private fun SessionControlHeroCard(
  state: DashboardUiState,
  onSelectProfile: (MonitoringProfile) -> Unit,
  onStart: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onStop: () -> Unit,
  onRefresh: () -> Unit,
  onViewActiveReport: () -> Unit,
) {
  val isRunning = state.activeSession?.status == SessionStatus.ACTIVE.name
  val isPaused = state.activeSession?.status == SessionStatus.PAUSED.name
  val pulseTransition = rememberInfiniteTransition(label = "radar_pulse")
  val pulseAlpha by pulseTransition.animateFloat(
    initialValue = 0.35f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
    label = "pulse_alpha",
  )

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = RadarSurface,
    border = BorderStroke(
      width = 1.dp,
      color = when {
        isRunning -> TacticalAmber.copy(alpha = 0.7f)
        isPaused -> TextMuted
        else -> RadarOutline
      },
    ),
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      Image(
        painter = painterResource(id = R.drawable.img_radar_banner_1797255632319),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize().alpha(0.32f),
      )
      Box(
        modifier = Modifier
          .matchParentSize()
          .background(
            Brush.horizontalGradient(
              colors = listOf(
                RadarBackground.copy(alpha = 0.92f),
                RadarBackground.copy(alpha = 0.65f),
              ),
            )
          ),
      )

      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(
                  when {
                    isRunning -> TacticalAmber.copy(alpha = pulseAlpha)
                    isPaused -> TextSecondary
                    else -> SignalEmerald
                  }
                ),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text(
                text = "CELLGUARD RADAR",
                style = MaterialTheme.typography.labelMedium,
                color = TacticalAmber,
              )
              Text(
                text = when {
                  isRunning -> "Session Recording Active"
                  isPaused -> "Session Paused"
                  else -> "Standby • Passive Telemetry"
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }

          IconButton(
            onClick = onRefresh,
            modifier = Modifier.testTag("refresh_telemetry_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Refresh,
              contentDescription = "Refresh telemetry",
              tint = TextSecondary,
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isRunning || isPaused) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
          ) {
            Column {
              Text(
                text = "ACTIVE MONITORING TIME",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
              )
              Text(
                text = formatDurationSeconds(state.elapsedSeconds),
                style = TelemetryMetricLarge,
                color = TacticalAmber,
              )
            }
            OutlinedButton(
              onClick = onViewActiveReport,
              border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.5f)),
              modifier = Modifier.testTag("live_report_button"),
            ) {
              Text("Live Report", color = TacticalAmber)
            }
          }
          Spacer(modifier = Modifier.height(12.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (isRunning) {
              OutlinedButton(
                onClick = onPause,
                modifier = Modifier.weight(1f).testTag("pause_session_button"),
                border = BorderStroke(1.dp, RadarOutline),
              ) {
                Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pause")
              }
            } else {
              Button(
                onClick = onResume,
                modifier = Modifier.weight(1f).testTag("resume_session_button"),
                colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald),
              ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Resume")
              }
            }
            Button(
              onClick = onStop,
              modifier = Modifier.weight(1f).testTag("stop_session_button"),
              colors = ButtonDefaults.buttonColors(
                containerColor = FaultCrimson,
                contentColor = Color.White,
              ),
            ) {
              Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Stop & Save")
            }
          }
        } else {
          Text(
            text = "MONITORING PROFILE",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            MonitoringProfile.entries.forEach { profile ->
              val selected = state.selectedProfile == profile
              FilterChip(
                selected = selected,
                onClick = { onSelectProfile(profile) },
                label = { Text(profile.title, maxLines = 1) },
                modifier = Modifier.weight(1f).testTag("profile_chip_${profile.name.lowercase()}"),
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = TacticalAmberContainer,
                  selectedLabelColor = TacticalAmber,
                ),
              )
            }
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = state.selectedProfile.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Button(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_session_button"),
            colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber),
          ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Start ${state.selectedProfile.title} Session")
          }
        }
      }
    }
  }
}

@Composable
private fun SignalAndInternetCard(state: DashboardUiState) {
  TelemetryCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text(
          text = state.cellular.operatorName ?: "Cellular Modem",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = state.cellular.detailNote,
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }
      FreshnessChip(freshness = state.cellular.freshness)
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      RadarSignalGauge(
        rsrpDbm = state.cellular.rsrp,
        qualityLabel = state.cellular.qualityLabel,
        networkType = state.cellular.networkType,
      )

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val internetColor = when {
          !state.network.isConnected -> FaultCrimson
          state.network.internetValidated -> SignalEmerald
          else -> TacticalAmber
        }
        val internetBg = when {
          !state.network.isConnected -> FaultCrimsonContainer
          state.network.internetValidated -> SignalEmeraldContainer
          else -> TacticalAmberContainer
        }

        StatusPill(
          text = state.network.statusLabel.uppercase(),
          accentColor = internetColor,
          containerColor = internetBg,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          MetricKeyValue(
            label = "Transport",
            value = state.network.transportType,
            modifier = Modifier.weight(1f),
          )
          MetricKeyValue(
            label = "Cell ID",
            value = state.cellular.cellId?.toString() ?: "--",
            modifier = Modifier.weight(1f),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          MetricKeyValue(
            label = "RSRQ / SINR",
            value = "${state.cellular.rsrq ?: "--"} / ${state.cellular.sinr?.toInt() ?: "--"} dB",
            modifier = Modifier.weight(1f),
          )
          val temp = state.network.batteryTempC
          val tempColor = when {
            temp == null -> TextSecondary
            temp >= 42.0 -> FaultCrimson
            temp >= 38.0 -> TacticalAmber
            else -> SignalEmerald
          }
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Outlined.DeviceThermostat,
              contentDescription = "Device temperature",
              tint = tempColor,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            MetricKeyValue(
              label = "Temp",
              value = temp?.let { "${"%.1f".format(it)}°C" } ?: "--",
              valueColor = tempColor,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OptimizationAdviceCard(
  advice: List<OptimizationAdvice>,
  onOpenMobileNetworkSettings: () -> Unit,
) {
  TelemetryCard {
    Text("CONNECTION ACTIONS", style = MaterialTheme.typography.labelMedium, color = TacticalAmber)
    Spacer(Modifier.height(6.dp))
    Text(
      "CellGuard cannot amplify RF power, select a tower, or bypass carrier tethering controls. These actions use measurements and Android controls available to a normal app.",
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
    )
    Spacer(Modifier.height(10.dp))
    advice.take(3).forEachIndexed { index, item ->
      if (index > 0) Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
      ) {
        StatusPill(
          text = when (item.priority) {
            AdvicePriority.URGENT -> "NOW"
            AdvicePriority.ACTION -> "TRY"
            AdvicePriority.GOOD -> "GOOD"
            AdvicePriority.LIMITATION -> "LIMIT"
          },
          accentColor = when (item.priority) {
            AdvicePriority.URGENT -> FaultCrimson
            AdvicePriority.ACTION -> TacticalAmber
            AdvicePriority.GOOD -> SignalEmerald
            AdvicePriority.LIMITATION -> TextMuted
          },
          containerColor = when (item.priority) {
            AdvicePriority.URGENT -> FaultCrimsonContainer
            AdvicePriority.ACTION -> TacticalAmberContainer
            AdvicePriority.GOOD -> SignalEmeraldContainer
            AdvicePriority.LIMITATION -> MaterialTheme.colorScheme.surfaceContainerHigh
          },
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(item.title, style = MaterialTheme.typography.titleSmall, color = Color.White)
          Text(item.action, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          Text(item.rationale, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
      }
    }
    if (advice.any { item ->
        (item.priority == AdvicePriority.URGENT || item.priority == AdvicePriority.ACTION) &&
          (item.action.contains("LTE", ignoreCase = true) ||
            item.action.contains("5G", ignoreCase = true) ||
            item.action.contains("network mode", ignoreCase = true))
      }
    ) {
      Spacer(Modifier.height(10.dp))
      OutlinedButton(
        onClick = onOpenMobileNetworkSettings,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Open mobile network settings")
      }
    }
  }
}

@Composable
private fun HotspotStatusCard(
  state: DashboardUiState,
  onOpenHotspotSettings: () -> Unit,
) {
  val hotspotColor = when (state.hotspot.state) {
    HotspotState.ACTIVE -> SignalEmerald
    HotspotState.INACTIVE -> TextSecondary
    HotspotState.OEM_RESTRICTED, HotspotState.UNAVAILABLE -> TacticalAmber
  }
  val hotspotBg = when (state.hotspot.state) {
    HotspotState.ACTIVE -> SignalEmeraldContainer
    HotspotState.INACTIVE -> MaterialTheme.colorScheme.surfaceContainerHigh
    HotspotState.OEM_RESTRICTED, HotspotState.UNAVAILABLE -> TacticalAmberContainer
  }

  TelemetryCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.WifiTethering,
          contentDescription = "Hotspot monitor",
          tint = hotspotColor,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Hotspot & Tethering Monitor",
          style = MaterialTheme.typography.titleMedium,
        )
      }
      StatusPill(
        text = state.hotspot.state.label.uppercase(),
        accentColor = hotspotColor,
        containerColor = hotspotBg,
      )
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      MetricKeyValue(
        label = "Phone Internet",
        value = if (state.network.internetValidated) "Validated" else "Unvalidated",
        valueColor = if (state.network.internetValidated) SignalEmerald else FaultCrimson,
        modifier = Modifier.weight(1f),
      )
      MetricKeyValue(
        label = "Tether Interface",
        value = state.hotspot.interfaceName ?: "None detected",
        modifier = Modifier.weight(1f),
      )
      MetricKeyValue(
        label = "Battery",
        value = state.network.batteryPercent?.let { "$it%" } ?: "--",
        modifier = Modifier.weight(0.7f),
      )
    }

    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = state.hotspot.clientVisibilityNote,
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
    )
    Spacer(modifier = Modifier.height(10.dp))
    OutlinedButton(
      onClick = onOpenHotspotSettings,
      border = BorderStroke(1.dp, RadarOutline),
      modifier = Modifier.testTag("open_hotspot_settings_button"),
    ) {
      Icon(Icons.Outlined.Router, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Android Hotspot Settings")
      Spacer(modifier = Modifier.width(6.dp))
      Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
    }
  }
}

@Composable
private fun QuickStabilityCard(
  state: DashboardUiState,
  onRunQuickProbe: () -> Unit,
  onOpenDiagnostics: () -> Unit,
) {
  TelemetryCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.Speed,
          contentDescription = "Network stability",
          tint = TacticalAmber,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Stability Snapshot",
          style = MaterialTheme.typography.titleMedium,
        )
      }
      OutlinedButton(
        onClick = onRunQuickProbe,
        enabled = !state.isQuickProbing,
        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.6f)),
        modifier = Modifier.testTag("quick_probe_button"),
      ) {
        if (state.isQuickProbing) {
          CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            strokeWidth = 2.dp,
            color = TacticalAmber,
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Probing…", color = TacticalAmber)
        } else {
          Text("Quick Probe", color = TacticalAmber)
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    val probe = state.lastProbe
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      MetricKeyValue(
        label = "HTTPS Median",
        value = probe?.medianLatencyMs?.let { "${it.toInt()} ms" } ?: "--",
        valueColor = when {
          probe?.medianLatencyMs == null -> TextMuted
          probe.medianLatencyMs < 100 -> SignalEmerald
          probe.medianLatencyMs < 180 -> TacticalAmber
          else -> FaultCrimson
        },
        modifier = Modifier.weight(1f),
      )
      MetricKeyValue(
        label = "Variation",
        value = probe?.jitterMs?.let { "${"%.1f".format(it)} ms" } ?: "--",
        modifier = Modifier.weight(1f),
      )
      MetricKeyValue(
        label = "Probe Failure",
        value = probe?.let { "${"%.0f".format(it.probeFailurePercent)}%" } ?: "--",
        valueColor = when {
          probe == null -> TextMuted
          probe.probeFailurePercent == 0.0 -> SignalEmerald
          probe.probeFailurePercent < 5.0 -> TacticalAmber
          else -> FaultCrimson
        },
        modifier = Modifier.weight(1f),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))
    TelemetryLineChart(
      values = state.liveLatencyHistory,
      lineColor = TacticalAmber,
      emptyLabel = "Run a Quick Probe or start a Session to chart HTTPS response time",
    )

    Spacer(modifier = Modifier.height(10.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = probe?.methodology ?: stringResource(R.string.disclaimer_hotspot_scope).take(60) + "…",
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        modifier = Modifier.weight(1f),
      )
      Spacer(modifier = Modifier.width(8.dp))
      OutlinedButton(
        onClick = onOpenDiagnostics,
        border = BorderStroke(1.dp, RadarOutline),
        modifier = Modifier.testTag("open_diagnostics_button"),
      ) {
        Text("Full Tests")
      }
    }
  }
}

private fun launchHotspotSettings(context: Context, viewModel: DashboardViewModel) {
  runCatching {
    context.startActivity(viewModel.createHotspotSettingsIntent())
  }
}

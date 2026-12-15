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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.github.thepoo7an.cellguard.domain.model.ModemModePhase
import io.github.thepoo7an.cellguard.domain.model.ModemReadinessLevel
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
  var showAdvanced by rememberSaveable { mutableStateOf(false) }
  var showAccessibilityDisclosure by rememberSaveable { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("dashboard_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      ModemModeHeroCard(
        state = state,
        onPrepare = {
          runCatching { context.startActivity(viewModel.prepareModemMode()) }
        },
        onStop = {
          runCatching { context.startActivity(viewModel.stopModemMode()) }
        },
        onEnableOneTap = { showAccessibilityDisclosure = true },
        onRefresh = viewModel::refreshHotspotAndNetwork,
      )
    }

    if (missingPermissionsSummary != null) {
      item {
        PermissionPromptCard(
          missingSummary = missingPermissionsSummary,
          onRequestPermissions = onRequestPermissions,
        )
      }
    }

    items(state.liveAlerts, key = { it.id }) { alert ->
      AnimatedVisibility(visible = true) {
        AlertBannerCard(
          alert = alert,
          onDismiss = { viewModel.dismissAlert(alert.id) },
        )
      }
    }

    item {
      OutlinedButton(
        onClick = { showAdvanced = !showAdvanced },
        modifier = Modifier.fillMaxWidth().testTag("toggle_advanced_dashboard"),
        border = BorderStroke(1.dp, RadarOutline),
      ) {
        Icon(
          imageVector = if (showAdvanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (showAdvanced) "Hide advanced monitoring" else "Advanced monitoring & diagnostics")
      }
    }

    if (showAdvanced) {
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

      item {
        HotspotStatusCard(
          state = state,
          onOpenHotspotSettings = { launchHotspotSettings(context, viewModel) },
        )
      }

      item {
        QuickStabilityCard(
          state = state,
          onRunQuickProbe = viewModel::runQuickProbe,
          onOpenDiagnostics = onOpenDiagnostics,
        )
      }
    }
  }

  if (showAccessibilityDisclosure) {
    AlertDialog(
      onDismissRequest = { showAccessibilityDisclosure = false },
      title = { Text("Enable one-tap Hotspot control?") },
      text = {
        Text(
          "This optional Accessibility service acts only after you press CellGuard's Modem Mode button, only inside English Android Settings, and only for 20 seconds. It searches for the Hotspot row or switch and clicks it. CellGuard does not collect or store screen content. You can disable the service at any time."
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showAccessibilityDisclosure = false
            runCatching { context.startActivity(viewModel.createAccessibilitySettingsIntent()) }
          },
        ) {
          Text("Open Accessibility settings")
        }
      },
      dismissButton = {
        TextButton(onClick = { showAccessibilityDisclosure = false }) {
          Text("Use standard mode")
        }
      },
    )
  }
}

@Composable
private fun ModemModeHeroCard(
  state: DashboardUiState,
  onPrepare: () -> Unit,
  onStop: () -> Unit,
  onEnableOneTap: () -> Unit,
  onRefresh: () -> Unit,
) {
  val modem = state.modemMode
  val accent = when (modem.phase) {
    ModemModePhase.ACTIVE -> SignalEmerald
    ModemModePhase.ATTENTION_REQUIRED -> FaultCrimson
    ModemModePhase.PREPARING, ModemModePhase.WAITING_FOR_SYSTEM -> TacticalAmber
    ModemModePhase.READY -> TacticalAmber
  }
  val statusBackground = when (modem.phase) {
    ModemModePhase.ACTIVE -> SignalEmeraldContainer
    ModemModePhase.ATTENTION_REQUIRED -> FaultCrimsonContainer
    else -> TacticalAmberContainer
  }

  Surface(
    modifier = Modifier.fillMaxWidth().testTag("modem_mode_card"),
    shape = MaterialTheme.shapes.large,
    color = RadarSurface,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.75f)),
  ) {
    Column(modifier = Modifier.padding(18.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.WifiTethering,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(28.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = "MODEM MODE",
              style = MaterialTheme.typography.labelMedium,
              color = TacticalAmber,
            )
            Text(
              text = modem.title,
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
        IconButton(onClick = onRefresh) {
          Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = "Refresh modem readiness",
            tint = TextSecondary,
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      Text(modem.deviceLabel, style = MaterialTheme.typography.labelSmall, color = TextMuted)
      Spacer(modifier = Modifier.height(4.dp))
      Text(modem.detail, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
      Spacer(modifier = Modifier.height(12.dp))

      StatusPill(
        text = when {
          modem.hotspotActive -> "HOTSPOT ACTIVE"
          modem.accessibilityEnabled -> "ONE-TAP READY"
          else -> "MANUAL FALLBACK"
        },
        accentColor = accent,
        containerColor = statusBackground,
      )

      Spacer(modifier = Modifier.height(14.dp))
      Button(
        onClick = if (modem.hotspotActive) onStop else onPrepare,
        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("modem_mode_primary_button"),
        colors = ButtonDefaults.buttonColors(
          containerColor = if (modem.hotspotActive) FaultCrimson else TacticalAmber,
          contentColor = Color.White,
        ),
      ) {
        Icon(
          imageVector = if (modem.hotspotActive) Icons.Filled.PowerSettingsNew else Icons.Filled.WifiTethering,
          contentDescription = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          if (modem.hotspotActive) {
            "Stop Hotspot"
          } else if (modem.accessibilityEnabled) {
            "Prepare & Start Hotspot"
          } else {
            "Prepare & Open Hotspot"
          }
        )
      }

      if (!modem.accessibilityEnabled) {
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
          onClick = onEnableOneTap,
          modifier = Modifier.fillMaxWidth().testTag("enable_one_tap_hotspot"),
          border = BorderStroke(1.dp, RadarOutline),
        ) {
          Icon(
            imageVector = Icons.Outlined.AccessibilityNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(7.dp))
          Text("Enable optional one-tap control")
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
      Text("READINESS", style = MaterialTheme.typography.labelMedium, color = TacticalAmber)
      Spacer(modifier = Modifier.height(8.dp))
      modem.checks.forEachIndexed { index, check ->
        if (index > 0) Spacer(modifier = Modifier.height(9.dp))
        val checkColor = when (check.level) {
          ModemReadinessLevel.READY -> SignalEmerald
          ModemReadinessLevel.WARNING -> TacticalAmber
          ModemReadinessLevel.ACTION_REQUIRED -> FaultCrimson
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = if (check.level == ModemReadinessLevel.READY) {
              Icons.Filled.CheckCircle
            } else {
              Icons.Filled.Warning
            },
            contentDescription = null,
            tint = checkColor,
            modifier = Modifier.size(18.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(check.label, style = MaterialTheme.typography.labelLarge, color = Color.White)
            Text(check.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = "CellGuard can prepare and monitor the path, but it cannot increase modem RF power, bypass carrier limits, or disable thermal protection.",
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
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

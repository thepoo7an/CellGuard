package io.github.thepoo7an.cellguard.feature.sessions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.domain.model.SessionStatus
import io.github.thepoo7an.cellguard.ui.components.MetricKeyValue
import io.github.thepoo7an.cellguard.ui.components.StatusPill
import io.github.thepoo7an.cellguard.ui.components.TelemetryCard
import io.github.thepoo7an.cellguard.ui.components.formatDurationSeconds
import io.github.thepoo7an.cellguard.ui.components.formatTimestamp
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.RadarSurface
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TextMuted
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary

@Composable
fun SessionsScreen(
  viewModel: SessionsViewModel,
  onSelectSession: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val sessions by viewModel.sessions.collectAsStateWithLifecycle()

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("sessions_screen"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Column {
        Text(
          text = "LOCAL SESSION ARCHIVE",
          style = MaterialTheme.typography.labelMedium,
          color = TacticalAmber,
        )
        Text(
          text = "Recorded Monitoring Sessions",
          style = MaterialTheme.typography.headlineSmall,
        )
      }
    }

    if (sessions.isEmpty()) {
      item {
        TelemetryCard {
          Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = "No recorded sessions",
              tint = TacticalAmber.copy(alpha = 0.7f),
              modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "No Sessions Recorded Yet",
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Start a Download or Diagnostic session on the Dashboard. All telemetry and reports are stored offline in your device's Room database.",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }
      }
    } else {
      items(sessions, key = { it.id }) { session ->
        SessionRowCard(
          session = session,
          onClick = { onSelectSession(session.id) },
          onDelete = { viewModel.deleteSession(session.id) },
        )
      }
    }
  }
}

@Composable
private fun SessionRowCard(
  session: SessionEntity,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  val isActive = session.status == SessionStatus.ACTIVE.name
  val durationSec = ((session.endedAt ?: System.currentTimeMillis()) - session.startedAt) / 1000L

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("session_card_${session.id}"),
    shape = MaterialTheme.shapes.medium,
    color = RadarSurface,
    border = BorderStroke(1.dp, if (isActive) TacticalAmber.copy(alpha = 0.65f) else RadarOutline),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          StatusPill(
            text = session.profile,
            accentColor = TacticalAmber,
            containerColor = TacticalAmberContainer,
          )
          StatusPill(
            text = session.status,
            accentColor = if (isActive) SignalEmerald else TextSecondary,
            containerColor = if (isActive) SignalEmeraldContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (!isActive) {
            IconButton(
              onClick = onDelete,
              modifier = Modifier.testTag("delete_session_${session.id}"),
            ) {
              Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = "Delete session",
                tint = TextMuted,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open session report",
            tint = TextSecondary,
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "${session.operatorName ?: "Cellular"} • ${session.networkType}",
        style = MaterialTheme.typography.titleMedium,
      )
      Text(
        text = formatTimestamp(session.startedAt),
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
      )

      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        MetricKeyValue(
          label = "Wall Span",
          value = formatDurationSeconds(durationSec),
          modifier = Modifier.weight(1f),
        )
        MetricKeyValue(
          label = "Hotspot",
          value = session.hotspotMode,
          modifier = Modifier.weight(1f),
        )
        MetricKeyValue(
          label = "Est. Test Data",
          value = "${"%.1f".format(session.monitoringDataBytes / 1024.0)} KB",
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

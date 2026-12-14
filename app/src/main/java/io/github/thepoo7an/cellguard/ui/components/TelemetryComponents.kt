package io.github.thepoo7an.cellguard.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.thepoo7an.cellguard.domain.model.AlertSeverity
import io.github.thepoo7an.cellguard.domain.model.DataFreshness
import io.github.thepoo7an.cellguard.domain.model.LiveAlertBanner
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimson
import io.github.thepoo7an.cellguard.ui.theme.FaultCrimsonContainer
import io.github.thepoo7an.cellguard.ui.theme.InfoSky
import io.github.thepoo7an.cellguard.ui.theme.RadarOutline
import io.github.thepoo7an.cellguard.ui.theme.RadarSurface
import io.github.thepoo7an.cellguard.ui.theme.SignalEmerald
import io.github.thepoo7an.cellguard.ui.theme.SignalEmeraldContainer
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmber
import io.github.thepoo7an.cellguard.ui.theme.TacticalAmberContainer
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricLarge
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricMedium
import io.github.thepoo7an.cellguard.ui.theme.TelemetryMetricSmall
import io.github.thepoo7an.cellguard.ui.theme.TextMuted
import io.github.thepoo7an.cellguard.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelemetryCard(
  modifier: Modifier = Modifier,
  borderColor: Color = RadarOutline,
  containerColor: Color = RadarSurface,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = 1.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      content = content,
    )
  }
}

@Composable
fun FreshnessChip(
  freshness: DataFreshness,
  modifier: Modifier = Modifier,
) {
  val (bg, fg, dot) = when (freshness) {
    DataFreshness.LIVE -> Triple(SignalEmeraldContainer, SignalEmerald, SignalEmerald)
    DataFreshness.CACHED -> Triple(TacticalAmberContainer, TacticalAmber, TacticalAmber)
    DataFreshness.PERMISSION_REQUIRED -> Triple(FaultCrimsonContainer, FaultCrimson, FaultCrimson)
    DataFreshness.UNAVAILABLE, DataFreshness.UNSUPPORTED -> Triple(
      MaterialTheme.colorScheme.surfaceContainerHigh,
      TextSecondary,
      TextMuted,
    )
  }
  Row(
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .background(bg)
      .padding(horizontal = 8.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(dot),
    )
    Text(
      text = freshness.label,
      style = MaterialTheme.typography.labelSmall,
      color = fg,
      maxLines = 1,
    )
  }
}

@Composable
fun StatusPill(
  text: String,
  accentColor: Color,
  containerColor: Color,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .background(containerColor)
      .padding(horizontal = 8.dp, vertical = 4.dp),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = accentColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun RadarSignalGauge(
  rsrpDbm: Int?,
  qualityLabel: String,
  networkType: String,
  modifier: Modifier = Modifier,
  size: Dp = 132.dp,
) {
  val normalized = if (rsrpDbm != null) {
    ((rsrpDbm.coerceIn(-130, -60) + 130) / 70f).coerceIn(0f, 1f)
  } else {
    0f
  }
  val animatedSweep by animateFloatAsState(
    targetValue = normalized * 240f,
    animationSpec = spring(stiffness = Spring.StiffnessLow),
    label = "rsrp_sweep",
  )

  val arcColor = when {
    rsrpDbm == null -> TextMuted
    rsrpDbm >= -95 -> SignalEmerald
    rsrpDbm >= -108 -> TacticalAmber
    else -> FaultCrimson
  }

  Box(
    modifier = modifier.size(size),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
      val strokeWidth = 10.dp.toPx()
      val arcSize = Size(this.size.width, this.size.height)

      // Subtle concentric radar grid rings
      drawCircle(
        color = RadarOutline.copy(alpha = 0.45f),
        radius = this.size.minDimension * 0.34f,
        style = Stroke(width = 1.dp.toPx()),
      )
      drawCircle(
        color = RadarOutline.copy(alpha = 0.25f),
        radius = this.size.minDimension * 0.22f,
        style = Stroke(width = 1.dp.toPx()),
      )

      // Background track arc
      drawArc(
        color = RadarOutline,
        startAngle = 150f,
        sweepAngle = 240f,
        useCenter = false,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )

      // Active signal arc
      if (animatedSweep > 1f) {
        drawArc(
          color = arcColor,
          startAngle = 150f,
          sweepAngle = animatedSweep,
          useCenter = false,
          size = arcSize,
          style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
      }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = rsrpDbm?.toString() ?: "--",
        style = TelemetryMetricLarge,
        color = if (rsrpDbm != null) MaterialTheme.colorScheme.onSurface else TextMuted,
      )
      Text(
        text = "dBm",
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = "$networkType • $qualityLabel",
        style = MaterialTheme.typography.labelSmall,
        color = arcColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun RatioArcGauge(
  ratioPct: Double?,
  label: String,
  modifier: Modifier = Modifier,
  size: Dp = 112.dp,
) {
  val clamped = ((ratioPct ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
  val animatedSweep by animateFloatAsState(
    targetValue = clamped * 270f,
    animationSpec = spring(stiffness = Spring.StiffnessLow),
    label = "ratio_sweep",
  )
  val color = when {
    ratioPct == null -> TextMuted
    ratioPct >= 90.0 -> SignalEmerald
    ratioPct >= 75.0 -> TacticalAmber
    else -> FaultCrimson
  }

  Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
    Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
      val stroke = 9.dp.toPx()
      drawArc(
        color = RadarOutline,
        startAngle = 135f,
        sweepAngle = 270f,
        useCenter = false,
        style = Stroke(width = stroke, cap = StrokeCap.Round),
      )
      drawArc(
        color = color,
        startAngle = 135f,
        sweepAngle = animatedSweep,
        useCenter = false,
        style = Stroke(width = stroke, cap = StrokeCap.Round),
      )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = ratioPct?.let { "${"%.0f".format(it)}%" } ?: "--",
        style = TelemetryMetricMedium,
        color = color,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
      )
    }
  }
}

@Composable
fun TelemetryLineChart(
  values: List<Double>,
  lineColor: Color,
  modifier: Modifier = Modifier,
  markerFractions: List<Float> = emptyList(),
  markerColor: Color = TacticalAmber,
  emptyLabel: String = "Awaiting telemetry samples",
) {
  if (values.size < 2) {
    Box(
      modifier = modifier
        .fillMaxWidth()
        .height(96.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = emptyLabel,
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
      )
    }
    return
  }

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(104.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(MaterialTheme.colorScheme.surfaceContainer)
      .padding(horizontal = 8.dp, vertical = 10.dp),
  ) {
    val minVal = values.minOrNull() ?: 0.0
    val maxVal = values.maxOrNull() ?: 1.0
    val range = (maxVal - minVal).coerceAtLeast(1.0)
    val stepX = size.width / (values.size - 1).coerceAtLeast(1)

    // Subtle horizontal grid lines
    for (i in 0..2) {
      val y = size.height * (i / 2f)
      drawLine(
        color = RadarOutline.copy(alpha = 0.45f),
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1.dp.toPx(),
      )
    }

    // Event marker vertical lines (e.g., Cell Handover)
    markerFractions.forEach { frac ->
      val x = size.width * frac.coerceIn(0f, 1f)
      drawLine(
        color = markerColor.copy(alpha = 0.7f),
        start = Offset(x, 0f),
        end = Offset(x, size.height),
        strokeWidth = 1.5.dp.toPx(),
      )
    }

    val linePath = Path()
    val fillPath = Path()

    values.forEachIndexed { idx, value ->
      val x = idx * stepX
      val yNorm = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
      val y = size.height - (yNorm * size.height)
      if (idx == 0) {
        linePath.moveTo(x, y)
        fillPath.moveTo(x, size.height)
        fillPath.lineTo(x, y)
      } else {
        linePath.lineTo(x, y)
        fillPath.lineTo(x, y)
      }
    }
    fillPath.lineTo(size.width, size.height)
    fillPath.close()

    drawPath(
      path = fillPath,
      brush = Brush.verticalGradient(
        colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
      ),
    )
    drawPath(
      path = linePath,
      color = lineColor,
      style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
    )

    // Latest point indicator dot
    val lastYNorm = ((values.last() - minVal) / range).toFloat().coerceIn(0f, 1f)
    val lastPoint = Offset(size.width, size.height - (lastYNorm * size.height))
    drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = lastPoint)
  }
}

@Composable
fun AlertBannerCard(
  alert: LiveAlertBanner,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val (bg, accent) = when (alert.severity) {
    AlertSeverity.CRITICAL -> FaultCrimsonContainer to FaultCrimson
    AlertSeverity.WARNING -> TacticalAmberContainer to TacticalAmber
    AlertSeverity.INFO -> MaterialTheme.colorScheme.tertiaryContainer to InfoSky
  }
  Surface(
    modifier = modifier.fillMaxWidth().testTag("alert_banner_${alert.id}"),
    shape = MaterialTheme.shapes.small,
    color = bg,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Filled.Warning,
        contentDescription = "Alert icon",
        tint = accent,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = alert.title,
          style = MaterialTheme.typography.titleSmall,
          color = accent,
        )
        Text(
          text = alert.message,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      IconButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("dismiss_alert_button"),
      ) {
        Icon(
          imageVector = Icons.Filled.Close,
          contentDescription = "Dismiss alert",
          tint = TextSecondary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
fun PermissionPromptCard(
  missingSummary: String,
  onRequestPermissions: () -> Unit,
  modifier: Modifier = Modifier,
) {
  TelemetryCard(
    modifier = modifier,
    borderColor = TacticalAmber.copy(alpha = 0.55f),
    containerColor = TacticalAmberContainer.copy(alpha = 0.45f),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Outlined.LockOpen,
        contentDescription = "Permissions required",
        tint = TacticalAmber,
        modifier = Modifier.size(22.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = "Unlock Full Radio Telemetry",
        style = MaterialTheme.typography.titleMedium,
        color = TacticalAmber,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = missingSummary,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Button(
      onClick = onRequestPermissions,
      colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber),
      modifier = Modifier.testTag("grant_permissions_button"),
    ) {
      Text("Grant Permissions")
    }
  }
}

@Composable
fun MetricKeyValue(
  label: String,
  value: String,
  valueColor: Color = MaterialTheme.colorScheme.onSurface,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    Text(
      text = label.uppercase(Locale.US),
      style = MaterialTheme.typography.labelSmall,
      color = TextSecondary,
      maxLines = 1,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = value,
      style = TelemetryMetricSmall,
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

fun formatDurationSeconds(seconds: Long): String {
  val safe = seconds.coerceAtLeast(0L)
  val h = safe / 3600
  val m = (safe % 3600) / 60
  val s = safe % 60
  return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

fun formatTimestamp(epochMs: Long): String {
  val fmt = SimpleDateFormat("MMM dd • HH:mm:ss", Locale.US)
  return fmt.format(Date(epochMs))
}

fun formatShortTime(epochMs: Long): String {
  val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
  return fmt.format(Date(epochMs))
}

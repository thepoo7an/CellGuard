package io.github.thepoo7an.cellguard.domain.analyzer

import io.github.thepoo7an.cellguard.data.local.NetworkSampleEntity
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.data.local.SignalSampleEntity
import io.github.thepoo7an.cellguard.domain.model.AlertSeverity
import io.github.thepoo7an.cellguard.domain.model.DiagnosisCategory
import io.github.thepoo7an.cellguard.domain.model.DiagnosisFinding
import io.github.thepoo7an.cellguard.domain.model.EventType
import io.github.thepoo7an.cellguard.domain.model.SessionReportSummary
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

class NetworkDiagnosisEngine {

  fun buildSessionReport(
    session: SessionEntity,
    signalSamples: List<SignalSampleEntity>,
    networkSamples: List<NetworkSampleEntity>,
    events: List<SessionEventEntity>,
    nowMs: Long = System.currentTimeMillis(),
  ): SessionReportSummary {
    val endTime = session.endedAt ?: nowMs
    val durationMs = (endTime - session.startedAt).coerceAtLeast(1000L)
    val durationHours = durationMs / 3_600_000.0

    val totalNet = networkSamples.size
    val validatedCount = networkSamples.count { it.internetValidated }
    val availabilityPct = if (totalNet > 0) (validatedCount * 100.0) / totalNet else 100.0

    val usableSamples = networkSamples.count { sample ->
      sample.internetValidated &&
        (sample.packetLossPercent == null || sample.packetLossPercent < 10.0) &&
        (sample.latencyMs == null || sample.latencyMs < 350.0)
    }
    val successfulDownloadRatio = if (totalNet > 0) {
      (usableSamples * 100.0) / totalNet
    } else {
      availabilityPct
    }

    val latencies = networkSamples.mapNotNull { it.latencyMs }.sorted()
    val medianLatency = percentile(latencies, 0.50)
    val p95Latency = percentile(latencies, 0.95)

    val jitters = networkSamples.mapNotNull { it.jitterMs }
    val avgJitter = if (jitters.isNotEmpty()) jitters.average() else null

    val losses = networkSamples.mapNotNull { it.packetLossPercent }
    val avgLoss = if (losses.isNotEmpty()) losses.average() else null

    val rsrps = signalSamples.mapNotNull { it.rsrp }
    val avgRsrp = if (rsrps.isNotEmpty()) rsrps.average().toInt() else null
    val minRsrp = rsrps.minOrNull()
    val rsrpStdDev = stdDev(rsrps.map { it.toDouble() })

    val maxTemp = networkSamples.mapNotNull { it.deviceTempC }.maxOrNull()

    val outageEvents = events.count {
      it.eventType == EventType.NETWORK_LOST.name ||
        it.eventType == EventType.INTERNET_UNVALIDATED.name
    }
    val unvalidatedSamples = networkSamples.count { !it.internetValidated }
    val effectiveOutages = max(outageEvents, if (unvalidatedSamples > 0 && outageEvents == 0) 1 else 0)
    val outagesPerHour = if (durationHours > 0.01) effectiveOutages / durationHours else effectiveOutages.toDouble()

    val cellChanges = events.filter { it.eventType == EventType.CELL_CHANGED.name }
    val correlatedHandoverDrops = countCorrelatedHandoverDrops(cellChanges, networkSamples)

    val batteryDrain = if (session.startBatteryPercent != null && session.endBatteryPercent != null) {
      (session.startBatteryPercent - session.endBatteryPercent).coerceAtLeast(0)
    } else null
    val batteryPerHour = if (batteryDrain != null && durationHours > 0.05) {
      batteryDrain / durationHours
    } else null

    val findings = evaluateDiagnosticMatrix(
      avgRsrp = avgRsrp,
      minRsrp = minRsrp,
      rsrpStdDev = rsrpStdDev,
      medianLatency = medianLatency,
      p95Latency = p95Latency,
      avgJitter = avgJitter,
      avgLoss = avgLoss,
      availabilityPct = availabilityPct,
      maxTemp = maxTemp,
      cellChangeCount = cellChanges.size,
      correlatedHandoverDrops = correlatedHandoverDrops,
      unvalidatedSamples = unvalidatedSamples,
      networkSamples = networkSamples,
    )

    return SessionReportSummary(
      sessionId = session.id,
      durationMs = durationMs,
      successfulDownloadTimeRatioPct = successfulDownloadRatio,
      availabilityPct = availabilityPct,
      medianLatencyMs = medianLatency,
      p95LatencyMs = p95Latency,
      avgJitterMs = avgJitter,
      avgPacketLossPct = avgLoss,
      avgRsrpDbm = avgRsrp,
      minRsrpDbm = minRsrp,
      maxTempC = maxTemp,
      outagesPerHour = outagesPerHour,
      outageCount = effectiveOutages,
      cellChangeCount = cellChanges.size,
      correlatedHandoverDrops = correlatedHandoverDrops,
      monitoringDataKb = session.monitoringDataBytes / 1024.0,
      batteryDrainPct = batteryDrain,
      batteryDrainPerHour = batteryPerHour,
      findings = findings,
    )
  }

  private fun evaluateDiagnosticMatrix(
    avgRsrp: Int?,
    minRsrp: Int?,
    rsrpStdDev: Double?,
    medianLatency: Double?,
    p95Latency: Double?,
    avgJitter: Double?,
    avgLoss: Double?,
    availabilityPct: Double,
    maxTemp: Double?,
    cellChangeCount: Int,
    correlatedHandoverDrops: Int,
    unvalidatedSamples: Int,
    networkSamples: List<NetworkSampleEntity>,
  ): List<DiagnosisFinding> {
    val findings = mutableListOf<DiagnosisFinding>()

    // Rule 1: Weak RSRP + degraded performance -> Weak Radio Coverage
    val hasWeakSignal = (avgRsrp != null && avgRsrp <= -108) || (minRsrp != null && minRsrp <= -114)
    val hasPerfIssue = (medianLatency != null && medianLatency >= 140.0) ||
      (avgLoss != null && avgLoss >= 3.0) ||
      networkSamples.any { it.downloadMbps != null && it.downloadMbps < 5.0 }
    if (hasWeakSignal && (hasPerfIssue || networkSamples.isEmpty())) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.RADIO_COVERAGE_WEAK,
          severity = if ((avgRsrp ?: -100) <= -114) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "Weak Radio Coverage Detected",
          evidence = "Avg RSRP ${avgRsrp ?: "N/A"} dBm (Min ${minRsrp ?: "N/A"} dBm) alongside elevated latency or reduced throughput.",
          recommendation = "Reposition the phone closer to an exterior window or higher shelf away from concrete walls before starting large console/PC downloads.",
        )
      )
    }

    // Rule 2: Stable/Healthy RSRP + High Latency / Packet Loss -> Network Congestion or Routing
    val stableStrongSignal = avgRsrp != null && avgRsrp >= -100 && (rsrpStdDev == null || rsrpStdDev < 6.0)
    val elevatedLatencyOrLoss = (medianLatency != null && medianLatency >= 150.0) ||
      (p95Latency != null && p95Latency >= 280.0) ||
      (avgLoss != null && avgLoss >= 4.0)
    if (stableStrongSignal && elevatedLatencyOrLoss) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.CONGESTION_OR_ROUTING,
          severity = AlertSeverity.WARNING,
          headline = "Likely Tower Congestion or Upstream Routing Delay",
          evidence = "Radio signal remained steady (${avgRsrp} dBm), yet Median/P95 latency reached ${medianLatency?.toInt() ?: "--"}/${p95Latency?.toInt() ?: "--"} ms.",
          recommendation = "Signal strength is not the primary bottleneck. Schedule heavy downloads during off-peak hours or compare an alternate carrier SIM.",
        )
      )
    }

    // Rule 3: Cell ID Handover coinciding with degradation
    if (correlatedHandoverDrops > 0) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.CELL_HANDOVER_DROP,
          severity = AlertSeverity.WARNING,
          headline = "Cell Handover Correlated with Degradation",
          evidence = "$correlatedHandoverDrops of $cellChangeCount Cell ID transitions coincided with latency spikes, packet loss, or speed drops.",
          recommendation = "The phone is ping-ponging between towers. Place the device in a fixed spot with a dominant line-of-sight sector.",
        )
      )
    }

    // Rule 4: Connected transport + Internet Unvalidated -> Phone Internet Path Disruption
    if (unvalidatedSamples > 0 || availabilityPct < 98.0) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.PHONE_INTERNET_LOSS,
          severity = if (availabilityPct < 90.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "Phone Internet Path Lost While Transport Stayed Up",
          evidence = "Internet validation was active for ${"%.1f".format(availabilityPct)}% of checks ($unvalidatedSamples unvalidated intervals).",
          recommendation = "Connected Hotspot clients may remain on Wi-Fi without data flow. Check carrier APN stability and toggle Airplane Mode briefly if stalled.",
        )
      )
    }

    // Rule 5: High Packet Loss + High Jitter -> Path Instability
    if ((avgLoss != null && avgLoss >= 5.0) || (avgJitter != null && avgJitter >= 35.0)) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.PATH_INSTABILITY,
          severity = if ((avgLoss ?: 0.0) >= 10.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "High Packet Loss & Jitter Instability",
          evidence = "Average Packet Loss ${"%.1f".format(avgLoss ?: 0.0)}% with ${"%.1f".format(avgJitter ?: 0.0)} ms jitter.",
          recommendation = "TCP download streams will repeatedly back off. Pause concurrent uploads or test LTE-only vs 5G in Android Network Settings.",
        )
      )
    }

    // Rule 6: High Temperature + performance drop -> Thermal Throttling
    if (maxTemp != null && maxTemp >= 42.0) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.THERMAL_THROTTLING,
          severity = if (maxTemp >= 45.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "Thermal Throttling Risk During Hotspot Load",
          evidence = "Battery temperature peaked at ${"%.1f".format(maxTemp)}°C while monitoring.",
          recommendation = "Remove thick phone cases, avoid charging at full fast-charge wattage during multi-hour hotspot downloads, and ensure airflow.",
        )
      )
    }

    if (findings.isEmpty()) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.STABLE_LINK,
          severity = AlertSeverity.INFO,
          headline = "Cellular Path Operated Within Stable Bounds",
          evidence = "Availability ${"%.1f".format(availabilityPct)}%, Median latency ${medianLatency?.toInt() ?: "--"} ms, Packet loss ${"%.1f".format(avgLoss ?: 0.0)}%.",
          recommendation = "Conditions are well suited for long console or PC downloads over Hotspot.",
        )
      )
    }

    return findings
  }

  private fun countCorrelatedHandoverDrops(
    cellChanges: List<SessionEventEntity>,
    networkSamples: List<NetworkSampleEntity>,
  ): Int {
    if (cellChanges.isEmpty() || networkSamples.isEmpty()) return 0
    val baselineLatency = networkSamples.mapNotNull { it.latencyMs }.sorted().let {
      percentile(it, 0.50) ?: 100.0
    }
    var correlated = 0
    for (event in cellChanges) {
      val windowStart = event.timestamp - 20_000L
      val windowEnd = event.timestamp + 45_000L
      val nearby = networkSamples.filter { it.timestamp in windowStart..windowEnd }
      val degraded = nearby.any { sample ->
        !sample.internetValidated ||
          (sample.packetLossPercent != null && sample.packetLossPercent >= 5.0) ||
          (sample.latencyMs != null && sample.latencyMs >= max(160.0, baselineLatency * 1.6))
      }
      if (degraded) correlated++
    }
    return correlated
  }

  private fun percentile(sorted: List<Double>, p: Double): Double? {
    if (sorted.isEmpty()) return null
    val index = (ceil(sorted.size * p).toInt() - 1).coerceIn(0, sorted.lastIndex)
    return sorted[index]
  }

  private fun stdDev(values: List<Double>): Double? {
    if (values.size < 2) return null
    val mean = values.average()
    val variance = values.map { (it - mean) * (it - mean) }.average()
    return sqrt(variance)
  }
}

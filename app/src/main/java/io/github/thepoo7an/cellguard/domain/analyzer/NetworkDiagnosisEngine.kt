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
  companion object {
    const val MIN_REPORT_SAMPLES = 3
  }

  fun buildSessionReport(
    session: SessionEntity,
    signalSamples: List<SignalSampleEntity>,
    networkSamples: List<NetworkSampleEntity>,
    events: List<SessionEventEntity>,
    nowMs: Long = System.currentTimeMillis(),
  ): SessionReportSummary {
    val endTime = session.endedAt ?: nowMs
    val durationMs = SessionDurationCalculator.activeDurationMs(
      startedAt = session.startedAt,
      endedAt = endTime,
      events = events,
    ).coerceAtLeast(1000L)
    val durationHours = durationMs / 3_600_000.0
    val wallDurationHours = (endTime - session.startedAt).coerceAtLeast(1000L) / 3_600_000.0

    val totalNet = networkSamples.size
    val validatedCount = networkSamples.count { it.internetValidated }
    val hasSufficientData = totalNet >= MIN_REPORT_SAMPLES
    val validatedCheckRatioPct = if (totalNet > 0) (validatedCount * 100.0) / totalNet else 0.0

    val usableSamples = networkSamples.count { sample ->
      sample.internetValidated &&
        (sample.probeFailurePercent == null || sample.probeFailurePercent < 10.0) &&
        (sample.latencyMs == null || sample.latencyMs < 350.0)
    }
    val usableNetworkRatio = if (totalNet > 0) {
      (usableSamples * 100.0) / totalNet
    } else {
      0.0
    }

    val latencies = networkSamples.mapNotNull { it.latencyMs }.sorted()
    val medianLatency = percentile(latencies, 0.50)
    val p95Latency = percentile(latencies, 0.95)

    val jitters = networkSamples.mapNotNull { it.jitterMs }
    val avgJitter = if (jitters.isNotEmpty()) jitters.average() else null

    val failures = networkSamples.mapNotNull { it.probeFailurePercent }
    val avgFailure = if (failures.isNotEmpty()) failures.average() else null

    val rsrps = signalSamples.mapNotNull { it.rsrp }
    val avgRsrp = if (rsrps.isNotEmpty()) rsrps.average().toInt() else null
    val minRsrp = rsrps.minOrNull()
    val rsrpStdDev = stdDev(rsrps.map { it.toDouble() })

    val maxTemp = networkSamples.mapNotNull { it.deviceTempC }.maxOrNull()
    val alternateRouteTypes = networkSamples
      .map { it.transportType }
      .filter { transport ->
        transport != "None" && (
          !transport.contains("Cellular", ignoreCase = true) ||
            transport.contains("Wi-Fi", ignoreCase = true) ||
            transport.contains("Ethernet", ignoreCase = true) ||
            transport.contains("VPN", ignoreCase = true)
          )
      }
      .distinct()

    val outageEvents = events.count {
      it.eventType == EventType.NETWORK_LOST.name ||
        it.eventType == EventType.INTERNET_UNVALIDATED.name
    }
    val unvalidatedSamples = networkSamples.count { !it.internetValidated }
    val effectiveOutages = max(outageEvents, if (unvalidatedSamples > 0 && outageEvents == 0) 1 else 0)
    val outagesPerHour = if (durationHours > 0.01) effectiveOutages / durationHours else effectiveOutages.toDouble()

    val cellChanges = events.filter { it.eventType == EventType.CELL_CHANGED.name }
    val correlatedHandoverDrops = if (alternateRouteTypes.isEmpty()) {
      countCorrelatedHandoverDrops(cellChanges, networkSamples)
    } else {
      0
    }

    val batteryLevelDelta = if (session.startBatteryPercent != null && session.endBatteryPercent != null) {
      session.endBatteryPercent - session.startBatteryPercent
    } else null
    val batteryDeltaPerWallHour = if (batteryLevelDelta != null && wallDurationHours > 0.05) {
      batteryLevelDelta / wallDurationHours
    } else null

    val findings = if (hasSufficientData) {
      evaluateDiagnosticMatrix(
        avgRsrp = avgRsrp,
        minRsrp = minRsrp,
        rsrpStdDev = rsrpStdDev,
        medianLatency = medianLatency,
        p95Latency = p95Latency,
        avgJitter = avgJitter,
        avgFailure = avgFailure,
        validatedCheckRatioPct = validatedCheckRatioPct,
        maxTemp = maxTemp,
        cellChangeCount = cellChanges.size,
        correlatedHandoverDrops = correlatedHandoverDrops,
        unvalidatedSamples = unvalidatedSamples,
        alternateRouteTypes = alternateRouteTypes,
        networkSamples = networkSamples,
      )
    } else {
      listOf(
        DiagnosisFinding(
          category = DiagnosisCategory.INSUFFICIENT_DATA,
          severity = AlertSeverity.INFO,
          headline = "More Samples Required",
          evidence = "Only $totalNet network samples are available; at least $MIN_REPORT_SAMPLES are required for a reliable diagnosis.",
          recommendation = "Run a monitoring session for several check intervals before interpreting validated-route ratios or root-cause findings.",
        )
      )
    }

    return SessionReportSummary(
      sessionId = session.id,
      durationMs = durationMs,
      hasSufficientData = hasSufficientData,
      usableNetworkSampleRatioPct = usableNetworkRatio,
      validatedCheckRatioPct = validatedCheckRatioPct,
      medianLatencyMs = medianLatency,
      p95LatencyMs = p95Latency,
      avgJitterMs = avgJitter,
      avgProbeFailurePct = avgFailure,
      avgRsrpDbm = avgRsrp,
      minRsrpDbm = minRsrp,
      maxTempC = maxTemp,
      outagesPerHour = outagesPerHour,
      outageCount = effectiveOutages,
      cellChangeCount = cellChanges.size,
      correlatedHandoverDrops = correlatedHandoverDrops,
      monitoringDataKb = session.monitoringDataBytes / 1024.0,
      batteryLevelDeltaPct = batteryLevelDelta,
      batteryLevelDeltaPerWallHour = batteryDeltaPerWallHour,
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
    avgFailure: Double?,
    validatedCheckRatioPct: Double,
    maxTemp: Double?,
    cellChangeCount: Int,
    correlatedHandoverDrops: Int,
    unvalidatedSamples: Int,
    alternateRouteTypes: List<String>,
    networkSamples: List<NetworkSampleEntity>,
  ): List<DiagnosisFinding> {
    val findings = mutableListOf<DiagnosisFinding>()
    val hasAlternateRoute = alternateRouteTypes.isNotEmpty()
    val cellularRouteOnly = !hasAlternateRoute && networkSamples.any {
      it.transportType.contains("Cellular", ignoreCase = true)
    }

    if (hasAlternateRoute) {
      findings += DiagnosisFinding(
        category = DiagnosisCategory.ROUTE_NOT_CELLULAR,
        severity = AlertSeverity.INFO,
        headline = "Probe Results Include a Non-Cellular Route",
        evidence = "Android's active route included ${alternateRouteTypes.joinToString()} during this session.",
        recommendation = "Disable upstream Wi-Fi or VPN and repeat the session before correlating HTTPS results with cellular RSRP or serving-cell behavior.",
      )
    }

    // Rule 1: Weak RSRP + degraded performance -> Weak Radio Coverage
    val hasWeakSignal = (avgRsrp != null && avgRsrp <= -108) || (minRsrp != null && minRsrp <= -114)
    val hasPerfIssue = (medianLatency != null && medianLatency >= 140.0) ||
      (avgFailure != null && avgFailure >= 3.0) ||
      networkSamples.any { it.downloadMbps != null && it.downloadMbps < 5.0 }
    if (cellularRouteOnly && hasWeakSignal && (hasPerfIssue || networkSamples.isEmpty())) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.RADIO_COVERAGE_WEAK,
          severity = if ((avgRsrp ?: -100) <= -114) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "Weak Radio Coverage Detected",
          evidence = "Avg RSRP ${avgRsrp ?: "N/A"} dBm (Min ${minRsrp ?: "N/A"} dBm) alongside slow HTTPS responses or reduced throughput.",
          recommendation = "Reposition the phone closer to an exterior window or higher shelf away from concrete walls before starting large console/PC downloads.",
        )
      )
    }

    // Rule 2: Stable/Healthy RSRP + High Latency / Probe Failure -> Network Congestion or Routing
    val stableStrongSignal = cellularRouteOnly &&
      avgRsrp != null && avgRsrp >= -100 && (rsrpStdDev == null || rsrpStdDev < 6.0)
    val elevatedLatencyOrLoss = (medianLatency != null && medianLatency >= 150.0) ||
      (p95Latency != null && p95Latency >= 280.0) ||
      (avgFailure != null && avgFailure >= 4.0)
    if (stableStrongSignal && elevatedLatencyOrLoss) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.CONGESTION_OR_ROUTING,
          severity = AlertSeverity.WARNING,
          headline = "Likely Radio-Sector Congestion or Upstream Routing Delay",
          evidence = "Radio signal remained steady (${avgRsrp} dBm), yet median/P95 HTTPS response time reached ${medianLatency?.toInt() ?: "--"}/${p95Latency?.toInt() ?: "--"} ms.",
          recommendation = "Signal strength is not the primary bottleneck. Schedule heavy downloads during off-peak hours or compare an alternate carrier SIM.",
        )
      )
    }

    // Rule 3: Cell ID Handover coinciding with degradation
    if (cellularRouteOnly && correlatedHandoverDrops > 0) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.CELL_HANDOVER_DROP,
          severity = AlertSeverity.WARNING,
          headline = "Serving Cell Changes Correlated with Degradation",
          evidence = "$correlatedHandoverDrops of $cellChangeCount serving Cell ID transitions coincided with slow HTTPS responses, probe failures, or speed drops.",
          recommendation = "The phone is switching repeatedly between serving cells. Place the device in a fixed spot with a dominant line-of-sight sector.",
        )
      )
    }

    // Rule 4: Connected transport + Internet Unvalidated -> Phone Internet Path Disruption
    if (unvalidatedSamples > 0 || validatedCheckRatioPct < 98.0) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.PHONE_INTERNET_LOSS,
          severity = if (validatedCheckRatioPct < 90.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "Phone Internet Path Lost While Transport Stayed Up",
          evidence = "Internet validation was active for ${"%.1f".format(validatedCheckRatioPct)}% of checks ($unvalidatedSamples unvalidated intervals).",
          recommendation = "Connected Hotspot clients may remain on Wi-Fi without data flow. Check carrier APN stability and toggle Airplane Mode briefly if stalled.",
        )
      )
    }

    // Rule 5: High probe failure or high response-time variation -> path instability
    if ((avgFailure != null && avgFailure >= 5.0) || (avgJitter != null && avgJitter >= 35.0)) {
      findings.add(
        DiagnosisFinding(
          category = DiagnosisCategory.PATH_INSTABILITY,
          severity = if ((avgFailure ?: 0.0) >= 10.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          headline = "Unstable HTTPS Probe Results",
          evidence = "Average probe failure ${avgFailure?.let { "${"%.1f".format(it)}%" } ?: "not sampled"}; adjacent-response variation ${avgJitter?.let { "${"%.1f".format(it)} ms" } ?: "not sampled"}.",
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
          headline = "Measured Internet Path Operated Within Stable Bounds",
          evidence = "Android internet validation passed ${"%.1f".format(validatedCheckRatioPct)}% of checks; median HTTPS response ${medianLatency?.let { "${it.toInt()} ms" } ?: "not sampled"}; probe failure ${avgFailure?.let { "${"%.1f".format(it)}%" } ?: "not sampled"}.",
          recommendation = "The measured route appears suitable for a sustained download; keep the endpoint and active transport in mind when comparing sessions.",
        )
      )
    }

    return findings
  }

  private fun countCorrelatedHandoverDrops(
    cellChanges: List<SessionEventEntity>,
    networkSamples: List<NetworkSampleEntity>,
  ): Int {
    val cellularSamples = networkSamples.filter {
      it.transportType.contains("Cellular", ignoreCase = true)
    }
    if (cellChanges.isEmpty() || cellularSamples.isEmpty()) return 0
    val baselineLatency = cellularSamples.mapNotNull { it.latencyMs }.sorted().let {
      percentile(it, 0.50) ?: 100.0
    }
    var correlated = 0
    for (event in cellChanges) {
      val windowStart = event.timestamp - 20_000L
      val windowEnd = event.timestamp + 45_000L
      val nearby = cellularSamples.filter { it.timestamp in windowStart..windowEnd }
      val degraded = nearby.any { sample ->
        !sample.internetValidated ||
          (sample.probeFailurePercent != null && sample.probeFailurePercent >= 5.0) ||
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

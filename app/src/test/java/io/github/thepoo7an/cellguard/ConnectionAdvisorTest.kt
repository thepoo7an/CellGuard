package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.domain.analyzer.ConnectionAdvisor
import io.github.thepoo7an.cellguard.domain.model.AdvicePriority
import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotState
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionAdvisorTest {
  private val advisor = ConnectionAdvisor()

  @Test
  fun weakSignalHeatAndProbeFailuresProduceActionableHonestGuidance() {
    val advice = advisor.buildAdvice(
      cellular = CellularSnapshot(rsrp = -116, networkType = "5G NSA"),
      network = NetworkSnapshot(
        isConnected = true,
        internetValidated = true,
        hasCellularTransport = true,
        batteryTempC = 45.5,
      ),
      hotspot = HotspotSnapshot(state = HotspotState.ACTIVE),
      probe = probe(failurePct = 25.0, medianMs = 240.0),
    )

    assertEquals(AdvicePriority.URGENT, advice.first().priority)
    assertTrue(advice.any { it.title.contains("heat", ignoreCase = true) })
    assertTrue(advice.any { it.action.contains("window", ignoreCase = true) })
    assertTrue(advice.any { it.rationale.contains("not an ICMP", ignoreCase = true) })
    assertTrue(advice.any { it.priority == AdvicePriority.LIMITATION })
  }

  @Test
  fun validatedHealthyRouteProducesGoodAdviceWithoutClaimingRadioControl() {
    val advice = advisor.buildAdvice(
      cellular = CellularSnapshot(rsrp = -90, networkType = "LTE (4G)"),
      network = NetworkSnapshot(
        isConnected = true,
        internetValidated = true,
        hasCellularTransport = true,
        batteryTempC = 32.0,
      ),
      hotspot = HotspotSnapshot(state = HotspotState.ACTIVE),
      probe = probe(failurePct = 0.0, medianMs = 65.0),
    )

    assertTrue(advice.any { it.priority == AdvicePriority.GOOD })
    assertTrue(advice.any { it.priority == AdvicePriority.LIMITATION })
    val combined = advice.joinToString(" ") { "${it.title} ${it.action} ${it.rationale}" }.lowercase()
    assertTrue("Advisor must not claim it can boost RF power", "boost signal" !in combined)
    assertTrue("Advisor must disclose Android radio control limits", "radio power" in combined)
  }

  @Test
  fun wifiDefaultRouteWarnsThatProbeIsNotMeasuringCellularPath() {
    val advice = advisor.buildAdvice(
      cellular = CellularSnapshot(rsrp = -95),
      network = NetworkSnapshot(
        isConnected = true,
        internetValidated = true,
        hasWifiTransport = true,
        hasCellularTransport = false,
      ),
      hotspot = HotspotSnapshot(state = HotspotState.INACTIVE),
      probe = null,
    )

    assertTrue(advice.any { it.title.contains("Wi-Fi") && it.rationale.contains("default route") })
    assertTrue(advice.any { it.title.contains("Hotspot") })
  }

  private fun probe(failurePct: Double, medianMs: Double) = StabilityProbeResult(
    targetUrl = "https://example.com/probe",
    methodology = "test",
    totalProbes = 8,
    successfulProbes = 8,
    avgLatencyMs = medianMs,
    medianLatencyMs = medianMs,
    p95LatencyMs = medianMs,
    jitterMs = 0.0,
    probeFailurePercent = failurePct,
    bytesTransferred = 0L,
    attempts = emptyList(),
  )
}

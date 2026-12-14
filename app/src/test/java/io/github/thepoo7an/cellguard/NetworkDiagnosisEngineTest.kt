package io.github.thepoo7an.cellguard

import io.github.thepoo7an.cellguard.data.local.NetworkSampleEntity
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.data.local.SignalSampleEntity
import io.github.thepoo7an.cellguard.domain.analyzer.NetworkDiagnosisEngine
import io.github.thepoo7an.cellguard.domain.model.DiagnosisCategory
import io.github.thepoo7an.cellguard.domain.model.EventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDiagnosisEngineTest {
  private val engine = NetworkDiagnosisEngine()

  @Test
  fun emptySessionIsReportedAsInsufficientInsteadOfPerfectAvailability() {
    val start = 1_700_000_000_000L
    val session = SessionEntity(
      id = "s-empty",
      startedAt = start,
      endedAt = start + 10_000L,
      profile = "NORMAL",
    )

    val report = engine.buildSessionReport(session, emptyList(), emptyList(), emptyList())

    assertEquals(false, report.hasSufficientData)
    assertEquals(0.0, report.validatedCheckRatioPct, 0.0)
    assertEquals(0.0, report.usableNetworkSampleRatioPct, 0.0)
    assertEquals(1, report.findings.size)
    assertEquals(DiagnosisCategory.INSUFFICIENT_DATA, report.findings.single().category)
  }

  @Test
  fun twoSamplesRemainInsufficientForRootCauseClaims() {
    val start = 1_700_000_000_000L
    val session = SessionEntity(
      id = "s-short",
      startedAt = start,
      endedAt = start + 20_000L,
      profile = "NORMAL",
    )
    val networks = listOf(
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 5_000L, internetValidated = true, transportType = "Cellular"),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 10_000L, internetValidated = true, transportType = "Cellular"),
    )

    val report = engine.buildSessionReport(session, emptyList(), networks, emptyList())

    assertEquals(false, report.hasSufficientData)
    assertEquals(DiagnosisCategory.INSUFFICIENT_DATA, report.findings.single().category)
  }

  @Test
  fun wifiProbeResultsAreNotMisattributedToCellularSignal() {
    val start = 1_700_000_000_000L
    val session = SessionEntity(
      id = "s-wifi-route",
      startedAt = start,
      endedAt = start + 60_000L,
      profile = "DIAGNOSTIC",
    )
    val signals = listOf(
      SignalSampleEntity(sessionId = session.id, timestamp = start + 5_000L, rsrp = -118),
      SignalSampleEntity(sessionId = session.id, timestamp = start + 15_000L, rsrp = -117),
      SignalSampleEntity(sessionId = session.id, timestamp = start + 25_000L, rsrp = -119),
    )
    val networks = listOf(
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 5_000L, internetValidated = true, transportType = "Wi-Fi", latencyMs = 220.0),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 15_000L, internetValidated = true, transportType = "Wi-Fi", latencyMs = 240.0),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 25_000L, internetValidated = true, transportType = "Wi-Fi", latencyMs = 260.0),
    )

    val report = engine.buildSessionReport(session, signals, networks, emptyList())

    assertTrue(report.findings.any { it.category == DiagnosisCategory.ROUTE_NOT_CELLULAR })
    assertTrue(report.findings.none { it.category == DiagnosisCategory.RADIO_COVERAGE_WEAK })
    assertTrue(report.findings.none { it.category == DiagnosisCategory.CONGESTION_OR_ROUTING })
  }

  @Test
  fun strongStableSignalWithHighLatency_identifiesCongestion() {
    val start = 1_700_000_000_000L
    val session = SessionEntity(
      id = "s-congestion",
      startedAt = start,
      endedAt = start + 600_000L,
      profile = "DOWNLOAD",
      monitoringDataBytes = 4096L,
      startBatteryPercent = 85,
      endBatteryPercent = 83,
    )
    val signals = listOf(
      SignalSampleEntity(sessionId = session.id, timestamp = start + 10_000L, rsrp = -88, cellId = 101L),
      SignalSampleEntity(sessionId = session.id, timestamp = start + 30_000L, rsrp = -89, cellId = 101L),
      SignalSampleEntity(sessionId = session.id, timestamp = start + 50_000L, rsrp = -87, cellId = 101L),
    )
    val networks = listOf(
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 10_000L, internetValidated = true, transportType = "Cellular", latencyMs = 210.0, jitterMs = 22.0, probeFailurePercent = 2.0),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 30_000L, internetValidated = true, transportType = "Cellular", latencyMs = 260.0, jitterMs = 25.0, probeFailurePercent = 4.0),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 50_000L, internetValidated = true, transportType = "Cellular", latencyMs = 310.0, jitterMs = 28.0, probeFailurePercent = 5.0),
    )

    val report = engine.buildSessionReport(session, signals, networks, emptyList())
    assertTrue(report.findings.any { it.category == DiagnosisCategory.CONGESTION_OR_ROUTING })
    assertEquals(-2, report.batteryLevelDeltaPct)
    assertEquals(100.0, report.validatedCheckRatioPct, 0.1)
  }

  @Test
  fun cellHandoverNearLatencySpike_flagsCorrelatedHandoverDrop() {
    val start = 1_700_000_000_000L
    val session = SessionEntity(
      id = "s-handover",
      startedAt = start,
      endedAt = start + 300_000L,
      profile = "DIAGNOSTIC",
    )
    val networks = listOf(
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 10_000L, internetValidated = true, transportType = "Cellular", latencyMs = 60.0, probeFailurePercent = 0.0),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 70_000L, internetValidated = true, transportType = "Cellular", latencyMs = 240.0, probeFailurePercent = 15.0, deviceTempC = 43.5),
      NetworkSampleEntity(sessionId = session.id, timestamp = start + 130_000L, internetValidated = false, transportType = "Cellular", latencyMs = null, probeFailurePercent = 100.0),
    )
    val events = listOf(
      SessionEventEntity(
        sessionId = session.id,
        timestamp = start + 60_000L,
        eventType = EventType.CELL_CHANGED.name,
        title = "Cell Tower Handover",
        details = "101 -> 202",
      )
    )

    val report = engine.buildSessionReport(session, emptyList(), networks, events)
    assertEquals(1, report.cellChangeCount)
    assertEquals(1, report.correlatedHandoverDrops)
    assertTrue(report.findings.any { it.category == DiagnosisCategory.CELL_HANDOVER_DROP })
    assertTrue(report.findings.any { it.category == DiagnosisCategory.THERMAL_THROTTLING })
    assertTrue(report.findings.any { it.category == DiagnosisCategory.PHONE_INTERNET_LOSS })
    assertTrue(report.usableNetworkSampleRatioPct < 50.0)
  }
}

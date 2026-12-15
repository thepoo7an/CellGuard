package io.github.thepoo7an.cellguard.domain.model

enum class DataFreshness(val label: String) {
  LIVE("LIVE"),
  CACHED("CACHED"),
  UNAVAILABLE("UNAVAILABLE"),
  UNSUPPORTED("UNSUPPORTED"),
  PERMISSION_REQUIRED("PERM REQ"),
}

enum class MonitoringProfile(
  val title: String,
  val subtitle: String,
  val defaultIntervalSec: Int,
  val probeCount: Int,
) {
  NORMAL(
    title = "Normal",
    subtitle = "3 HTTPS probes • 30s pause between batches • cell events",
    defaultIntervalSec = 30,
    probeCount = 3,
  ),
  DOWNLOAD(
    title = "Download",
    subtitle = "5 HTTPS probes • 15s pause between batches • alerts",
    defaultIntervalSec = 15,
    probeCount = 5,
  ),
  DIAGNOSTIC(
    title = "Diagnostic",
    subtitle = "8 HTTPS probes • 5s pause between batches • phase timing",
    defaultIntervalSec = 5,
    probeCount = 8,
  ),
}

enum class SessionStatus(val label: String) {
  ACTIVE("ACTIVE"),
  PAUSED("PAUSED"),
  COMPLETED("COMPLETED"),
  INTERRUPTED("INTERRUPTED"),
}

enum class EventType(val label: String) {
  CELL_CHANGED("Serving Cell Change"),
  NETWORK_LOST("Network Lost"),
  NETWORK_RESTORED("Network Restored"),
  NETWORK_ROUTE_CHANGED("Network Route Changed"),
  INTERNET_UNVALIDATED("Internet Unvalidated"),
  HOTSPOT_STATE_CHANGED("Hotspot Changed"),
  HIGH_TEMPERATURE("High Temperature"),
  QUALITY_ALERT("Quality Alert"),
  SESSION_PAUSED("Session Paused"),
  SESSION_RESUMED("Session Resumed"),
  SESSION_STOPPED("Session Stopped"),
  SESSION_INTERRUPTED("Session Interrupted"),
}

enum class AlertSeverity {
  INFO,
  WARNING,
  CRITICAL,
}

enum class HotspotState(val label: String) {
  ACTIVE("Active"),
  INACTIVE("Inactive"),
  OEM_RESTRICTED("OEM Restricted"),
  UNAVAILABLE("Unavailable"),
}

data class NeighborCellSnapshot(
  val networkType: String,
  val cellId: Long?,
  val pci: Int?,
  val rsrp: Int?,
  val rsrq: Int?,
  val earfcn: Int?,
)

data class CellularSnapshot(
  val timestamp: Long = System.currentTimeMillis(),
  val operatorName: String? = null,
  val networkType: String = "Unknown",
  val simSlot: Int? = null,
  val cellId: Long? = null,
  val pci: Int? = null,
  val band: Int? = null,
  val earfcn: Int? = null,
  val rsrp: Int? = null,
  val rsrq: Int? = null,
  val sinr: Double? = null,
  val signalLevel: Int? = null,
  val freshness: DataFreshness = DataFreshness.UNAVAILABLE,
  val detailNote: String = "Waiting for modem telemetry",
  val neighbors: List<NeighborCellSnapshot> = emptyList(),
) {
  val qualityLabel: String
    get() = when {
      rsrp == null -> freshness.label
      rsrp >= -85 -> "Excellent"
      rsrp >= -98 -> "Good"
      rsrp >= -110 -> "Fair"
      else -> "Weak"
    }
}

data class NetworkSnapshot(
  val timestamp: Long = System.currentTimeMillis(),
  val isConnected: Boolean = false,
  val internetValidated: Boolean = false,
  val transportType: String = "None",
  val hasCellularTransport: Boolean = false,
  val hasWifiTransport: Boolean = false,
  val hasVpnTransport: Boolean = false,
  val downstreamKbps: Int? = null,
  val upstreamKbps: Int? = null,
  val isMetered: Boolean = true,
  val batteryTempC: Double? = null,
  val batteryPercent: Int? = null,
  val isCharging: Boolean = false,
) {
  val statusLabel: String
    get() = when {
      !isConnected -> "No Network"
      internetValidated -> "Internet Validated"
      else -> "Connected • No Internet"
    }
}

data class HotspotSnapshot(
  val timestamp: Long = System.currentTimeMillis(),
  val state: HotspotState = HotspotState.UNAVAILABLE,
  val interfaceName: String? = null,
  val clientVisibilityNote: String = "Connected client list restricted by Android OEM APIs",
  val freshness: DataFreshness = DataFreshness.UNAVAILABLE,
)

data class PresetEndpoint(
  val name: String,
  val url: String,
  val description: String,
)

object DefaultEndpoints {
  val probePresets = listOf(
    PresetEndpoint(
      name = "Cloudflare Trace (HTTPS)",
      url = "https://1.1.1.1/cdn-cgi/trace",
      description = "Fast global edge endpoint for HTTPS latency probes",
    ),
    PresetEndpoint(
      name = "Google Generate 204",
      url = "https://connectivitycheck.gstatic.com/generate_204",
      description = "Lightweight zero-body connectivity validation target",
    ),
    PresetEndpoint(
      name = "Cloudflare DNS Edge",
      url = "https://cloudflare.com/cdn-cgi/trace",
      description = "Alternate Cloudflare hostname route check",
    ),
  )

  val downloadPresets = listOf(
    PresetEndpoint(
      name = "Cloudflare Speed Payload",
      url = "https://speed.cloudflare.com/__down?bytes=",
      description = "Dynamic byte-size HTTPS stream (appends byte count)",
    ),
    PresetEndpoint(
      name = "Hetzner 100MB Test File",
      url = "https://ash-speed.hetzner.com/100MB.bin",
      description = "Fixed European test binary (reads up to chosen MB cap)",
    ),
  )

  const val DEFAULT_PROBE_URL = "https://1.1.1.1/cdn-cgi/trace"
  const val DEFAULT_DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes="
}

data class AppSettings(
  val defaultProfile: MonitoringProfile = MonitoringProfile.DOWNLOAD,
  val normalIntervalSec: Int = 30,
  val downloadIntervalSec: Int = 15,
  val diagnosticIntervalSec: Int = 5,
  val probeUrl: String = DefaultEndpoints.DEFAULT_PROBE_URL,
  val downloadUrl: String = DefaultEndpoints.DEFAULT_DOWNLOAD_URL,
  val defaultDownloadSizeMb: Int = 25,
  val latencyAlertThresholdMs: Int = 180,
  val probeFailureAlertThresholdPct: Int = 5,
  val highTempThresholdC: Double = 42.0,
  val cellChangeAlertEnabled: Boolean = true,
  val qualityAlertsEnabled: Boolean = true,
  val retentionDays: Int = 14,
) {
  fun intervalFor(profile: MonitoringProfile): Int = when (profile) {
    MonitoringProfile.NORMAL -> normalIntervalSec
    MonitoringProfile.DOWNLOAD -> downloadIntervalSec
    MonitoringProfile.DIAGNOSTIC -> diagnosticIntervalSec
  }.coerceIn(3, 120)
}

data class ProbeAttempt(
  val index: Int,
  val success: Boolean,
  /** Time from starting the HTTPS call until response headers arrive. Not an ICMP round trip. */
  val responseTimeMs: Double?,
  val httpCode: Int?,
  val dnsMs: Double? = null,
  val connectMs: Double? = null,
  val tlsMs: Double? = null,
  val bytesRead: Long = 0L,
  val error: String? = null,
)

data class StabilityProbeResult(
  val timestamp: Long = System.currentTimeMillis(),
  val targetUrl: String,
  val methodology: String,
  val totalProbes: Int,
  val successfulProbes: Int,
  val avgLatencyMs: Double?,
  val medianLatencyMs: Double?,
  val p95LatencyMs: Double?,
  val jitterMs: Double?,
  val probeFailurePercent: Double,
  val bytesTransferred: Long,
  val attempts: List<ProbeAttempt>,
)

data class SpeedPoint(
  val elapsedSec: Float,
  val speedMbps: Double,
  val rsrp: Int?,
  val cellId: Long?,
)

data class DownloadTestProgress(
  val isRunning: Boolean = false,
  val targetUrl: String = "",
  val targetBytes: Long = 0L,
  val downloadedBytes: Long = 0L,
  val currentMbps: Double = 0.0,
  val avgMbps: Double = 0.0,
  val peakMbps: Double = 0.0,
  val minMbps: Double = 0.0,
  val elapsedMs: Long = 0L,
  val speedHistory: List<SpeedPoint> = emptyList(),
  val cellHandoversDuringTest: Int = 0,
  val errorMessage: String? = null,
  val completed: Boolean = false,
)

enum class DiagnosisCategory(val title: String) {
  INSUFFICIENT_DATA("Insufficient Data"),
  ROUTE_NOT_CELLULAR("Probe Route Is Not Cellular-Only"),
  RADIO_COVERAGE_WEAK("Weak Radio Coverage"),
  CONGESTION_OR_ROUTING("Network Congestion / Routing"),
  CELL_HANDOVER_DROP("Cell Handover Degradation"),
  PHONE_INTERNET_LOSS("Phone Internet Path Disruption"),
  PATH_INSTABILITY("High Path Instability"),
  THERMAL_THROTTLING("Device Thermal Throttling Risk"),
  STABLE_LINK("Stable Cellular Path"),
}

data class DiagnosisFinding(
  val category: DiagnosisCategory,
  val severity: AlertSeverity,
  val headline: String,
  val evidence: String,
  val recommendation: String,
)

data class CellChangeRecord(
  val timestamp: Long,
  val previousCellId: Long?,
  val newCellId: Long?,
  val newPci: Int?,
  val rsrpAtChange: Int?,
  val correlatedDegradation: Boolean,
  val note: String,
)

data class LiveAlertBanner(
  val id: Long = System.currentTimeMillis(),
  val type: EventType,
  val severity: AlertSeverity,
  val title: String,
  val message: String,
  val timestamp: Long = System.currentTimeMillis(),
)

enum class AdvicePriority {
  GOOD,
  ACTION,
  URGENT,
  LIMITATION,
}

data class OptimizationAdvice(
  val priority: AdvicePriority,
  val title: String,
  val action: String,
  val rationale: String,
)

data class SessionReportSummary(
  val sessionId: String,
  val durationMs: Long,
  val hasSufficientData: Boolean,
  val usableNetworkSampleRatioPct: Double,
  val validatedCheckRatioPct: Double,
  val medianLatencyMs: Double?,
  val p95LatencyMs: Double?,
  val avgJitterMs: Double?,
  val avgProbeFailurePct: Double?,
  val avgRsrpDbm: Int?,
  val minRsrpDbm: Int?,
  val maxTempC: Double?,
  val outagesPerHour: Double,
  val outageCount: Int,
  val cellChangeCount: Int,
  val correlatedHandoverDrops: Int,
  val monitoringDataKb: Double,
  val batteryLevelDeltaPct: Int?,
  val batteryLevelDeltaPerWallHour: Double?,
  val findings: List<DiagnosisFinding>,
)

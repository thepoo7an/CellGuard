package io.github.thepoo7an.cellguard.core.monitoring

import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.thepoo7an.cellguard.core.notifications.CellGuardNotificationManager
import io.github.thepoo7an.cellguard.data.local.NetworkSampleEntity
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.data.local.SignalSampleEntity
import io.github.thepoo7an.cellguard.data.repository.SessionRepository
import io.github.thepoo7an.cellguard.data.repository.SettingsRepository
import io.github.thepoo7an.cellguard.domain.model.AlertSeverity
import io.github.thepoo7an.cellguard.domain.model.EventType
import io.github.thepoo7an.cellguard.domain.model.HotspotState
import io.github.thepoo7an.cellguard.domain.model.LiveAlertBanner
import io.github.thepoo7an.cellguard.domain.model.MonitoringProfile
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import io.github.thepoo7an.cellguard.domain.model.SessionStatus
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult
import io.github.thepoo7an.cellguard.platform.connectivity.NetworkMonitor
import io.github.thepoo7an.cellguard.platform.probes.NetworkProbeRunner
import io.github.thepoo7an.cellguard.platform.telephony.CellularMonitor
import io.github.thepoo7an.cellguard.platform.tethering.HotspotMonitor
import io.github.thepoo7an.cellguard.service.monitoring.MonitoringForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

class SessionCoordinator(
  private val context: Context,
  private val sessionRepository: SessionRepository,
  private val settingsRepository: SettingsRepository,
  private val cellularMonitor: CellularMonitor,
  private val networkMonitor: NetworkMonitor,
  private val hotspotMonitor: HotspotMonitor,
  private val probeRunner: NetworkProbeRunner,
  private val notificationManager: CellGuardNotificationManager,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val _activeSession = MutableStateFlow<SessionEntity?>(null)
  val activeSession: StateFlow<SessionEntity?> = _activeSession.asStateFlow()

  private val _selectedProfile = MutableStateFlow(MonitoringProfile.DOWNLOAD)
  val selectedProfile: StateFlow<MonitoringProfile> = _selectedProfile.asStateFlow()

  private val _elapsedSeconds = MutableStateFlow(0L)
  val elapsedSeconds: StateFlow<Long> = _elapsedSeconds.asStateFlow()

  private val _lastProbeResult = MutableStateFlow<StabilityProbeResult?>(null)
  val lastProbeResult: StateFlow<StabilityProbeResult?> = _lastProbeResult.asStateFlow()

  private val _liveAlerts = MutableStateFlow<List<LiveAlertBanner>>(emptyList())
  val liveAlerts: StateFlow<List<LiveAlertBanner>> = _liveAlerts.asStateFlow()

  private val _liveSignalHistory = MutableStateFlow<List<Int>>(emptyList())
  val liveSignalHistory: StateFlow<List<Int>> = _liveSignalHistory.asStateFlow()

  private val _liveLatencyHistory = MutableStateFlow<List<Double>>(emptyList())
  val liveLatencyHistory: StateFlow<List<Double>> = _liveLatencyHistory.asStateFlow()

  private val signalBuffer = mutableListOf<SignalSampleEntity>()
  private val networkBuffer = mutableListOf<NetworkSampleEntity>()
  private val bufferLock = Any()

  private var samplingJob: Job? = null
  private var timerJob: Job? = null
  private var lastHighTempAlertMs = 0L
  private var lastCellChangeTimestampMs = 0L

  init {
    setupPlatformEventListeners()
    scope.launch {
      _selectedProfile.value = settingsRepository.getLastSelectedProfile()
      restoreOpenSessionIfNeeded()
    }
  }

  fun startPassiveTelemetry() {
    cellularMonitor.start()
    networkMonitor.start()
    hotspotMonitor.refresh()
  }

  fun selectProfile(profile: MonitoringProfile) {
    _selectedProfile.value = profile
    scope.launch {
      settingsRepository.updateSettings { it.copy(defaultProfile = profile) }
    }
  }

  fun dismissAlert(id: Long) {
    _liveAlerts.update { list -> list.filterNot { it.id == id } }
  }

  fun startSession(profile: MonitoringProfile = _selectedProfile.value) {
    scope.launch {
      val existing = _activeSession.value
      if (existing != null && existing.status == SessionStatus.ACTIVE.name) return@launch

      _selectedProfile.value = profile
      startPassiveTelemetry()
      val cell = cellularMonitor.snapshot.value
      val net = networkMonitor.snapshot.value
      val hotspot = hotspotMonitor.refresh()
      val now = System.currentTimeMillis()

      val session = SessionEntity(
        id = UUID.randomUUID().toString(),
        startedAt = now,
        endedAt = null,
        profile = profile.name,
        operatorName = cell.operatorName,
        networkType = cell.networkType,
        simSlot = cell.simSlot,
        hotspotMode = hotspot.state.name,
        status = SessionStatus.ACTIVE.name,
        monitoringDataBytes = 0L,
        startBatteryPercent = net.batteryPercent,
        endBatteryPercent = net.batteryPercent,
      )
      sessionRepository.createSession(session)
      _activeSession.value = session
      _elapsedSeconds.value = 0L
      _liveSignalHistory.value = emptyList()
      _liveLatencyHistory.value = emptyList()

      startForegroundServiceSafe(MonitoringForegroundService.ACTION_START)
      startLoops(session)
    }
  }

  fun pauseSession(reason: String = "Paused by user") {
    scope.launch {
      val current = _activeSession.value ?: return@launch
      if (current.status != SessionStatus.ACTIVE.name) return@launch
      samplingJob?.cancel()
      timerJob?.cancel()
      flushBuffers()

      val updated = current.copy(
        status = SessionStatus.PAUSED.name,
        endBatteryPercent = networkMonitor.snapshot.value.batteryPercent,
      )
      sessionRepository.updateSession(updated)
      sessionRepository.insertEvent(
        SessionEventEntity(
          sessionId = updated.id,
          timestamp = System.currentTimeMillis(),
          eventType = EventType.SESSION_PAUSED.name,
          severity = AlertSeverity.INFO.name,
          title = "Session Paused",
          details = reason,
        )
      )
      _activeSession.value = updated
      notificationManager.updateMonitoringNotification(
        profileLabel = updated.profile,
        statusLine = reason,
        isPaused = true,
      )
    }
  }

  fun resumeSession() {
    scope.launch {
      val current = _activeSession.value ?: return@launch
      if (current.status != SessionStatus.PAUSED.name) return@launch
      val resumed = current.copy(status = SessionStatus.ACTIVE.name)
      sessionRepository.updateSession(resumed)
      _activeSession.value = resumed
      startForegroundServiceSafe(MonitoringForegroundService.ACTION_START)
      startLoops(resumed)
    }
  }

  fun stopSession(reason: String = "Stopped by user") {
    scope.launch {
      val current = _activeSession.value ?: return@launch
      samplingJob?.cancel()
      timerJob?.cancel()
      flushBuffers()

      val now = System.currentTimeMillis()
      val completed = current.copy(
        endedAt = now,
        status = SessionStatus.COMPLETED.name,
        endBatteryPercent = networkMonitor.snapshot.value.batteryPercent ?: current.endBatteryPercent,
      )
      sessionRepository.updateSession(completed)
      sessionRepository.insertEvent(
        SessionEventEntity(
          sessionId = completed.id,
          timestamp = now,
          eventType = EventType.SESSION_STOPPED.name,
          severity = AlertSeverity.INFO.name,
          title = "Session Completed",
          details = reason,
        )
      )
      _activeSession.value = null
      _elapsedSeconds.value = 0L
      stopForegroundServiceSafe()
    }
  }

  suspend fun recordManualProbeResult(result: StabilityProbeResult) {
    _lastProbeResult.value = result
    result.medianLatencyMs?.let { lat ->
      _liveLatencyHistory.update { (it + lat).takeLast(30) }
    }
    val session = _activeSession.value ?: return
    val net = networkMonitor.snapshot.value
    val updatedSession = session.copy(
      monitoringDataBytes = session.monitoringDataBytes + result.bytesTransferred,
      endBatteryPercent = net.batteryPercent ?: session.endBatteryPercent,
    )
    _activeSession.value = updatedSession
    sessionRepository.updateSession(updatedSession)

    val sample = NetworkSampleEntity(
      sessionId = session.id,
      timestamp = result.timestamp,
      internetValidated = net.internetValidated,
      transportType = net.transportType,
      latencyMs = result.medianLatencyMs,
      jitterMs = result.jitterMs,
      packetLossPercent = result.packetLossPercent,
      probeTarget = result.targetUrl,
      deviceTempC = net.batteryTempC,
    )
    sessionRepository.insertNetworkSamplesBatch(listOf(sample))
    evaluateQualityAlerts(session.id, result, net)
  }

  suspend fun recordDownloadTestSample(avgMbps: Double, bytesTransferred: Long, targetUrl: String) {
    val session = _activeSession.value ?: return
    val net = networkMonitor.snapshot.value
    val sample = NetworkSampleEntity(
      sessionId = session.id,
      timestamp = System.currentTimeMillis(),
      internetValidated = net.internetValidated,
      transportType = net.transportType,
      downloadMbps = avgMbps,
      probeTarget = targetUrl,
      deviceTempC = net.batteryTempC,
    )
    sessionRepository.insertNetworkSamplesBatch(listOf(sample))
    val updated = session.copy(
      monitoringDataBytes = session.monitoringDataBytes + bytesTransferred,
    )
    _activeSession.value = updated
    sessionRepository.updateSession(updated)
  }

  private suspend fun restoreOpenSessionIfNeeded() {
    val open = sessionRepository.getOpenSession() ?: return
    _activeSession.value = open
    _elapsedSeconds.value = ((System.currentTimeMillis() - open.startedAt) / 1000L).coerceAtLeast(0L)
    if (open.status == SessionStatus.ACTIVE.name) {
      startPassiveTelemetry()
      startLoops(open)
    }
  }

  private fun startLoops(session: SessionEntity) {
    timerJob?.cancel()
    timerJob = scope.launch {
      while (isActive) {
        val active = _activeSession.value
        if (active == null || active.status != SessionStatus.ACTIVE.name) break
        _elapsedSeconds.value = ((System.currentTimeMillis() - active.startedAt) / 1000L).coerceAtLeast(0L)
        delay(1000L)
      }
    }

    samplingJob?.cancel()
    samplingJob = scope.launch {
      while (isActive) {
        val currentSession = _activeSession.value
        if (currentSession == null || currentSession.status != SessionStatus.ACTIVE.name) break

        val settings = settingsRepository.getCurrentSettings()
        val profile = runCatching { MonitoringProfile.valueOf(currentSession.profile) }
          .getOrDefault(MonitoringProfile.DOWNLOAD)
        val intervalMs = settings.intervalFor(profile) * 1000L

        cellularMonitor.refreshCellInfo(force = false)
        networkMonitor.refreshNow()
        val hotspot = hotspotMonitor.refresh()
        val cell = cellularMonitor.snapshot.value
        val net = networkMonitor.snapshot.value

        cell.rsrp?.let { rsrp ->
          _liveSignalHistory.update { (it + rsrp).takeLast(30) }
        }

        val probeResult = if (net.isConnected) {
          probeRunner.runStabilityTest(
            targetUrl = settings.probeUrl,
            probeCount = profile.probeCount,
            spacingMs = 150L,
          )
        } else {
          StabilityProbeResult(
            targetUrl = settings.probeUrl,
            methodology = "Skipped probe • No active transport",
            totalProbes = profile.probeCount,
            successfulProbes = 0,
            avgLatencyMs = null,
            medianLatencyMs = null,
            p95LatencyMs = null,
            jitterMs = null,
            packetLossPercent = 100.0,
            bytesTransferred = 0L,
            attempts = emptyList(),
          )
        }
        _lastProbeResult.value = probeResult
        probeResult.medianLatencyMs?.let { lat ->
          _liveLatencyHistory.update { (it + lat).takeLast(30) }
        }

        val now = System.currentTimeMillis()
        val signalEntity = SignalSampleEntity(
          sessionId = currentSession.id,
          timestamp = now,
          cellId = cell.cellId,
          pci = cell.pci,
          band = cell.band,
          rsrp = cell.rsrp,
          rsrq = cell.rsrq,
          sinr = cell.sinr,
          signalLevel = cell.signalLevel,
          networkType = cell.networkType,
          freshness = cell.freshness.name,
        )
        val networkEntity = NetworkSampleEntity(
          sessionId = currentSession.id,
          timestamp = now,
          internetValidated = net.internetValidated,
          transportType = net.transportType,
          latencyMs = probeResult.medianLatencyMs,
          jitterMs = probeResult.jitterMs,
          packetLossPercent = probeResult.packetLossPercent,
          probeTarget = probeResult.targetUrl,
          deviceTempC = net.batteryTempC,
        )

        var shouldFlush = false
        synchronized(bufferLock) {
          signalBuffer.add(signalEntity)
          networkBuffer.add(networkEntity)
          if (signalBuffer.size >= 3) shouldFlush = true
        }
        if (shouldFlush) flushBuffers()

        val updatedSession = currentSession.copy(
          operatorName = cell.operatorName ?: currentSession.operatorName,
          networkType = cell.networkType,
          hotspotMode = hotspot.state.name,
          monitoringDataBytes = currentSession.monitoringDataBytes + probeResult.bytesTransferred,
          endBatteryPercent = net.batteryPercent ?: currentSession.endBatteryPercent,
        )
        _activeSession.value = updatedSession
        sessionRepository.updateSession(updatedSession)

        evaluateQualityAlerts(currentSession.id, probeResult, net)

        val rsrpText = cell.rsrp?.let { "${it} dBm" } ?: cell.freshness.label
        val latText = probeResult.medianLatencyMs?.let { "${it.toInt()} ms" } ?: "Loss ${probeResult.packetLossPercent.toInt()}%"
        notificationManager.updateMonitoringNotification(
          profileLabel = profile.title,
          statusLine = "${net.statusLabel} • $rsrpText • $latText",
          isPaused = false,
        )

        delay(intervalMs)
      }
    }
  }

  private suspend fun flushBuffers() {
    val sigToSave: List<SignalSampleEntity>
    val netToSave: List<NetworkSampleEntity>
    synchronized(bufferLock) {
      sigToSave = signalBuffer.toList()
      netToSave = networkBuffer.toList()
      signalBuffer.clear()
      networkBuffer.clear()
    }
    sessionRepository.insertSignalSamplesBatch(sigToSave)
    sessionRepository.insertNetworkSamplesBatch(netToSave)
  }

  private suspend fun evaluateQualityAlerts(
    sessionId: String,
    probe: StabilityProbeResult,
    net: NetworkSnapshot,
  ) {
    val settings = settingsRepository.getCurrentSettings()
    if (!settings.qualityAlertsEnabled) return

    val now = System.currentTimeMillis()
    val recentCellHandover = (now - lastCellChangeTimestampMs) in 0..45_000L

    if (probe.packetLossPercent >= settings.packetLossAlertThresholdPct) {
      val msg = if (recentCellHandover) {
        "Packet loss hit ${"%.0f".format(probe.packetLossPercent)}% right after a Cell ID handover."
      } else {
        "Packet loss reached ${"%.0f".format(probe.packetLossPercent)}% (${probe.successfulProbes}/${probe.totalProbes} probes)."
      }
      emitAlert(
        sessionId = sessionId,
        type = EventType.QUALITY_ALERT,
        severity = if (probe.packetLossPercent >= 25.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
        title = "Packet Loss Spike",
        message = msg,
      )
    } else if (probe.medianLatencyMs != null && probe.medianLatencyMs >= settings.latencyAlertThresholdMs) {
      val msg = if (recentCellHandover) {
        "Latency jumped to ${probe.medianLatencyMs.toInt()} ms after Cell ID change."
      } else {
        "Median latency ${probe.medianLatencyMs.toInt()} ms exceeded ${settings.latencyAlertThresholdMs} ms threshold."
      }
      emitAlert(
        sessionId = sessionId,
        type = EventType.QUALITY_ALERT,
        severity = AlertSeverity.WARNING,
        title = "High Latency Detected",
        message = msg,
      )
    }

    val temp = net.batteryTempC
    if (temp != null && temp >= settings.highTempThresholdC && (now - lastHighTempAlertMs) > 120_000L) {
      lastHighTempAlertMs = now
      emitAlert(
        sessionId = sessionId,
        type = EventType.HIGH_TEMPERATURE,
        severity = if (temp >= 45.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
        title = "High Device Temperature",
        message = "Battery reached ${"%.1f".format(temp)}°C — modem or hotspot thermal throttling may occur.",
      )
    }
  }

  private fun setupPlatformEventListeners() {
    cellularMonitor.setOnCellChangedListener { previousCellId, newSnapshot ->
      val now = System.currentTimeMillis()
      lastCellChangeTimestampMs = now
      scope.launch {
        val settings = settingsRepository.getCurrentSettings()
        val session = _activeSession.value
        val detail = "Cell ID changed: ${previousCellId ?: "Unknown"} -> ${newSnapshot.cellId ?: "Unknown"} (PCI ${newSnapshot.pci ?: "--"}, RSRP ${newSnapshot.rsrp ?: "--"} dBm)"
        if (session != null) {
          sessionRepository.insertEvent(
            SessionEventEntity(
              sessionId = session.id,
              timestamp = now,
              eventType = EventType.CELL_CHANGED.name,
              severity = AlertSeverity.WARNING.name,
              title = "Cell Tower Handover",
              details = detail,
            )
          )
        }
        if (settings.cellChangeAlertEnabled) {
          val banner = LiveAlertBanner(
            type = EventType.CELL_CHANGED,
            severity = AlertSeverity.WARNING,
            title = "Cell Tower Changed",
            message = detail,
          )
          _liveAlerts.update { (listOf(banner) + it).take(5) }
          if (session != null) {
            notificationManager.postQualityAlert("Cell Tower Changed", detail, AlertSeverity.WARNING)
          }
        }
      }
    }

    networkMonitor.setOnNetworkTransitionListener { previous, current ->
      scope.launch {
        val session = _activeSession.value ?: return@launch
        val now = System.currentTimeMillis()
        when {
          previous.isConnected && !current.isConnected -> {
            emitAlert(
              sessionId = session.id,
              type = EventType.NETWORK_LOST,
              severity = AlertSeverity.CRITICAL,
              title = "Network Transport Lost",
              message = "Phone lost cellular/network transport (${previous.transportType} -> None).",
            )
          }
          !previous.isConnected && current.isConnected -> {
            sessionRepository.insertEvent(
              SessionEventEntity(
                sessionId = session.id,
                timestamp = now,
                eventType = EventType.NETWORK_RESTORED.name,
                severity = AlertSeverity.INFO.name,
                title = "Network Restored",
                details = "Transport re-established via ${current.transportType}.",
              )
            )
          }
          current.isConnected && previous.internetValidated && !current.internetValidated -> {
            emitAlert(
              sessionId = session.id,
              type = EventType.INTERNET_UNVALIDATED,
              severity = AlertSeverity.CRITICAL,
              title = "Internet Unvalidated",
              message = "Transport (${current.transportType}) stays connected, but upstream internet validation failed.",
            )
          }
        }
      }
    }

    hotspotMonitor.setOnStateChangedListener { prev, curr ->
      scope.launch {
        val session = _activeSession.value ?: return@launch
        sessionRepository.insertEvent(
          SessionEventEntity(
            sessionId = session.id,
            timestamp = System.currentTimeMillis(),
            eventType = EventType.HOTSPOT_STATE_CHANGED.name,
            severity = if (curr == HotspotState.INACTIVE) AlertSeverity.WARNING.name else AlertSeverity.INFO.name,
            title = "Hotspot State Changed",
            details = "Hotspot state shifted from ${prev.label} to ${curr.label}.",
          )
        )
      }
    }
  }

  private suspend fun emitAlert(
    sessionId: String,
    type: EventType,
    severity: AlertSeverity,
    title: String,
    message: String,
  ) {
    val now = System.currentTimeMillis()
    sessionRepository.insertEvent(
      SessionEventEntity(
        sessionId = sessionId,
        timestamp = now,
        eventType = type.name,
        severity = severity.name,
        title = title,
        details = message,
      )
    )
    val banner = LiveAlertBanner(
      type = type,
      severity = severity,
      title = title,
      message = message,
      timestamp = now,
    )
    _liveAlerts.update { (listOf(banner) + it).take(5) }
    notificationManager.postQualityAlert(title, message, severity)
  }

  private fun startForegroundServiceSafe(action: String) {
    runCatching {
      val intent = Intent(context, MonitoringForegroundService::class.java).apply {
        this.action = action
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }
  }

  private fun stopForegroundServiceSafe() {
    runCatching {
      val intent = Intent(context, MonitoringForegroundService::class.java).apply {
        action = MonitoringForegroundService.ACTION_STOP
      }
      context.startService(intent)
    }
  }
}

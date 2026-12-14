package io.github.thepoo7an.cellguard.core.monitoring

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import io.github.thepoo7an.cellguard.core.notifications.CellGuardNotificationManager
import io.github.thepoo7an.cellguard.data.local.NetworkSampleEntity
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.data.local.SignalSampleEntity
import io.github.thepoo7an.cellguard.data.repository.SessionRepository
import io.github.thepoo7an.cellguard.data.repository.SettingsRepository
import io.github.thepoo7an.cellguard.domain.analyzer.SessionDurationCalculator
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
  companion object {
    private const val QUALITY_ALERT_COOLDOWN_MS = 2 * 60_000L
    private const val NETWORK_ALERT_COOLDOWN_MS = 30_000L
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val sessionMutex = Mutex()
  private val bufferFlushMutex = Mutex()
  private val initializationComplete = CompletableDeferred<Unit>()
  private val alertRateLimiter = AlertRateLimiter()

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
  @Volatile private var appInForeground = false
  private var lastCellChangeTimestampMs = 0L

  init {
    setupPlatformEventListeners()
    scope.launch {
      try {
        _selectedProfile.value = settingsRepository.getLastSelectedProfile()
        val settings = settingsRepository.getCurrentSettings()
        sessionRepository.pruneOldSessions(settings.retentionDays)
        restoreOpenSessionIfNeeded()
      } finally {
        initializationComplete.complete(Unit)
      }
    }
  }

  fun startPassiveTelemetry() {
    cellularMonitor.start()
    networkMonitor.start()
    hotspotMonitor.refresh()
  }

  fun onAppForegrounded() {
    appInForeground = true
    startPassiveTelemetry()
  }

  fun onAppBackgrounded() {
    appInForeground = false
    stopPassiveTelemetryIfIdle()
  }

  fun stopPassiveTelemetryIfIdle() {
    if (_activeSession.value?.status != SessionStatus.ACTIVE.name) {
      cellularMonitor.stop()
      networkMonitor.stop()
    }
  }

  /** Re-attaches monitoring after Android recreates the sticky foreground service/process. */
  fun onForegroundServiceStarted() {
    scope.launch {
      initializationComplete.await()
      val active = _activeSession.value
      if (active == null) {
        stopForegroundServiceSafe()
        return@launch
      }
      if (active.status == SessionStatus.ACTIVE.name) {
        startPassiveTelemetry()
        if (samplingJob?.isActive != true) startLoops()
      } else if (active.status == SessionStatus.PAUSED.name) {
        notificationManager.updateMonitoringNotification(
          profileLabel = profileTitle(active.profile),
          statusLine = "Session paused",
          isPaused = true,
        )
      }
    }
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
      initializationComplete.await()
      sessionMutex.withLock {
        val existing = _activeSession.value
        if (existing != null) return@withLock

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
        lastCellChangeTimestampMs = 0L
        alertRateLimiter.reset()

        startLoops()
        startForegroundServiceSafe(MonitoringForegroundService.ACTION_START)
      }
    }
  }

  fun pauseSession(reason: String = "Paused by user") {
    scope.launch {
      initializationComplete.await()
      sessionMutex.withLock {
        val current = _activeSession.value ?: return@withLock
        if (current.status != SessionStatus.ACTIVE.name) return@withLock
        samplingJob?.cancelAndJoin()
        timerJob?.cancelAndJoin()
        flushBuffers()

        val updated = current.copy(
          status = SessionStatus.PAUSED.name,
          endBatteryPercent = networkMonitor.snapshot.value.batteryPercent ?: current.endBatteryPercent,
        )
        sessionRepository.updateSessionWithEvent(
          session = updated,
          event = SessionEventEntity(
            sessionId = updated.id,
            timestamp = System.currentTimeMillis(),
            eventType = EventType.SESSION_PAUSED.name,
            severity = AlertSeverity.INFO.name,
            title = "Session Paused",
            details = reason,
          ),
        )
        _activeSession.value = updated
        notificationManager.updateMonitoringNotification(
          profileLabel = profileTitle(updated.profile),
          statusLine = reason,
          isPaused = true,
        )
        if (!appInForeground) stopPassiveTelemetryIfIdle()
      }
    }
  }

  fun resumeSession() {
    scope.launch {
      initializationComplete.await()
      sessionMutex.withLock {
        val current = _activeSession.value ?: return@withLock
        if (current.status != SessionStatus.PAUSED.name) return@withLock
        val resumedAt = System.currentTimeMillis()
        val resumed = current.copy(status = SessionStatus.ACTIVE.name)
        sessionRepository.updateSessionWithEvent(
          session = resumed,
          event = SessionEventEntity(
            sessionId = resumed.id,
            timestamp = resumedAt,
            eventType = EventType.SESSION_RESUMED.name,
            severity = AlertSeverity.INFO.name,
            title = "Session Resumed",
            details = "Monitoring resumed",
          ),
        )
        _activeSession.value = resumed
        lastCellChangeTimestampMs = 0L
        startPassiveTelemetry()
        startLoops()
        startForegroundServiceSafe(MonitoringForegroundService.ACTION_START)
      }
    }
  }

  fun stopSession(reason: String = "Stopped by user") {
    scope.launch { stopSessionAndAwait(reason) }
  }

  suspend fun stopSessionAndAwait(
    reason: String,
    stopServiceWhenDone: Boolean = true,
  ) {
    initializationComplete.await()
    sessionMutex.withLock {
      val current = _activeSession.value ?: return@withLock
      samplingJob?.cancelAndJoin()
      timerJob?.cancelAndJoin()
      flushBuffers()

      val now = System.currentTimeMillis()
      val completed = current.copy(
        endedAt = now,
        status = SessionStatus.COMPLETED.name,
        endBatteryPercent = networkMonitor.snapshot.value.batteryPercent ?: current.endBatteryPercent,
      )
      sessionRepository.updateSessionWithEvent(
        session = completed,
        event = SessionEventEntity(
          sessionId = completed.id,
          timestamp = now,
          eventType = EventType.SESSION_STOPPED.name,
          severity = AlertSeverity.INFO.name,
          title = "Session Completed",
          details = reason,
        ),
      )
      _activeSession.value = null
      _elapsedSeconds.value = 0L
      val retentionDays = settingsRepository.getCurrentSettings().retentionDays
      sessionRepository.pruneOldSessions(retentionDays)
      if (stopServiceWhenDone) stopForegroundServiceSafe()
      if (!appInForeground) stopPassiveTelemetryIfIdle()
    }
  }

  suspend fun recordManualProbeResult(result: StabilityProbeResult) {
    _lastProbeResult.value = result
    result.medianLatencyMs?.let { lat ->
      _liveLatencyHistory.update { (it + lat).takeLast(30) }
    }
    val net = networkMonitor.snapshot.value
    val updatedSession = sessionMutex.withLock {
      val session = _activeSession.value ?: return@withLock null
      val updated = session.copy(
        monitoringDataBytes = session.monitoringDataBytes + result.bytesTransferred,
        endBatteryPercent = net.batteryPercent ?: session.endBatteryPercent,
      )
      val sample = NetworkSampleEntity(
        sessionId = updated.id,
        timestamp = result.timestamp,
        internetValidated = net.internetValidated,
        transportType = net.transportType,
        latencyMs = result.medianLatencyMs,
        jitterMs = result.jitterMs,
        probeFailurePercent = result.probeFailurePercent,
        probeTarget = result.targetUrl,
        deviceTempC = net.batteryTempC,
      )
      sessionRepository.updateSessionAndInsertNetworkSample(updated, sample)
      _activeSession.value = updated
      updated
    } ?: return

    evaluateQualityAlerts(updatedSession.id, result, net)
  }

  suspend fun recordDownloadTestSample(avgMbps: Double, bytesTransferred: Long, targetUrl: String) {
    val net = networkMonitor.snapshot.value
    sessionMutex.withLock {
      val session = _activeSession.value ?: return@withLock
      val updated = session.copy(
        monitoringDataBytes = session.monitoringDataBytes + bytesTransferred,
        endBatteryPercent = net.batteryPercent ?: session.endBatteryPercent,
      )
      val sample = NetworkSampleEntity(
        sessionId = updated.id,
        timestamp = System.currentTimeMillis(),
        internetValidated = net.internetValidated,
        transportType = net.transportType,
        downloadMbps = avgMbps,
        probeTarget = targetUrl,
        deviceTempC = net.batteryTempC,
      )
      sessionRepository.updateSessionAndInsertNetworkSample(updated, sample)
      _activeSession.value = updated
    }
  }

  private suspend fun restoreOpenSessionIfNeeded() {
    val open = sessionRepository.getOpenSession() ?: return
    val now = System.currentTimeMillis()
    if (open.status == SessionStatus.ACTIVE.name) {
      val settings = settingsRepository.getCurrentSettings()
      val profile = runCatching { MonitoringProfile.valueOf(open.profile) }
        .getOrDefault(MonitoringProfile.DOWNLOAD)
      val lastEvidenceAt = sessionRepository.getLatestNetworkSampleTimestamp(open.id)
        ?: open.startedAt
      if (
        SessionContinuityPolicy.isStale(
          nowMs = now,
          lastEvidenceAtMs = lastEvidenceAt,
          intervalSec = settings.intervalFor(profile),
        )
      ) {
        val interrupted = open.copy(
          endedAt = lastEvidenceAt.coerceAtLeast(open.startedAt),
          status = SessionStatus.INTERRUPTED.name,
        )
        sessionRepository.updateSessionWithEvent(
          session = interrupted,
          event = SessionEventEntity(
            sessionId = open.id,
            timestamp = lastEvidenceAt.coerceAtLeast(open.startedAt),
            eventType = EventType.SESSION_INTERRUPTED.name,
            severity = AlertSeverity.WARNING.name,
            title = "Session Interrupted",
            details = "Monitoring did not resume within the continuity window; the report ends at the last recorded network sample.",
          ),
        )
        return
      }
    }

    _activeSession.value = open
    var events = sessionRepository.getSessionEventsAsc(open.id)
    val lastPauseTransition = events.lastOrNull {
      it.eventType == EventType.SESSION_PAUSED.name ||
        it.eventType == EventType.SESSION_RESUMED.name
    }
    if (
      open.status == SessionStatus.ACTIVE.name &&
      lastPauseTransition?.eventType == EventType.SESSION_PAUSED.name
    ) {
      val inferredResume = SessionEventEntity(
        sessionId = open.id,
        timestamp = now,
        eventType = EventType.SESSION_RESUMED.name,
        severity = AlertSeverity.INFO.name,
        title = "Session Reattached",
        details = "Monitoring resumed after process restoration",
      )
      sessionRepository.insertEvent(inferredResume)
      events = events + inferredResume
    }
    _elapsedSeconds.value = SessionDurationCalculator.activeDurationMs(
      startedAt = open.startedAt,
      endedAt = now,
      events = events,
    ) / 1000L
    if (open.status == SessionStatus.ACTIVE.name) {
      startPassiveTelemetry()
      startLoops()
      startForegroundServiceSafe(MonitoringForegroundService.ACTION_START)
    }
  }

  private fun startLoops() {
    timerJob?.cancel()
    timerJob = scope.launch {
      var accumulatedMs = _elapsedSeconds.value * 1000L
      var lastTickMs = SystemClock.elapsedRealtime()
      while (isActive) {
        val active = _activeSession.value
        if (active == null || active.status != SessionStatus.ACTIVE.name) break
        val nowTickMs = SystemClock.elapsedRealtime()
        accumulatedMs += (nowTickMs - lastTickMs).coerceAtLeast(0L)
        lastTickMs = nowTickMs
        _elapsedSeconds.value = accumulatedMs / 1000L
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
            probeFailurePercent = 100.0,
            bytesTransferred = 0L,
            attempts = emptyList(),
          )
        }
        _lastProbeResult.value = probeResult
        probeResult.medianLatencyMs?.let { lat ->
          _liveLatencyHistory.update { (it + lat).takeLast(30) }
        }

        val now = System.currentTimeMillis()
        var shouldFlush = false
        val updatedSession = sessionMutex.withLock {
          val latest = _activeSession.value
          if (latest == null || latest.id != currentSession.id || latest.status != SessionStatus.ACTIVE.name) {
            return@withLock null
          }

          val signalEntity = SignalSampleEntity(
            sessionId = latest.id,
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
            sessionId = latest.id,
            timestamp = now,
            internetValidated = net.internetValidated,
            transportType = net.transportType,
            latencyMs = probeResult.medianLatencyMs,
            jitterMs = probeResult.jitterMs,
            probeFailurePercent = probeResult.probeFailurePercent,
            probeTarget = probeResult.targetUrl,
            deviceTempC = net.batteryTempC,
          )
          synchronized(bufferLock) {
            signalBuffer.add(signalEntity)
            networkBuffer.add(networkEntity)
            shouldFlush = signalBuffer.size >= 3
          }

          val updated = latest.copy(
            operatorName = cell.operatorName ?: latest.operatorName,
            networkType = cell.networkType,
            hotspotMode = hotspot.state.name,
            monitoringDataBytes = latest.monitoringDataBytes + probeResult.bytesTransferred,
            endBatteryPercent = net.batteryPercent ?: latest.endBatteryPercent,
          )
          _activeSession.value = updated
          sessionRepository.updateSession(updated)
          updated
        } ?: break

        if (shouldFlush) flushBuffers()
        evaluateQualityAlerts(updatedSession.id, probeResult, net)

        val rsrpText = cell.rsrp?.let { "${it} dBm" } ?: cell.freshness.label
        val latText = probeResult.medianLatencyMs?.let { "HTTPS ${it.toInt()} ms" }
          ?: "Probe fail ${probeResult.probeFailurePercent.toInt()}%"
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
    bufferFlushMutex.withLock {
      val sigToSave: List<SignalSampleEntity>
      val netToSave: List<NetworkSampleEntity>
      synchronized(bufferLock) {
        sigToSave = signalBuffer.toList()
        netToSave = networkBuffer.toList()
      }
      sessionRepository.insertTelemetrySamplesBatch(sigToSave, netToSave)
      synchronized(bufferLock) {
        repeat(minOf(sigToSave.size, signalBuffer.size)) { signalBuffer.removeAt(0) }
        repeat(minOf(netToSave.size, networkBuffer.size)) { networkBuffer.removeAt(0) }
      }
    }
  }

  private suspend fun evaluateQualityAlerts(
    sessionId: String,
    probe: StabilityProbeResult,
    net: NetworkSnapshot,
  ) {
    val settings = settingsRepository.getCurrentSettings()
    if (!settings.qualityAlertsEnabled) return

    val now = System.currentTimeMillis()
    val cooldownNow = SystemClock.elapsedRealtime()
    val recentCellHandover = (now - lastCellChangeTimestampMs) in 0..45_000L

    val hasHighFailure = probe.probeFailurePercent >= settings.probeFailureAlertThresholdPct
    if (
      !net.isConnected &&
      alertRateLimiter.shouldEmit("network_lost", cooldownNow, NETWORK_ALERT_COOLDOWN_MS)
    ) {
      emitAlert(
        sessionId = sessionId,
        type = EventType.NETWORK_LOST,
        severity = AlertSeverity.CRITICAL,
        title = "No Active Network Route",
        message = "Android reported no active network transport during this monitoring check.",
      )
    } else if (
      net.isConnected &&
      !net.internetValidated &&
      alertRateLimiter.shouldEmit("internet_unvalidated", cooldownNow, NETWORK_ALERT_COOLDOWN_MS)
    ) {
      emitAlert(
        sessionId = sessionId,
        type = EventType.INTERNET_UNVALIDATED,
        severity = AlertSeverity.CRITICAL,
        title = "Internet Route Not Validated",
        message = "Android reports an active ${net.transportType} transport without validated internet access.",
      )
    } else if (net.isConnected && net.internetValidated && hasHighFailure) {
      if (alertRateLimiter.shouldEmit("probe_failure", cooldownNow, QUALITY_ALERT_COOLDOWN_MS)) {
        val msg = if (recentCellHandover) {
          "HTTPS probe failure reached ${"%.0f".format(probe.probeFailurePercent)}% after a Cell ID handover."
        } else {
          "HTTPS probe failure reached ${"%.0f".format(probe.probeFailurePercent)}% (${probe.successfulProbes}/${probe.totalProbes} succeeded). This is not ICMP packet loss."
        }
        emitAlert(
          sessionId = sessionId,
          type = EventType.QUALITY_ALERT,
          severity = if (probe.probeFailurePercent >= 25.0) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
          title = "HTTPS Probe Failures",
          message = msg,
        )
      }
    } else if (
      net.internetValidated &&
      probe.medianLatencyMs != null &&
      probe.medianLatencyMs >= settings.latencyAlertThresholdMs &&
      alertRateLimiter.shouldEmit("response_latency", cooldownNow, QUALITY_ALERT_COOLDOWN_MS)
    ) {
      val msg = if (recentCellHandover) {
        "HTTPS response time rose to ${probe.medianLatencyMs.toInt()} ms after a Cell ID change."
      } else {
        "Median HTTPS response ${probe.medianLatencyMs.toInt()} ms exceeded the ${settings.latencyAlertThresholdMs} ms threshold."
      }
      emitAlert(
        sessionId = sessionId,
        type = EventType.QUALITY_ALERT,
        severity = AlertSeverity.WARNING,
        title = "Slow HTTPS Response",
        message = msg,
      )
    }

    val temp = net.batteryTempC
    if (
      temp != null &&
      temp >= settings.highTempThresholdC &&
      alertRateLimiter.shouldEmit("high_temperature", cooldownNow, QUALITY_ALERT_COOLDOWN_MS)
    ) {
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
        val session = _activeSession.value?.takeIf { it.status == SessionStatus.ACTIVE.name }
        val detail = "Cell ID changed: ${previousCellId ?: "Unknown"} -> ${newSnapshot.cellId ?: "Unknown"} (PCI ${newSnapshot.pci ?: "--"}, RSRP ${newSnapshot.rsrp ?: "--"} dBm)"
        if (session != null) {
          sessionRepository.insertEvent(
            SessionEventEntity(
              sessionId = session.id,
              timestamp = now,
              eventType = EventType.CELL_CHANGED.name,
              severity = AlertSeverity.WARNING.name,
              title = "Serving Cell Change",
              details = detail,
            )
          )
        }
        if (
          settings.cellChangeAlertEnabled &&
          alertRateLimiter.shouldEmit("cell_change", SystemClock.elapsedRealtime(), NETWORK_ALERT_COOLDOWN_MS)
        ) {
          val banner = LiveAlertBanner(
            type = EventType.CELL_CHANGED,
            severity = AlertSeverity.WARNING,
            title = "Serving Cell Changed",
            message = detail,
          )
          _liveAlerts.update { (listOf(banner) + it).take(5) }
          if (session != null) {
            notificationManager.postQualityAlert("Serving Cell Changed", detail, AlertSeverity.WARNING)
          }
        }
      }
    }

    networkMonitor.setOnNetworkTransitionListener { previous, current ->
      scope.launch {
        val session = _activeSession.value
          ?.takeIf { it.status == SessionStatus.ACTIVE.name }
          ?: return@launch
        val now = System.currentTimeMillis()
        if (
          previous.isConnected &&
          current.isConnected &&
          previous.transportType != current.transportType
        ) {
          sessionRepository.insertEvent(
            SessionEventEntity(
              sessionId = session.id,
              timestamp = now,
              eventType = EventType.NETWORK_ROUTE_CHANGED.name,
              severity = AlertSeverity.INFO.name,
              title = "Active Route Changed",
              details = "Android's default route changed from ${previous.transportType} to ${current.transportType}.",
            )
          )
        }
        when {
          previous.isConnected && !current.isConnected -> {
            if (alertRateLimiter.shouldEmit("network_lost", SystemClock.elapsedRealtime(), NETWORK_ALERT_COOLDOWN_MS)) {
              emitAlert(
                sessionId = session.id,
                type = EventType.NETWORK_LOST,
                severity = AlertSeverity.CRITICAL,
                title = "Network Transport Lost",
                message = "Phone lost cellular/network transport (${previous.transportType} -> None).",
              )
            }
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
            if (alertRateLimiter.shouldEmit("internet_unvalidated", SystemClock.elapsedRealtime(), NETWORK_ALERT_COOLDOWN_MS)) {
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
    }

    hotspotMonitor.setOnStateChangedListener { prev, curr ->
      scope.launch {
        val session = _activeSession.value
          ?.takeIf { it.status == SessionStatus.ACTIVE.name }
          ?: return@launch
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

  private fun profileTitle(storedProfile: String): String =
    runCatching { MonitoringProfile.valueOf(storedProfile).title }.getOrDefault(storedProfile)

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
      context.stopService(Intent(context, MonitoringForegroundService::class.java))
    }
  }
}

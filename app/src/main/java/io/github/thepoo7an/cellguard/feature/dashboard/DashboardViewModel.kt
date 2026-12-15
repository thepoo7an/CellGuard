package io.github.thepoo7an.cellguard.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.thepoo7an.cellguard.AppContainer
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotSnapshot
import io.github.thepoo7an.cellguard.domain.model.LiveAlertBanner
import io.github.thepoo7an.cellguard.domain.model.ModemModeState
import io.github.thepoo7an.cellguard.domain.model.MonitoringProfile
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import io.github.thepoo7an.cellguard.domain.model.OptimizationAdvice
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
  val cellular: CellularSnapshot = CellularSnapshot(),
  val network: NetworkSnapshot = NetworkSnapshot(),
  val hotspot: HotspotSnapshot = HotspotSnapshot(),
  val activeSession: SessionEntity? = null,
  val selectedProfile: MonitoringProfile = MonitoringProfile.DOWNLOAD,
  val elapsedSeconds: Long = 0L,
  val lastProbe: StabilityProbeResult? = null,
  val liveAlerts: List<LiveAlertBanner> = emptyList(),
  val liveLatencyHistory: List<Double> = emptyList(),
  val optimizationAdvice: List<OptimizationAdvice> = emptyList(),
  val isQuickProbing: Boolean = false,
  val modemMode: ModemModeState = ModemModeState(),
)

class DashboardViewModel(private val container: AppContainer) : ViewModel() {
  private val _isQuickProbing = MutableStateFlow(false)

  private val baseTelemetryFlow = combine(
    container.cellularMonitor.snapshot,
    container.networkMonitor.snapshot,
    container.hotspotMonitor.snapshot,
    container.sessionCoordinator.activeSession,
    container.sessionCoordinator.selectedProfile,
  ) { cell, net, hotspot, session, profile ->
    DashboardUiState(
      cellular = cell,
      network = net,
      hotspot = hotspot,
      activeSession = session,
      selectedProfile = profile,
    )
  }

  private val telemetryFlow = combine(
    baseTelemetryFlow,
    container.modemModeController.state,
  ) { base, modemMode ->
    base.copy(modemMode = modemMode)
  }

  private val metricsFlow = combine(
    container.sessionCoordinator.elapsedSeconds,
    container.sessionCoordinator.lastProbeResult,
    container.sessionCoordinator.liveAlerts,
    container.sessionCoordinator.liveLatencyHistory,
    _isQuickProbing,
  ) { elapsed, probe, alerts, history, probing ->
    MetricsBundle(elapsed, probe, alerts, history, probing)
  }

  val uiState: StateFlow<DashboardUiState> = combine(telemetryFlow, metricsFlow) { base, m ->
    base.copy(
      elapsedSeconds = m.elapsed,
      lastProbe = m.probe,
      liveAlerts = m.alerts,
      liveLatencyHistory = m.history,
      optimizationAdvice = container.connectionAdvisor.buildAdvice(
        cellular = base.cellular,
        network = base.network,
        hotspot = base.hotspot,
        probe = m.probe,
      ),
      isQuickProbing = m.probing,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = DashboardUiState(),
  )

  private data class MetricsBundle(
    val elapsed: Long,
    val probe: StabilityProbeResult?,
    val alerts: List<LiveAlertBanner>,
    val history: List<Double>,
    val probing: Boolean,
  )

  fun onResumeTelemetry() {
    container.sessionCoordinator.onAppForegrounded()
    container.modemModeController.refresh()
  }

  fun onAppBackgrounded() {
    container.sessionCoordinator.onAppBackgrounded()
  }

  fun selectProfile(profile: MonitoringProfile) {
    container.sessionCoordinator.selectProfile(profile)
  }

  fun startSession() {
    container.sessionCoordinator.startSession()
  }

  fun pauseSession() {
    container.sessionCoordinator.pauseSession()
  }

  fun resumeSession() {
    container.sessionCoordinator.resumeSession()
  }

  fun stopSession() {
    container.sessionCoordinator.stopSession()
  }

  fun dismissAlert(id: Long) {
    container.sessionCoordinator.dismissAlert(id)
  }

  fun refreshHotspotAndNetwork() {
    container.cellularMonitor.refreshCellInfo(force = true)
    container.modemModeController.refresh()
  }

  fun prepareModemMode() = container.modemModeController.prepareAndCreateHotspotIntent()

  fun stopModemMode() = container.modemModeController.stopAndCreateHotspotIntent()

  fun createAccessibilitySettingsIntent() =
    container.modemModeController.createAccessibilitySettingsIntent()

  fun runQuickProbe() {
    if (_isQuickProbing.value) return
    viewModelScope.launch {
      _isQuickProbing.value = true
      try {
        val settings = container.settingsRepository.getCurrentSettings()
        val result = container.probeRunner.runStabilityTest(
          targetUrl = settings.probeUrl,
          probeCount = 5,
          spacingMs = 150L,
        )
        container.sessionCoordinator.recordManualProbeResult(result)
      } finally {
        _isQuickProbing.value = false
      }
    }
  }

  fun createHotspotSettingsIntent() = container.hotspotMonitor.createHotspotSettingsIntent()

  fun createMobileNetworkSettingsIntent() = container.cellularMonitor.createMobileNetworkSettingsIntent()

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          DashboardViewModel(container) as T
      }
  }
}

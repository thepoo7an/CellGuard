package io.github.thepoo7an.cellguard.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.thepoo7an.cellguard.AppContainer
import io.github.thepoo7an.cellguard.domain.model.AppSettings
import io.github.thepoo7an.cellguard.domain.model.MonitoringProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
  val settings: AppSettings = AppSettings(),
  val totalSignalSamples: Int = 0,
  val totalNetworkSamples: Int = 0,
  val feedbackMessage: String? = null,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
  private val _feedback = MutableStateFlow<String?>(null)

  val uiState: StateFlow<SettingsUiState> = combine(
    container.settingsRepository.settingsFlow,
    container.sessionRepository.totalSignalSampleCount,
    container.sessionRepository.totalNetworkSampleCount,
    _feedback,
  ) { settings, sigCount, netCount, msg ->
    SettingsUiState(
      settings = settings,
      totalSignalSamples = sigCount,
      totalNetworkSamples = netCount,
      feedbackMessage = msg,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = SettingsUiState(),
  )

  fun setDefaultProfile(profile: MonitoringProfile) {
    viewModelScope.launch {
      container.settingsRepository.updateSettings { it.copy(defaultProfile = profile) }
    }
  }

  fun setDownloadInterval(sec: Int) {
    viewModelScope.launch {
      container.settingsRepository.updateSettings { it.copy(downloadIntervalSec = sec) }
    }
  }

  fun saveEndpoints(probeUrl: String, downloadUrl: String) {
    if (!container.settingsRepository.isValidHttpsUrl(probeUrl)) {
      _feedback.value = "Probe URL must be a valid https:// address"
      return
    }
    if (!container.settingsRepository.isValidHttpsUrl(downloadUrl)) {
      _feedback.value = "Download URL must be a valid https:// address"
      return
    }
    viewModelScope.launch {
      container.settingsRepository.updateSettings {
        it.copy(probeUrl = probeUrl.trim(), downloadUrl = downloadUrl.trim())
      }
      _feedback.value = "Endpoints saved locally"
    }
  }

  fun toggleCellChangeAlerts(enabled: Boolean) {
    viewModelScope.launch {
      container.settingsRepository.updateSettings { it.copy(cellChangeAlertEnabled = enabled) }
    }
  }

  fun toggleQualityAlerts(enabled: Boolean) {
    viewModelScope.launch {
      container.settingsRepository.updateSettings { it.copy(qualityAlertsEnabled = enabled) }
    }
  }

  fun updateAlertThresholds(latencyMs: Int, failurePct: Int, tempC: Double) {
    viewModelScope.launch {
      container.settingsRepository.updateSettings {
        it.copy(
          latencyAlertThresholdMs = latencyMs,
          probeFailureAlertThresholdPct = failurePct,
          highTempThresholdC = tempC,
        )
      }
    }
  }

  fun setRetentionDays(days: Int) {
    viewModelScope.launch {
      container.settingsRepository.updateSettings { it.copy(retentionDays = days) }
    }
  }

  fun pruneOldSessions() {
    viewModelScope.launch {
      val days = container.settingsRepository.getCurrentSettings().retentionDays
      val removed = container.sessionRepository.pruneOldSessions(days)
      _feedback.value = "Pruned $removed sessions older than $days days"
    }
  }

  fun clearCompletedSessions() {
    viewModelScope.launch {
      val removed = container.sessionRepository.clearCompletedSessions()
      _feedback.value = "Cleared $removed completed sessions"
    }
  }

  fun clearFeedback() {
    _feedback.update { null }
  }

  fun createHotspotSettingsIntent() = container.hotspotMonitor.createHotspotSettingsIntent()

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          SettingsViewModel(container) as T
      }
  }
}

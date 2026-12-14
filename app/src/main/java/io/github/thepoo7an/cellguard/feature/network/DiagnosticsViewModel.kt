package io.github.thepoo7an.cellguard.feature.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.thepoo7an.cellguard.AppContainer
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.domain.model.AppSettings
import io.github.thepoo7an.cellguard.domain.model.DownloadTestProgress
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import io.github.thepoo7an.cellguard.domain.model.ProbeAttempt
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DiagnosticTab {
  STABILITY_PROBE,
  DOWNLOAD_SIMULATOR,
}

data class DiagnosticsUiState(
  val selectedTab: DiagnosticTab = DiagnosticTab.STABILITY_PROBE,
  val network: NetworkSnapshot = NetworkSnapshot(),
  val settings: AppSettings = AppSettings(),
  val probeCount: Int = 8,
  val selectedProbeUrl: String = AppSettings().probeUrl,
  val isProbeRunning: Boolean = false,
  val liveAttempts: List<ProbeAttempt> = emptyList(),
  val latestProbeResult: StabilityProbeResult? = null,
  val selectedDownloadSizeMb: Int = 25,
  val selectedDownloadUrl: String = AppSettings().downloadUrl,
  val showDownloadConfirmDialog: Boolean = false,
  val downloadProgress: DownloadTestProgress = DownloadTestProgress(),
  val recentEvents: List<SessionEventEntity> = emptyList(),
)

class DiagnosticsViewModel(private val container: AppContainer) : ViewModel() {
  private val _localState = MutableStateFlow(DiagnosticsUiState())
  private var probeJob: Job? = null
  private var downloadJob: Job? = null

  init {
    viewModelScope.launch {
      val settings = container.settingsRepository.getCurrentSettings()
      _localState.update {
        it.copy(
          selectedProbeUrl = settings.probeUrl,
          selectedDownloadUrl = settings.downloadUrl,
          selectedDownloadSizeMb = settings.defaultDownloadSizeMb,
        )
      }
    }
  }

  val uiState: StateFlow<DiagnosticsUiState> = combine(
    _localState,
    container.networkMonitor.snapshot,
    container.settingsRepository.settingsFlow,
    container.sessionRepository.recentEvents,
  ) { local, net, settings, events ->
    local.copy(
      network = net,
      settings = settings,
      recentEvents = events.take(12),
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = DiagnosticsUiState(),
  )

  fun selectTab(tab: DiagnosticTab) {
    _localState.update { it.copy(selectedTab = tab) }
  }

  fun selectProbeCount(count: Int) {
    _localState.update { it.copy(probeCount = count) }
  }

  fun selectProbeUrl(url: String) {
    _localState.update { it.copy(selectedProbeUrl = url) }
  }

  fun selectDownloadSizeMb(sizeMb: Int) {
    _localState.update { it.copy(selectedDownloadSizeMb = sizeMb) }
  }

  fun selectDownloadUrl(url: String) {
    _localState.update { it.copy(selectedDownloadUrl = url) }
  }

  fun runStabilityProbe() {
    if (_localState.value.isProbeRunning) return
    val target = _localState.value.selectedProbeUrl
    val count = _localState.value.probeCount
    val previousJob = probeJob

    probeJob = viewModelScope.launch {
      previousJob?.cancelAndJoin()
      _localState.update {
        it.copy(isProbeRunning = true, liveAttempts = emptyList())
      }
      try {
        val result = container.probeRunner.runStabilityTest(
          targetUrl = target,
          probeCount = count,
          spacingMs = 200L,
          onAttemptComplete = { attempt ->
            _localState.update { st -> st.copy(liveAttempts = st.liveAttempts + attempt) }
          },
        )
        _localState.update {
          it.copy(
            isProbeRunning = false,
            latestProbeResult = result,
            liveAttempts = result.attempts,
          )
        }
        container.sessionCoordinator.recordManualProbeResult(result)
      } finally {
        _localState.update { it.copy(isProbeRunning = false) }
      }
    }
  }

  fun cancelStabilityProbe() {
    probeJob?.cancel()
    _localState.update { it.copy(isProbeRunning = false) }
  }

  fun requestDownloadConfirmation() {
    if (_localState.value.downloadProgress.isRunning) return
    _localState.update { it.copy(showDownloadConfirmDialog = true) }
  }

  fun dismissDownloadConfirmation() {
    _localState.update { it.copy(showDownloadConfirmDialog = false) }
  }

  fun startConfirmedDownloadTest() {
    val state = _localState.value
    val previousJob = downloadJob
    _localState.update { it.copy(showDownloadConfirmDialog = false) }
    downloadJob = viewModelScope.launch {
      previousJob?.cancelAndJoin()
      try {
        val finalResult = container.probeRunner.runDownloadSimulation(
          baseUrl = state.selectedDownloadUrl,
          targetSizeMb = state.selectedDownloadSizeMb,
          cellularSnapshotProvider = { container.cellularMonitor.snapshot.value },
          onProgress = { progress ->
            _localState.update { it.copy(downloadProgress = progress) }
          },
        )
        if (finalResult.downloadedBytes > 0) {
          container.sessionCoordinator.recordDownloadTestSample(
            avgMbps = finalResult.avgMbps,
            bytesTransferred = finalResult.downloadedBytes,
            targetUrl = finalResult.targetUrl,
          )
        }
      } catch (cancelled: CancellationException) {
        val partial = _localState.value.downloadProgress
        if (partial.downloadedBytes > 0) {
          withContext(NonCancellable) {
            container.sessionCoordinator.recordDownloadTestSample(
              avgMbps = partial.avgMbps,
              bytesTransferred = partial.downloadedBytes,
              targetUrl = partial.targetUrl,
            )
          }
        }
        throw cancelled
      }
    }
  }

  fun cancelDownloadTest() {
    downloadJob?.cancel()
    _localState.update {
      it.copy(
        downloadProgress = it.downloadProgress.copy(
          isRunning = false,
          errorMessage = "Download simulation cancelled by user",
        )
      )
    }
  }

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          DiagnosticsViewModel(container) as T
      }
  }
}

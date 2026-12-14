package io.github.thepoo7an.cellguard.feature.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.thepoo7an.cellguard.AppContainer
import io.github.thepoo7an.cellguard.data.local.NetworkSampleEntity
import io.github.thepoo7an.cellguard.data.local.SessionEntity
import io.github.thepoo7an.cellguard.data.local.SessionEventEntity
import io.github.thepoo7an.cellguard.data.local.SignalSampleEntity
import io.github.thepoo7an.cellguard.domain.model.SessionReportSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SessionReportUiState(
  val session: SessionEntity? = null,
  val summary: SessionReportSummary? = null,
  val signalSamples: List<SignalSampleEntity> = emptyList(),
  val networkSamples: List<NetworkSampleEntity> = emptyList(),
  val events: List<SessionEventEntity> = emptyList(),
  val isLoading: Boolean = true,
)

class SessionsViewModel(private val container: AppContainer) : ViewModel() {
  val sessions: StateFlow<List<SessionEntity>> = container.sessionRepository.allSessions
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  fun observeReport(sessionId: String): Flow<SessionReportUiState> {
    return combine(
      container.sessionRepository.observeSession(sessionId),
      container.sessionRepository.observeSignalSamples(sessionId),
      container.sessionRepository.observeNetworkSamples(sessionId),
      container.sessionRepository.observeSessionEvents(sessionId),
    ) { session, signals, networks, events ->
      if (session == null) {
        SessionReportUiState(isLoading = false)
      } else {
        val summary = container.diagnosisEngine.buildSessionReport(
          session = session,
          signalSamples = signals,
          networkSamples = networks,
          events = events,
        )
        SessionReportUiState(
          session = session,
          summary = summary,
          signalSamples = signals,
          networkSamples = networks,
          events = events,
          isLoading = false,
        )
      }
    }
  }

  fun deleteSession(sessionId: String) {
    viewModelScope.launch {
      container.sessionRepository.deleteSession(sessionId)
    }
  }

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          SessionsViewModel(container) as T
      }
  }
}

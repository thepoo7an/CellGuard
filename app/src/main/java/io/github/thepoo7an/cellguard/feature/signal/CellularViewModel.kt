package io.github.thepoo7an.cellguard.feature.signal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.thepoo7an.cellguard.AppContainer
import io.github.thepoo7an.cellguard.domain.model.CellChangeRecord
import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class CellularUiState(
  val snapshot: CellularSnapshot = CellularSnapshot(),
  val rsrpHistory: List<Double> = emptyList(),
  val cellChangeHistory: List<CellChangeRecord> = emptyList(),
)

class CellularViewModel(private val container: AppContainer) : ViewModel() {
  val uiState: StateFlow<CellularUiState> = combine(
    container.cellularMonitor.snapshot,
    container.sessionCoordinator.liveSignalHistory,
    container.cellularMonitor.cellChangeHistory,
  ) { snap, history, changes ->
    CellularUiState(
      snapshot = snap,
      rsrpHistory = history.map { it.toDouble() },
      cellChangeHistory = changes,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = CellularUiState(),
  )

  fun refreshModem() {
    container.cellularMonitor.refreshCellInfo(force = true)
  }

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          CellularViewModel(container) as T
      }
  }
}

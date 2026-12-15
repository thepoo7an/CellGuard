package io.github.thepoo7an.cellguard

import android.app.Application
import io.github.thepoo7an.cellguard.core.monitoring.SessionCoordinator
import io.github.thepoo7an.cellguard.core.notifications.CellGuardNotificationManager
import io.github.thepoo7an.cellguard.data.local.CellGuardDatabase
import io.github.thepoo7an.cellguard.data.repository.SessionRepository
import io.github.thepoo7an.cellguard.data.repository.SettingsRepository
import io.github.thepoo7an.cellguard.domain.analyzer.ConnectionAdvisor
import io.github.thepoo7an.cellguard.domain.analyzer.NetworkDiagnosisEngine
import io.github.thepoo7an.cellguard.platform.connectivity.NetworkMonitor
import io.github.thepoo7an.cellguard.platform.probes.NetworkProbeRunner
import io.github.thepoo7an.cellguard.platform.telephony.CellularMonitor
import io.github.thepoo7an.cellguard.platform.tethering.HotspotMonitor
import io.github.thepoo7an.cellguard.platform.tethering.ModemModeController

class AppContainer(application: Application) {
  val database: CellGuardDatabase = CellGuardDatabase.getInstance(application)
  val settingsRepository: SettingsRepository = SettingsRepository(application, database.settingsDao())
  val sessionRepository: SessionRepository = SessionRepository(
    database = database,
    sessionDao = database.sessionDao(),
    signalSampleDao = database.signalSampleDao(),
    networkSampleDao = database.networkSampleDao(),
    sessionEventDao = database.sessionEventDao(),
  )
  val cellularMonitor: CellularMonitor = CellularMonitor(application)
  val networkMonitor: NetworkMonitor = NetworkMonitor(application)
  val hotspotMonitor: HotspotMonitor = HotspotMonitor(application)
  val modemModeController: ModemModeController = ModemModeController(
    context = application,
    networkMonitor = networkMonitor,
    hotspotMonitor = hotspotMonitor,
  )
  val probeRunner: NetworkProbeRunner = NetworkProbeRunner()
  val diagnosisEngine: NetworkDiagnosisEngine = NetworkDiagnosisEngine()
  val connectionAdvisor: ConnectionAdvisor = ConnectionAdvisor()
  val notificationManager: CellGuardNotificationManager = CellGuardNotificationManager(application)
  val sessionCoordinator: SessionCoordinator = SessionCoordinator(
    context = application,
    sessionRepository = sessionRepository,
    settingsRepository = settingsRepository,
    cellularMonitor = cellularMonitor,
    networkMonitor = networkMonitor,
    hotspotMonitor = hotspotMonitor,
    probeRunner = probeRunner,
    notificationManager = notificationManager,
  )
}

class CellGuardApplication : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    container.notificationManager.ensureChannels()
  }
}

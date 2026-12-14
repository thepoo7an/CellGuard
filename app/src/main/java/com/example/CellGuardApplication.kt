package com.example

import android.app.Application
import com.example.core.monitoring.SessionCoordinator
import com.example.core.notifications.CellGuardNotificationManager
import com.example.data.local.CellGuardDatabase
import com.example.data.repository.SessionRepository
import com.example.data.repository.SettingsRepository
import com.example.domain.analyzer.NetworkDiagnosisEngine
import com.example.platform.connectivity.NetworkMonitor
import com.example.platform.probes.NetworkProbeRunner
import com.example.platform.telephony.CellularMonitor
import com.example.platform.tethering.HotspotMonitor

class AppContainer(application: Application) {
  val database: CellGuardDatabase = CellGuardDatabase.getInstance(application)
  val settingsRepository: SettingsRepository = SettingsRepository(application, database.settingsDao())
  val sessionRepository: SessionRepository = SessionRepository(
    sessionDao = database.sessionDao(),
    signalSampleDao = database.signalSampleDao(),
    networkSampleDao = database.networkSampleDao(),
    sessionEventDao = database.sessionEventDao(),
  )
  val cellularMonitor: CellularMonitor = CellularMonitor(application)
  val networkMonitor: NetworkMonitor = NetworkMonitor(application)
  val hotspotMonitor: HotspotMonitor = HotspotMonitor(application)
  val probeRunner: NetworkProbeRunner = NetworkProbeRunner()
  val diagnosisEngine: NetworkDiagnosisEngine = NetworkDiagnosisEngine()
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

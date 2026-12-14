package io.github.thepoo7an.cellguard.service.monitoring

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import io.github.thepoo7an.cellguard.CellGuardApplication
import io.github.thepoo7an.cellguard.core.notifications.CellGuardNotificationManager

class MonitoringForegroundService : Service() {
  companion object {
    const val ACTION_START = "io.github.thepoo7an.cellguard.action.START"
    const val ACTION_PAUSE = "io.github.thepoo7an.cellguard.action.PAUSE"
    const val ACTION_RESUME = "io.github.thepoo7an.cellguard.action.RESUME"
    const val ACTION_STOP = "io.github.thepoo7an.cellguard.action.STOP"
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as CellGuardApplication
    val coordinator = app.container.sessionCoordinator
    val notifManager = app.container.notificationManager

    when (intent?.action) {
      ACTION_PAUSE -> {
        coordinator.pauseSession("Paused from notification")
        return START_NOT_STICKY
      }
      ACTION_RESUME -> {
        coordinator.resumeSession()
      }
      ACTION_STOP -> {
        coordinator.stopSession("Stopped from monitoring controls")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
      }
      else -> {
        val active = coordinator.activeSession.value
        val profileLabel = active?.profile ?: coordinator.selectedProfile.value.title
        val notification = notifManager.buildMonitoringNotification(
          profileLabel = profileLabel,
          statusLine = "Monitoring cellular & internet stability…",
          isPaused = false,
        )
        runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
              CellGuardNotificationManager.MONITORING_NOTIFICATION_ID,
              notification,
              ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
          } else {
            startForeground(
              CellGuardNotificationManager.MONITORING_NOTIFICATION_ID,
              notification,
            )
          }
        }
      }
    }
    return START_STICKY
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    val app = application as? CellGuardApplication
    app?.container?.sessionCoordinator?.pauseSession(
      "Paused gracefully due to Android background service quota"
    )
    stopForeground(STOP_FOREGROUND_DETACH)
    stopSelf()
  }
}

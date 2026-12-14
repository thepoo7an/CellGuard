package io.github.thepoo7an.cellguard.core.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.thepoo7an.cellguard.MainActivity
import io.github.thepoo7an.cellguard.R
import io.github.thepoo7an.cellguard.domain.model.AlertSeverity
import io.github.thepoo7an.cellguard.service.monitoring.MonitoringForegroundService

class CellGuardNotificationManager(private val context: Context) {
  companion object {
    const val CHANNEL_MONITORING = "cellguard_monitoring"
    const val CHANNEL_ALERTS = "cellguard_alerts"
    const val MONITORING_NOTIFICATION_ID = 1001
    private var nextAlertId = 2000
  }

  private val notificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  fun ensureChannels() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val monitoringChannel = NotificationChannel(
        CHANNEL_MONITORING,
        context.getString(R.string.notification_channel_monitoring_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = context.getString(R.string.notification_channel_monitoring_desc)
        setShowBadge(false)
      }

      val alertChannel = NotificationChannel(
        CHANNEL_ALERTS,
        context.getString(R.string.notification_channel_alerts_name),
        NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        description = context.getString(R.string.notification_channel_alerts_desc)
      }

      notificationManager.createNotificationChannel(monitoringChannel)
      notificationManager.createNotificationChannel(alertChannel)
    }
  }

  fun canPostNotifications(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun buildMonitoringNotification(
    profileLabel: String,
    statusLine: String,
    isPaused: Boolean,
  ): Notification {
    ensureChannels()
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentPending = PendingIntent.getActivity(
      context,
      10,
      openAppIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val stopIntent = Intent(context, MonitoringForegroundService::class.java).apply {
      action = MonitoringForegroundService.ACTION_STOP
    }
    val stopPending = PendingIntent.getService(
      context,
      11,
      stopIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val toggleAction = if (isPaused) {
      MonitoringForegroundService.ACTION_RESUME
    } else {
      MonitoringForegroundService.ACTION_PAUSE
    }
    val toggleIntent = Intent(context, MonitoringForegroundService::class.java).apply {
      action = toggleAction
    }
    val togglePending = PendingIntent.getService(
      context,
      12,
      toggleIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val stateTag = if (isPaused) "PAUSED" else "ACTIVE"
    return NotificationCompat.Builder(context, CHANNEL_MONITORING)
      .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
      .setContentTitle("CellGuard • $profileLabel ($stateTag)")
      .setContentText(statusLine)
      .setOngoing(!isPaused)
      .setOnlyAlertOnce(true)
      .setContentIntent(contentPending)
      .addAction(
        android.R.drawable.ic_media_pause,
        if (isPaused) "Resume" else "Pause",
        togglePending,
      )
      .addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        "Stop",
        stopPending,
      )
      .build()
  }

  fun updateMonitoringNotification(
    profileLabel: String,
    statusLine: String,
    isPaused: Boolean,
  ) {
    if (!canPostNotifications()) return
    notificationManager.notify(
      MONITORING_NOTIFICATION_ID,
      buildMonitoringNotification(profileLabel, statusLine, isPaused),
    )
  }

  fun postQualityAlert(
    title: String,
    message: String,
    severity: AlertSeverity,
  ) {
    if (!canPostNotifications()) return
    ensureChannels()
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pending = PendingIntent.getActivity(
      context,
      20,
      openAppIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val priority = when (severity) {
      AlertSeverity.CRITICAL -> NotificationCompat.PRIORITY_HIGH
      AlertSeverity.WARNING -> NotificationCompat.PRIORITY_DEFAULT
      AlertSeverity.INFO -> NotificationCompat.PRIORITY_LOW
    }

    val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
      .setSmallIcon(android.R.drawable.stat_sys_warning)
      .setContentTitle("CellGuard Alert: $title")
      .setContentText(message)
      .setStyle(NotificationCompat.BigTextStyle().bigText(message))
      .setPriority(priority)
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()

    nextAlertId = if (nextAlertId > 2500) 2000 else nextAlertId + 1
    notificationManager.notify(nextAlertId, notification)
  }
}

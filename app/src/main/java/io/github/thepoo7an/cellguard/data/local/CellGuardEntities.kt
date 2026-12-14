package io.github.thepoo7an.cellguard.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
  @PrimaryKey val id: String,
  val startedAt: Long,
  val endedAt: Long? = null,
  val profile: String,
  val operatorName: String? = null,
  val networkType: String = "Unknown",
  val simSlot: Int? = null,
  val hotspotMode: String = "UNAVAILABLE",
  val status: String = "ACTIVE",
  val monitoringDataBytes: Long = 0L,
  val startBatteryPercent: Int? = null,
  val endBatteryPercent: Int? = null,
  val notes: String? = null,
)

@Entity(
  tableName = "signal_samples",
  foreignKeys = [
    ForeignKey(
      entity = SessionEntity::class,
      parentColumns = ["id"],
      childColumns = ["sessionId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["sessionId"]), Index(value = ["timestamp"])],
)
data class SignalSampleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: String,
  val timestamp: Long,
  val cellId: Long? = null,
  val pci: Int? = null,
  val band: Int? = null,
  val rsrp: Int? = null,
  val rsrq: Int? = null,
  val sinr: Double? = null,
  val signalLevel: Int? = null,
  val networkType: String = "Unknown",
  val freshness: String = "LIVE",
)

@Entity(
  tableName = "network_samples",
  foreignKeys = [
    ForeignKey(
      entity = SessionEntity::class,
      parentColumns = ["id"],
      childColumns = ["sessionId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["sessionId"]), Index(value = ["timestamp"])],
)
data class NetworkSampleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: String,
  val timestamp: Long,
  val internetValidated: Boolean,
  val transportType: String,
  val latencyMs: Double? = null,
  val jitterMs: Double? = null,
  // Keep the original database column name so existing pre-release installs remain readable.
  @ColumnInfo(name = "packetLossPercent") val probeFailurePercent: Double? = null,
  val downloadMbps: Double? = null,
  val probeTarget: String? = null,
  val deviceTempC: Double? = null,
)

@Entity(
  tableName = "session_events",
  foreignKeys = [
    ForeignKey(
      entity = SessionEntity::class,
      parentColumns = ["id"],
      childColumns = ["sessionId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["sessionId"]), Index(value = ["timestamp"])],
)
data class SessionEventEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: String,
  val timestamp: Long,
  val eventType: String,
  val severity: String = "INFO",
  val title: String,
  val details: String,
)

@Entity(tableName = "settings")
data class SettingsEntity(
  @PrimaryKey val id: Int = 1,
  val defaultProfile: String = "DOWNLOAD",
  val normalIntervalSec: Int = 30,
  val downloadIntervalSec: Int = 15,
  val diagnosticIntervalSec: Int = 5,
  val probeUrl: String = "https://1.1.1.1/cdn-cgi/trace",
  val downloadUrl: String = "https://speed.cloudflare.com/__down?bytes=",
  val defaultDownloadSizeMb: Int = 25,
  val latencyAlertThresholdMs: Int = 180,
  // Keep the original database column name so this semantic label change needs no migration.
  @ColumnInfo(name = "packetLossAlertThresholdPct")
  val probeFailureAlertThresholdPct: Int = 5,
  val highTempThresholdC: Double = 42.0,
  val cellChangeAlertEnabled: Boolean = true,
  val qualityAlertsEnabled: Boolean = true,
  val retentionDays: Int = 14,
)

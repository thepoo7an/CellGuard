package io.github.thepoo7an.cellguard.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.thepoo7an.cellguard.core.security.HttpsEndpointPolicy
import io.github.thepoo7an.cellguard.data.local.SettingsDao
import io.github.thepoo7an.cellguard.data.local.SettingsEntity
import io.github.thepoo7an.cellguard.domain.model.AppSettings
import io.github.thepoo7an.cellguard.domain.model.DefaultEndpoints
import io.github.thepoo7an.cellguard.domain.model.MonitoringProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.cellGuardDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "cellguard_prefs"
)

class SettingsRepository(
  private val context: Context,
  private val settingsDao: SettingsDao,
) {
  private val keyLastProfile = stringPreferencesKey("last_selected_profile")

  val settingsFlow: Flow<AppSettings> = settingsDao.observeSettings().map { entity ->
    entity?.toDomain() ?: AppSettings()
  }

  suspend fun getCurrentSettings(): AppSettings {
    return settingsDao.getSettings()?.toDomain() ?: AppSettings().also {
      settingsDao.upsert(it.toEntity())
    }
  }

  suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
    val current = getCurrentSettings()
    val updated = transform(current)
    settingsDao.upsert(updated.toEntity())
    context.cellGuardDataStore.edit { prefs ->
      prefs[keyLastProfile] = updated.defaultProfile.name
    }
  }

  suspend fun saveSettings(settings: AppSettings) {
    settingsDao.upsert(settings.toEntity())
    context.cellGuardDataStore.edit { prefs ->
      prefs[keyLastProfile] = settings.defaultProfile.name
    }
  }

  suspend fun getLastSelectedProfile(): MonitoringProfile {
    val saved = context.cellGuardDataStore.data.first()[keyLastProfile]
    return saved?.let { runCatching { MonitoringProfile.valueOf(it) }.getOrNull() }
      ?: getCurrentSettings().defaultProfile
  }

  fun isValidHttpsUrl(url: String): Boolean = HttpsEndpointPolicy.isAllowed(url)

  private fun SettingsEntity.toDomain(): AppSettings = AppSettings(
    defaultProfile = runCatching { MonitoringProfile.valueOf(defaultProfile) }
      .getOrDefault(MonitoringProfile.DOWNLOAD),
    normalIntervalSec = normalIntervalSec,
    downloadIntervalSec = downloadIntervalSec,
    diagnosticIntervalSec = diagnosticIntervalSec,
    probeUrl = HttpsEndpointPolicy.allowedOrDefault(probeUrl, DefaultEndpoints.DEFAULT_PROBE_URL),
    downloadUrl = HttpsEndpointPolicy.allowedOrDefault(downloadUrl, DefaultEndpoints.DEFAULT_DOWNLOAD_URL),
    defaultDownloadSizeMb = defaultDownloadSizeMb,
    latencyAlertThresholdMs = latencyAlertThresholdMs,
    probeFailureAlertThresholdPct = probeFailureAlertThresholdPct,
    highTempThresholdC = highTempThresholdC,
    cellChangeAlertEnabled = cellChangeAlertEnabled,
    qualityAlertsEnabled = qualityAlertsEnabled,
    retentionDays = retentionDays,
  )

  private fun AppSettings.toEntity(): SettingsEntity = SettingsEntity(
    id = 1,
    defaultProfile = defaultProfile.name,
    normalIntervalSec = normalIntervalSec.coerceIn(5, 120),
    downloadIntervalSec = downloadIntervalSec.coerceIn(5, 120),
    diagnosticIntervalSec = diagnosticIntervalSec.coerceIn(3, 60),
    probeUrl = HttpsEndpointPolicy.allowedOrDefault(probeUrl, DefaultEndpoints.DEFAULT_PROBE_URL),
    downloadUrl = HttpsEndpointPolicy.allowedOrDefault(downloadUrl, DefaultEndpoints.DEFAULT_DOWNLOAD_URL),
    defaultDownloadSizeMb = defaultDownloadSizeMb.coerceIn(5, 250),
    latencyAlertThresholdMs = latencyAlertThresholdMs.coerceIn(40, 2000),
    probeFailureAlertThresholdPct = probeFailureAlertThresholdPct.coerceIn(1, 50),
    highTempThresholdC = highTempThresholdC.coerceIn(36.0, 55.0),
    cellChangeAlertEnabled = cellChangeAlertEnabled,
    qualityAlertsEnabled = qualityAlertsEnabled,
    retentionDays = retentionDays.coerceIn(1, 90),
  )
}

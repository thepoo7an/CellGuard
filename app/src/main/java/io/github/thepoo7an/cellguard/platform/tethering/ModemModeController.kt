package io.github.thepoo7an.cellguard.platform.tethering

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import io.github.thepoo7an.cellguard.domain.model.HotspotSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotState
import io.github.thepoo7an.cellguard.domain.model.ModemModePhase
import io.github.thepoo7an.cellguard.domain.model.ModemModeState
import io.github.thepoo7an.cellguard.domain.model.ModemReadinessCheck
import io.github.thepoo7an.cellguard.domain.model.ModemReadinessLevel
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import io.github.thepoo7an.cellguard.platform.connectivity.NetworkMonitor
import io.github.thepoo7an.cellguard.service.accessibility.HotspotAutomationAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ModemModeController(
  context: Context,
  private val networkMonitor: NetworkMonitor,
  private val hotspotMonitor: HotspotMonitor,
) {
  private val appContext = context.applicationContext
  private val _state = MutableStateFlow(buildState())
  val state: StateFlow<ModemModeState> = _state.asStateFlow()

  fun refresh() {
    HotspotAutomationStore.pending(appContext)
    networkMonitor.refreshNow()
    val hotspot = hotspotMonitor.refresh()
    _state.value = buildState(hotspot = hotspot)
  }

  fun prepareAndCreateHotspotIntent(): Intent {
    refresh()
    if (_state.value.hotspotActive) return hotspotMonitor.createHotspotSettingsIntent()

    val wifiDisableAttempted = disableWifiClientMode()
    val accessibilityEnabled = isAccessibilityEnabled()
    if (accessibilityEnabled) {
      HotspotAutomationStore.request(appContext, HotspotAutomationAction.START)
    } else {
      HotspotAutomationStore.cancel(appContext)
    }

    _state.value = buildState().copy(
      phase = ModemModePhase.PREPARING,
      title = if (accessibilityEnabled) "Starting one-tap Hotspot" else "One system confirmation needed",
      detail = if (accessibilityEnabled) {
        "CellGuard will only interact with the English Hotspot control for the next 20 seconds."
      } else {
        "Android will open Hotspot settings. Turn on the system switch to finish."
      },
      wifiDisableAttempted = wifiDisableAttempted,
    )
    return hotspotMonitor.createHotspotSettingsIntent()
  }

  fun stopAndCreateHotspotIntent(): Intent {
    val accessibilityEnabled = isAccessibilityEnabled()
    if (accessibilityEnabled) {
      HotspotAutomationStore.request(appContext, HotspotAutomationAction.STOP)
    } else {
      HotspotAutomationStore.cancel(appContext)
    }
    _state.value = buildState().copy(
      phase = ModemModePhase.PREPARING,
      title = if (accessibilityEnabled) "Stopping Hotspot" else "Turn off Hotspot",
      detail = if (accessibilityEnabled) {
        "CellGuard will turn off only the Hotspot switch in Android Settings."
      } else {
        "Android will open Hotspot settings. Turn off the system switch to finish."
      },
    )
    return hotspotMonitor.createHotspotSettingsIntent()
  }

  fun createAccessibilitySettingsIntent(): Intent =
    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

  private fun buildState(
    network: NetworkSnapshot = networkMonitor.snapshot.value,
    hotspot: HotspotSnapshot = hotspotMonitor.snapshot.value,
  ): ModemModeState {
    val accessibilityEnabled = isAccessibilityEnabled()
    val hotspotActive = hotspot.state == HotspotState.ACTIVE
    val automation = HotspotAutomationStore.snapshot(appContext)
    val automationIsRecent = HotspotAutomationPolicy.isFresh(
      requestedAtMs = automation.resultAtMs,
      nowMs = System.currentTimeMillis(),
    )
    val checks = buildChecks(network, hotspot, accessibilityEnabled)

    val phase: ModemModePhase
    val title: String
    val detail: String
    when {
      hotspotActive -> {
        phase = ModemModePhase.ACTIVE
        title = "Modem mode is active"
        detail = "Hotspot is running. Keep the phone cool and near the receiving device."
      }
      automationIsRecent && (
        automation.result == HotspotAutomationResult.PENDING ||
          automation.result == HotspotAutomationResult.NAVIGATING ||
          automation.result == HotspotAutomationResult.TOGGLE_CLICKED
        ) -> {
        phase = ModemModePhase.WAITING_FOR_SYSTEM
        title = "Waiting for Android Hotspot"
        detail = "Return to CellGuard after Android finishes changing the Hotspot state."
      }
      automation.result == HotspotAutomationResult.TIMED_OUT -> {
        phase = ModemModePhase.ATTENTION_REQUIRED
        title = "Automatic switch was not found"
        detail = "Use the manual Hotspot switch. CellGuard will detect it when you return."
      }
      else -> {
        phase = if (checks.any { it.level == ModemReadinessLevel.ACTION_REQUIRED }) {
          ModemModePhase.ATTENTION_REQUIRED
        } else {
          ModemModePhase.READY
        }
        title = if (phase == ModemModePhase.READY) {
          "Ready for modem mode"
        } else {
          "Check the cellular path"
        }
        detail = if (accessibilityEnabled) {
          "One-tap Hotspot automation is enabled for English Android Settings."
        } else {
          "Standard mode is ready. Android requires one final Hotspot switch tap."
        }
      }
    }

    return ModemModeState(
      phase = phase,
      title = title,
      detail = detail,
      deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE}",
      accessibilityEnabled = accessibilityEnabled,
      hotspotActive = hotspotActive,
      checks = checks,
    )
  }

  private fun buildChecks(
    network: NetworkSnapshot,
    hotspot: HotspotSnapshot,
    accessibilityEnabled: Boolean,
  ): List<ModemReadinessCheck> = buildList {
    add(
      when {
        hotspot.state == HotspotState.ACTIVE -> ModemReadinessCheck(
          label = "Hotspot",
          detail = "Tethering interface detected",
          level = ModemReadinessLevel.READY,
        )
        else -> ModemReadinessCheck(
          label = "Hotspot",
          detail = "Ready to open Android controls",
          level = ModemReadinessLevel.WARNING,
        )
      }
    )

    add(
      when {
        network.hasCellularTransport && network.internetValidated -> ModemReadinessCheck(
          label = "Cellular upstream",
          detail = "Validated cellular internet",
          level = ModemReadinessLevel.READY,
        )
        network.hasWifiTransport -> ModemReadinessCheck(
          label = "Cellular upstream",
          detail = "Wi-Fi is the default route; CellGuard will turn Wi-Fi client mode off on Android 8",
          level = ModemReadinessLevel.WARNING,
        )
        else -> ModemReadinessCheck(
          label = "Cellular upstream",
          detail = "Enable mobile data before starting Hotspot",
          level = ModemReadinessLevel.ACTION_REQUIRED,
        )
      }
    )

    add(
      if (network.hasVpnTransport) {
        ModemReadinessCheck(
          label = "VPN",
          detail = "VPN may limit or reroute tethered traffic; disconnect it for a direct carrier path",
          level = ModemReadinessLevel.WARNING,
        )
      } else {
        ModemReadinessCheck(
          label = "VPN",
          detail = "No VPN on the active route",
          level = ModemReadinessLevel.READY,
        )
      }
    )

    val temperature = network.batteryTempC
    add(
      when {
        temperature == null -> ModemReadinessCheck(
          label = "Temperature",
          detail = "Temperature reading unavailable",
          level = ModemReadinessLevel.WARNING,
        )
        temperature >= 42.0 -> ModemReadinessCheck(
          label = "Temperature",
          detail = "${"%.1f".format(temperature)}°C — cool the phone before heavy tethering",
          level = ModemReadinessLevel.ACTION_REQUIRED,
        )
        temperature >= 38.0 -> ModemReadinessCheck(
          label = "Temperature",
          detail = "${"%.1f".format(temperature)}°C — warm; avoid direct sun and heavy charging",
          level = ModemReadinessLevel.WARNING,
        )
        else -> ModemReadinessCheck(
          label = "Temperature",
          detail = "${"%.1f".format(temperature)}°C — thermal headroom available",
          level = ModemReadinessLevel.READY,
        )
      }
    )

    add(
      ModemReadinessCheck(
        label = "Hotspot band",
        detail = "In ZenUI, use 5 GHz for a nearby receiver; use 2.4 GHz for longer range or walls",
        level = ModemReadinessLevel.WARNING,
      )
    )

    add(
      ModemReadinessCheck(
        label = "One-tap control",
        detail = if (accessibilityEnabled) {
          "Enabled; limited to a 20-second user-requested Hotspot action"
        } else {
          "Optional; standard mode uses one manual Android switch tap"
        },
        level = if (accessibilityEnabled) ModemReadinessLevel.READY else ModemReadinessLevel.WARNING,
      )
    )
  }

  @Suppress("DEPRECATION")
  private fun disableWifiClientMode(): Boolean {
    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return false
    val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
    if (!wifiManager.isWifiEnabled) return false
    return runCatching { wifiManager.setWifiEnabled(false) }.getOrDefault(false)
  }

  private fun isAccessibilityEnabled(): Boolean {
    val manager = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
      ?: return false
    val serviceName = HotspotAutomationAccessibilityService::class.java.name
    return manager
      .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
      .any { info ->
        val serviceInfo = info.resolveInfo.serviceInfo
        serviceInfo.packageName == appContext.packageName && serviceInfo.name == serviceName
      }
  }
}

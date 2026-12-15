package io.github.thepoo7an.cellguard.platform.tethering

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.provider.Settings
import io.github.thepoo7an.cellguard.domain.model.DataFreshness
import io.github.thepoo7an.cellguard.domain.model.HotspotSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.NetworkInterface

class HotspotMonitor(private val context: Context) {
  private val _snapshot = MutableStateFlow(HotspotSnapshot())
  val snapshot: StateFlow<HotspotSnapshot> = _snapshot.asStateFlow()

  private var onStateChanged: ((previous: HotspotState, current: HotspotState) -> Unit)? = null

  fun setOnStateChangedListener(listener: (HotspotState, HotspotState) -> Unit) {
    onStateChanged = listener
  }

  fun refresh(): HotspotSnapshot {
    val prev = _snapshot.value.state
    val next = inspectHotspotState()
    _snapshot.value = next
    if (prev != next.state && prev != HotspotState.UNAVAILABLE) {
      onStateChanged?.invoke(prev, next.state)
    }
    return next
  }

  private fun inspectHotspotState(): HotspotSnapshot {
    val now = System.currentTimeMillis()
    val tetherIface = findActiveTetherInterface()
    if (tetherIface != null) {
      return HotspotSnapshot(
        timestamp = now,
        state = HotspotState.ACTIVE,
        interfaceName = tetherIface,
        clientVisibilityNote = "Tethering interface ($tetherIface) active. Client device list is restricted on unrooted Android.",
        freshness = DataFreshness.LIVE,
      )
    }

    val reflectionState = readWifiApReflectionState()
    return when (reflectionState) {
      true -> HotspotSnapshot(
        timestamp = now,
        state = HotspotState.ACTIVE,
        interfaceName = "Wi-Fi AP",
        clientVisibilityNote = "Wi-Fi Hotspot active. Per-client throughput & device list require OEM/root APIs.",
        freshness = DataFreshness.LIVE,
      )
      false -> HotspotSnapshot(
        timestamp = now,
        state = HotspotState.INACTIVE,
        interfaceName = null,
        clientVisibilityNote = "Hotspot inactive. Phone cellular path is still monitored independently.",
        freshness = DataFreshness.LIVE,
      )
      null -> HotspotSnapshot(
        timestamp = now,
        state = HotspotState.OEM_RESTRICTED,
        interfaceName = null,
        clientVisibilityNote = "Android/OEM restricts direct Hotspot state APIs. Phone internet path is monitored independently.",
        freshness = DataFreshness.UNSUPPORTED,
      )
    }
  }

  private fun findActiveTetherInterface(): String? {
    val tetherPrefixes = listOf("ap0", "wlan1", "swlan", "softap", "rndis", "usb0")
    return runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
      while (interfaces.hasMoreElements()) {
        val ni = interfaces.nextElement()
        val name = ni.name.lowercase()
        if (ni.isUp && !ni.isLoopback && tetherPrefixes.any { name.startsWith(it) }) {
          return ni.name
        }
      }
      null
    }.getOrNull()
  }

  private fun readWifiApReflectionState(): Boolean? {
    return runCatching {
      val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
          ?: return null
      val method = wifiManager.javaClass.getDeclaredMethod("isWifiApEnabled")
      method.isAccessible = true
      method.invoke(wifiManager) as? Boolean
    }.getOrNull()
  }

  fun createHotspotSettingsIntent(): Intent {
    val candidates = listOf(
      Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
      Intent("android.settings.TETHER_SETTINGS"),
    )
    val resolved = candidates.firstOrNull { candidate ->
      candidate.resolveActivity(context.packageManager) != null
    }
    return (resolved ?: Intent(Settings.ACTION_WIRELESS_SETTINGS)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
}

package io.github.thepoo7an.cellguard.platform.connectivity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class NetworkMonitor(private val context: Context) {
  private val connectivityManager =
    context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

  private val _snapshot = MutableStateFlow(NetworkSnapshot())
  val snapshot: StateFlow<NetworkSnapshot> = _snapshot.asStateFlow()

  private var networkCallbackRegistered = false
  private var batteryReceiverRegistered = false
  private var onNetworkTransition: ((previous: NetworkSnapshot, current: NetworkSnapshot) -> Unit)? = null

  fun setOnNetworkTransitionListener(
    listener: (previous: NetworkSnapshot, current: NetworkSnapshot) -> Unit,
  ) {
    onNetworkTransition = listener
  }

  private val networkCallback = object : ConnectivityManager.NetworkCallback() {
    override fun onAvailable(network: Network) {
      updateFromActiveNetwork()
    }

    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
      applyCapabilities(capabilities)
    }

    override fun onLost(network: Network) {
      updateFromActiveNetwork()
    }
  }

  private val batteryReceiver = object : BroadcastReceiver() {
    override fun onReceive(ctx: Context?, intent: Intent?) {
      if (intent != null) applyBatteryIntent(intent)
    }
  }

  fun start() {
    readBatterySticky()
    updateFromActiveNetwork()

    val manager = connectivityManager
    if (!networkCallbackRegistered && manager != null) {
      networkCallbackRegistered = runCatching {
        manager.registerDefaultNetworkCallback(networkCallback)
      }.isSuccess
    }
    if (!batteryReceiverRegistered) {
      batteryReceiverRegistered = runCatching {
        context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      }.isSuccess
    }
  }

  fun stop() {
    if (networkCallbackRegistered) {
      runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
      networkCallbackRegistered = false
    }
    if (batteryReceiverRegistered) {
      runCatching { context.unregisterReceiver(batteryReceiver) }
      batteryReceiverRegistered = false
    }
  }

  fun refreshNow() {
    readBatterySticky()
    updateFromActiveNetwork()
  }

  private fun updateFromActiveNetwork() {
    val cm = connectivityManager
    val active = cm?.activeNetwork
    val caps = active?.let { cm.getNetworkCapabilities(it) }
    applyCapabilities(caps)
  }

  private fun applyCapabilities(caps: NetworkCapabilities?) {
    val previous = _snapshot.value
    val hasCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val hasEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
    val hasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    val isConnected = caps != null && (hasCellular || hasWifi || hasEthernet || hasVpn)
    val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    val isValidated = hasInternet &&
      caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    val isMetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true

    val transportLabel = buildList {
      if (hasCellular) add("Cellular")
      if (hasWifi) add("Wi-Fi")
      if (hasEthernet) add("Ethernet")
      if (hasVpn) add("VPN")
    }.ifEmpty { listOf("None") }.joinToString(" + ")

    val next = previous.copy(
      timestamp = System.currentTimeMillis(),
      isConnected = isConnected,
      internetValidated = isValidated,
      transportType = transportLabel,
      hasCellularTransport = hasCellular,
      hasWifiTransport = hasWifi,
      hasVpnTransport = hasVpn,
      downstreamKbps = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 },
      upstreamKbps = caps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 },
      isMetered = isMetered,
    )
    _snapshot.value = next

    if (previous.isConnected != next.isConnected ||
      previous.internetValidated != next.internetValidated ||
      previous.transportType != next.transportType
    ) {
      onNetworkTransition?.invoke(previous, next)
    }
  }

  private fun readBatterySticky() {
    val intent = runCatching {
      context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    if (intent != null) applyBatteryIntent(intent)
  }

  private fun applyBatteryIntent(intent: Intent) {
    val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    val tempC = if (rawTemp != Int.MIN_VALUE && rawTemp > 0) rawTemp / 10.0 else null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val percent = if (level >= 0 && scale > 0) (level * 100) / scale else null
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
      status == BatteryManager.BATTERY_STATUS_FULL

    _snapshot.update { prev ->
      prev.copy(
        batteryTempC = tempC ?: prev.batteryTempC,
        batteryPercent = percent ?: prev.batteryPercent,
        isCharging = charging,
      )
    }
  }
}

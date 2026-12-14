package io.github.thepoo7an.cellguard.domain.analyzer

import io.github.thepoo7an.cellguard.domain.model.AdvicePriority
import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotSnapshot
import io.github.thepoo7an.cellguard.domain.model.HotspotState
import io.github.thepoo7an.cellguard.domain.model.NetworkSnapshot
import io.github.thepoo7an.cellguard.domain.model.OptimizationAdvice
import io.github.thepoo7an.cellguard.domain.model.StabilityProbeResult

/**
 * Produces conservative, user-actionable guidance. It never claims that CellGuard can change radio
 * power, lock a band/tower, or bypass Android/carrier tethering controls.
 */
class ConnectionAdvisor {
  fun buildAdvice(
    cellular: CellularSnapshot,
    network: NetworkSnapshot,
    hotspot: HotspotSnapshot,
    probe: StabilityProbeResult?,
  ): List<OptimizationAdvice> {
    val advice = mutableListOf<OptimizationAdvice>()

    when {
      !network.isConnected -> advice += OptimizationAdvice(
        priority = AdvicePriority.URGENT,
        title = "Restore the phone's upstream connection",
        action = "Check mobile data and Airplane Mode, then run another probe before enabling clients.",
        rationale = "Android reports no active default network transport.",
      )
      !network.internetValidated -> advice += OptimizationAdvice(
        priority = AdvicePriority.URGENT,
        title = "Transport is connected but internet is not validated",
        action = "Check the carrier APN/data allowance and briefly cycle Airplane Mode if the path remains stalled.",
        rationale = "Hotspot clients can stay connected to Wi-Fi while receiving no internet data.",
      )
      network.hasWifiTransport && !network.hasCellularTransport -> advice += OptimizationAdvice(
        priority = AdvicePriority.ACTION,
        title = "Tests are using Wi-Fi, not the cellular modem",
        action = "Disable upstream Wi-Fi before testing if you want to measure the mobile-data path.",
        rationale = "CellGuard probes Android's active default route and will not silently force cellular data.",
      )
    }

    if (network.transportType.contains("VPN", ignoreCase = true)) {
      advice += OptimizationAdvice(
        priority = AdvicePriority.ACTION,
        title = "VPN routing can change probe and download results",
        action = "Repeat the comparison with the VPN disabled if policy allows, then keep the route consistent between tests.",
        rationale = "CellGuard measures Android's active default route; VPN encryption and gateway distance may dominate response time or throughput.",
      )
    }

    val temp = network.batteryTempC
    if (temp != null && temp >= 42.0) {
      advice += OptimizationAdvice(
        priority = if (temp >= 45.0) AdvicePriority.URGENT else AdvicePriority.ACTION,
        title = "Reduce heat before a long download",
        action = "Remove a thick case, stop fast charging, keep the screen off, and provide airflow.",
        rationale = "Battery temperature is ${"%.1f".format(temp)}°C; modem and CPU thermal throttling can reduce sustained speed.",
      )
    }

    val rsrp = cellular.rsrp
    when {
      network.hasCellularTransport && rsrp != null && rsrp <= -110 -> advice += OptimizationAdvice(
        priority = AdvicePriority.ACTION,
        title = "Find a stronger fixed placement",
        action = "Move the phone higher or near an exterior window, rotate it, wait 30 seconds, and compare RSRP plus download speed.",
        rationale = "Serving-cell RSRP is $rsrp dBm, which is weak for sustained high-throughput downloads.",
      )
      network.hasCellularTransport && rsrp != null && rsrp <= -100 -> advice += OptimizationAdvice(
        priority = AdvicePriority.ACTION,
        title = "Fine-tune phone placement",
        action = "Test two or three nearby fixed positions and keep the one with better RSRP/RSRQ and fewer cell changes.",
        rationale = "Signal is usable at $rsrp dBm but placement may still improve stability.",
      )
    }

    val cellularOnlyRoute = network.hasCellularTransport &&
      !network.hasWifiTransport &&
      !network.transportType.contains("VPN", ignoreCase = true)

    if (probe != null) {
      when {
        probe.probeFailurePercent >= 20.0 -> advice += OptimizationAdvice(
          priority = AdvicePriority.URGENT,
          title = "HTTPS path is repeatedly failing",
          action = if (cellularOnlyRoute) {
            "Pause competing uploads, compare LTE and 5G in Android settings, and retry against a second endpoint."
          } else {
            "Pause competing traffic, verify the active Wi-Fi/VPN route, and retry against a second HTTPS endpoint."
          },
          rationale = "${"%.0f".format(probe.probeFailurePercent)}% of application-layer probes failed; this is not an ICMP packet-loss measurement.",
        )
        probe.probeFailurePercent >= 5.0 -> advice += OptimizationAdvice(
          priority = AdvicePriority.ACTION,
          title = "Application path is unstable",
          action = "Repeat the test with the same active route and compare another endpoint before changing network settings.",
          rationale = "${"%.0f".format(probe.probeFailurePercent)}% of HTTPS probes failed.",
        )
      }

      val median = probe.medianLatencyMs
      if (cellularOnlyRoute && median != null && median >= 180.0 && (rsrp == null || rsrp >= -100)) {
        advice += OptimizationAdvice(
          priority = AdvicePriority.ACTION,
          title = "Strong signal but slow upstream response",
          action = "Try an off-peak time, compare LTE versus 5G, or test another carrier; moving the phone may not solve congestion.",
          rationale = "Median HTTPS response was ${median.toInt()} ms while radio strength was not weak.",
        )
      }
    }

    if (hotspot.state == HotspotState.INACTIVE) {
      advice += OptimizationAdvice(
        priority = AdvicePriority.ACTION,
        title = "Enable Android Hotspot for client devices",
        action = "Open the system Hotspot & Tethering screen and enable Wi-Fi hotspot there.",
        rationale = "Third-party apps cannot enable unrestricted tethering silently on modern Android.",
      )
    }

    val hasProblem = advice.any { it.priority == AdvicePriority.URGENT || it.priority == AdvicePriority.ACTION }
    if (!hasProblem && network.internetValidated && (rsrp == null || rsrp > -105)) {
      advice += OptimizationAdvice(
        priority = AdvicePriority.GOOD,
        title = "Current conditions look suitable for a sustained download",
        action = if (cellularOnlyRoute) {
          "Keep the phone in this fixed position and avoid charging-induced heat during long transfers."
        } else {
          "Keep the active route and endpoint consistent while comparing sustained transfers."
        },
        rationale = "The active route is validated and no major signal, response-time, or thermal warning is present.",
      )
    }

    advice += OptimizationAdvice(
      priority = AdvicePriority.LIMITATION,
      title = "What CellGuard can and cannot optimize",
      action = "Use its measurements to choose placement, network mode, endpoint, and download time. Android retains control of Hotspot, NAT, radio power, bands, and towers.",
      rationale = "A normal rootless app cannot safely boost antenna power or turn the phone into an unrestricted hardware modem.",
    )

    return advice
      .distinctBy { it.title }
      .sortedBy { priorityRank(it.priority) }
      .take(5)
  }

  private fun priorityRank(priority: AdvicePriority): Int = when (priority) {
    AdvicePriority.URGENT -> 0
    AdvicePriority.ACTION -> 1
    AdvicePriority.GOOD -> 2
    AdvicePriority.LIMITATION -> 3
  }
}

package io.github.thepoo7an.cellguard.platform.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import io.github.thepoo7an.cellguard.domain.model.CellChangeRecord
import io.github.thepoo7an.cellguard.domain.model.CellularSnapshot
import io.github.thepoo7an.cellguard.domain.model.DataFreshness
import io.github.thepoo7an.cellguard.domain.model.NeighborCellSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

class CellularMonitor(private val context: Context) {
  private val telephonyManager =
    context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
  private val callbackExecutor = Executors.newSingleThreadExecutor()

  private val _snapshot = MutableStateFlow(CellularSnapshot())
  val snapshot: StateFlow<CellularSnapshot> = _snapshot.asStateFlow()

  private val _cellChangeHistory = MutableStateFlow<List<CellChangeRecord>>(emptyList())
  val cellChangeHistory: StateFlow<List<CellChangeRecord>> = _cellChangeHistory.asStateFlow()

  private var isRegistered = false
  private var registeredWithLocationPermission = false
  private var lastDisplayInfo: TelephonyDisplayInfo? = null
  private var lastCellInfoRequestMs = 0L
  private var lastKnownCellId: Long? = null
  private var telephonyCallback: Any? = null
  @Suppress("DEPRECATION")
  private var legacyListener: PhoneStateListener? = null

  private var onCellChangedListener: ((previousCellId: Long?, newSnapshot: CellularSnapshot) -> Unit)? = null

  fun setOnCellChangedListener(
    listener: (previousCellId: Long?, newSnapshot: CellularSnapshot) -> Unit,
  ) {
    onCellChangedListener = listener
  }

  fun hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  fun hasPhoneStatePermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
      PackageManager.PERMISSION_GRANTED

  fun createMobileNetworkSettingsIntent(): Intent {
    val mobileNetwork = Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return if (mobileNetwork.resolveActivity(context.packageManager) != null) {
      mobileNetwork
    } else {
      Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
  }

  fun start() {
    val locationPermission = hasLocationPermission()
    if (isRegistered && registeredWithLocationPermission != locationPermission) {
      // Older Android versions select callback flags at registration time; re-register after the
      // user grants or revokes Fine Location.
      stop()
    }
    if (isRegistered) {
      refreshCellInfo(force = false)
      return
    }
    val tm = telephonyManager
    if (tm == null) {
      _snapshot.value = CellularSnapshot(
        freshness = DataFreshness.UNSUPPORTED,
        detailNote = "Device does not expose TelephonyManager",
      )
      return
    }

    isRegistered = registerPlatformCallbacks(tm)
    registeredWithLocationPermission = locationPermission
    refreshCellInfo(force = true)
  }

  fun stop() {
    val tm = telephonyManager ?: return
    if (!isRegistered) return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (telephonyCallback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
      } else {
        @Suppress("DEPRECATION")
        legacyListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
      }
    }
    telephonyCallback = null
    legacyListener = null
    lastDisplayInfo = null
    isRegistered = false
  }

  @SuppressLint("MissingPermission")
  fun refreshCellInfo(force: Boolean = false) {
    val tm = telephonyManager ?: return
    val operator = runCatching { tm.networkOperatorName?.takeIf { it.isNotBlank() } }.getOrNull()
    val netType = resolveDataNetworkType(tm)

    if (!hasLocationPermission()) {
      val fallbackSignal = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) tm.signalStrength else null
      }.getOrNull()
      _snapshot.update { prev ->
        prev.copy(
          timestamp = System.currentTimeMillis(),
          operatorName = operator ?: prev.operatorName,
          networkType = netType,
          signalLevel = fallbackSignal?.level ?: prev.signalLevel,
          freshness = DataFreshness.PERMISSION_REQUIRED,
          detailNote = "Grant Fine Location to read Cell ID, PCI, Band & dBm metrics",
        )
      }
      return
    }

    val now = System.currentTimeMillis()
    val canRequestActiveUpdate = force || (now - lastCellInfoRequestMs >= 5_000L)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && canRequestActiveUpdate) {
      lastCellInfoRequestMs = now
      runCatching {
        tm.requestCellInfoUpdate(
          callbackExecutor,
          object : TelephonyManager.CellInfoCallback() {
            override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
              processCellInfoList(cellInfo, operator, netType, isLiveUpdate = true)
            }

            override fun onError(errorCode: Int, detail: Throwable?) {
              val cached = runCatching { tm.allCellInfo }.getOrNull().orEmpty()
              processCellInfoList(cached, operator, netType, isLiveUpdate = false)
            }
          },
        )
      }.onFailure {
        val cached = runCatching { tm.allCellInfo }.getOrNull().orEmpty()
        processCellInfoList(cached, operator, netType, isLiveUpdate = false)
      }
    } else {
      val cached = runCatching { tm.allCellInfo }.getOrNull().orEmpty()
      processCellInfoList(cached, operator, netType, isLiveUpdate = false)
    }
  }

  @SuppressLint("MissingPermission")
  private fun registerPlatformCallbacks(tm: TelephonyManager): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val cb = object :
        TelephonyCallback(),
        TelephonyCallback.CellInfoListener,
        TelephonyCallback.SignalStrengthsListener,
        TelephonyCallback.DisplayInfoListener {
        override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
          val op = runCatching { tm.networkOperatorName?.takeIf { it.isNotBlank() } }.getOrNull()
          processCellInfoList(cellInfo, op, resolveDataNetworkType(tm), isLiveUpdate = true)
        }

        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
          applySignalStrengthFallback(signalStrength)
        }

        override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
          lastDisplayInfo = telephonyDisplayInfo
          _snapshot.update { previous ->
            previous.copy(
              timestamp = System.currentTimeMillis(),
              networkType = resolveDataNetworkType(tm),
            )
          }
        }
      }
      telephonyCallback = cb
      runCatching { tm.registerTelephonyCallback(callbackExecutor, cb) }.isSuccess
    } else {
      @Suppress("DEPRECATION")
      val listener = object : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>?) {
          if (cellInfo != null) {
            val op = runCatching { tm.networkOperatorName?.takeIf { it.isNotBlank() } }.getOrNull()
            processCellInfoList(cellInfo, op, resolveDataNetworkType(tm), isLiveUpdate = true)
          }
        }

        @Deprecated("Deprecated in Java")
        override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
          if (signalStrength != null) applySignalStrengthFallback(signalStrength)
        }
      }
      legacyListener = listener
      @Suppress("DEPRECATION")
      val flags = if (hasLocationPermission()) {
        PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_CELL_INFO
      } else {
        PhoneStateListener.LISTEN_SIGNAL_STRENGTHS
      }
      runCatching {
        @Suppress("DEPRECATION")
        tm.listen(listener, flags)
      }.isSuccess
    }
  }

  private fun applySignalStrengthFallback(signalStrength: SignalStrength) {
    val level = runCatching { signalStrength.level }.getOrNull()
    var rsrp: Int? = null
    var rsrq: Int? = null
    var sinr: Double? = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val strengths = signalStrength.cellSignalStrengths
      val nr = strengths.filterIsInstance<CellSignalStrengthNr>().firstOrNull()
      val lte = strengths.filterIsInstance<CellSignalStrengthLte>().firstOrNull()
      when {
        nr != null -> {
          rsrp = nr.ssRsrp.validDbm()
          rsrq = nr.ssRsrq.validDbm()
          sinr = nr.ssSinr.validSinr()
        }
        lte != null -> {
          rsrp = lte.rsrp.validDbm()
          rsrq = lte.rsrq.validDbm()
          sinr = lte.rssnr.validSinr()
        }
      }
    }
    _snapshot.update { prev ->
      prev.copy(
        timestamp = System.currentTimeMillis(),
        rsrp = rsrp ?: prev.rsrp,
        rsrq = rsrq ?: prev.rsrq,
        sinr = sinr ?: prev.sinr,
        signalLevel = level ?: prev.signalLevel,
        freshness = if (prev.freshness == DataFreshness.PERMISSION_REQUIRED) {
          DataFreshness.PERMISSION_REQUIRED
        } else if (rsrp != null || level != null) {
          DataFreshness.LIVE
        } else {
          prev.freshness
        },
      )
    }
  }

  private fun processCellInfoList(
    cellInfos: List<CellInfo>,
    operatorName: String?,
    fallbackNetworkType: String,
    isLiveUpdate: Boolean,
  ) {
    val now = System.currentTimeMillis()
    if (cellInfos.isEmpty()) {
      _snapshot.update { prev ->
        prev.copy(
          timestamp = now,
          operatorName = operatorName ?: prev.operatorName,
          networkType = fallbackNetworkType,
          freshness = DataFreshness.UNAVAILABLE,
          detailNote = "Modem returned no registered cell records (SIM inactive or Airplane Mode)",
        )
      }
      return
    }

    val registered = cellInfos.firstOrNull { it.isRegistered } ?: cellInfos.first()
    val neighbors = cellInfos
      .filter { !it.isRegistered }
      .take(6)
      .mapNotNull { extractNeighbor(it) }

    val parsed = parseRegisteredCell(registered, operatorName, fallbackNetworkType, isLiveUpdate, neighbors)
    val prevCellId = lastKnownCellId
    val newCellId = parsed.cellId

    if (newCellId != null && prevCellId != null && newCellId != prevCellId) {
      val record = CellChangeRecord(
        timestamp = now,
        previousCellId = prevCellId,
        newCellId = newCellId,
        newPci = parsed.pci,
        rsrpAtChange = parsed.rsrp,
        correlatedDegradation = (parsed.rsrp != null && parsed.rsrp <= -108),
        note = "Handover ${prevCellId} -> $newCellId (PCI ${parsed.pci ?: "N/A"})",
      )
      _cellChangeHistory.update { (listOf(record) + it).take(40) }
      onCellChangedListener?.invoke(prevCellId, parsed)
    }
    if (newCellId != null) {
      lastKnownCellId = newCellId
    }

    _snapshot.value = parsed
  }

  private fun parseRegisteredCell(
    cellInfo: CellInfo,
    operatorName: String?,
    fallbackNetworkType: String,
    isLiveUpdate: Boolean,
    neighbors: List<NeighborCellSnapshot>,
  ): CellularSnapshot {
    val freshness = if (isLiveUpdate) DataFreshness.LIVE else DataFreshness.CACHED
    val now = System.currentTimeMillis()

    return when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cellInfo is CellInfoNr -> {
        val id = cellInfo.cellIdentity as? CellIdentityNr
        val sig = cellInfo.cellSignalStrength as? CellSignalStrengthNr
        val nci = id?.nci?.takeIf { it != CellInfo.UNAVAILABLE_LONG && it > 0 }
        val pci = id?.pci?.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
        val nrarfcn = id?.nrarfcn?.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }
        val band = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          id?.bands?.firstOrNull()
        } else {
          nrarfcn?.let { estimateNrBand(it) }
        }
        CellularSnapshot(
          timestamp = now,
          operatorName = operatorName ?: id?.operatorAlphaLong?.toString(),
          networkType = "5G NR",
          simSlot = resolveSimSlot(),
          cellId = nci,
          pci = pci,
          band = band,
          earfcn = nrarfcn,
          rsrp = sig?.ssRsrp?.validDbm(),
          rsrq = sig?.ssRsrq?.validDbm(),
          sinr = sig?.ssSinr?.validSinr(),
          signalLevel = sig?.level,
          freshness = freshness,
          detailNote = if (isLiveUpdate) "Live NR modem telemetry" else "Cached NR modem record",
          neighbors = neighbors,
        )
      }
      cellInfo is CellInfoLte -> {
        val id: CellIdentityLte = cellInfo.cellIdentity
        val sig: CellSignalStrengthLte = cellInfo.cellSignalStrength
        val ci = id.ci.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }?.toLong()
        val pci = id.pci.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
        val earfcn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          id.earfcn.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }
        } else null
        val band = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          id.bands.firstOrNull() ?: earfcn?.let { estimateLteBand(it) }
        } else {
          earfcn?.let { estimateLteBand(it) }
        }
        val rsrp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) sig.rsrp.validDbm() else sig.dbm.validDbm()
        val rsrq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) sig.rsrq.validDbm() else null
        val sinr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) sig.rssnr.validSinr() else null
        CellularSnapshot(
          timestamp = now,
          operatorName = operatorName ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.operatorAlphaLong?.toString() else null,
          networkType = fallbackNetworkType.takeIf { it.startsWith("5G") } ?: "LTE (4G)",
          simSlot = resolveSimSlot(),
          cellId = ci,
          pci = pci,
          band = band,
          earfcn = earfcn,
          rsrp = rsrp,
          rsrq = rsrq,
          sinr = sinr,
          signalLevel = sig.level,
          freshness = freshness,
          detailNote = if (isLiveUpdate) "Live LTE modem telemetry" else "Cached LTE modem record",
          neighbors = neighbors,
        )
      }
      cellInfo is CellInfoWcdma -> {
        val id: CellIdentityWcdma = cellInfo.cellIdentity
        val sig: CellSignalStrengthWcdma = cellInfo.cellSignalStrength
        val cid = id.cid.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }?.toLong()
        val psc = id.psc.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
        CellularSnapshot(
          timestamp = now,
          operatorName = operatorName,
          networkType = "WCDMA (3G)",
          simSlot = resolveSimSlot(),
          cellId = cid,
          pci = psc,
          band = null,
          earfcn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) id.uarfcn.takeIf { it != CellInfo.UNAVAILABLE } else null,
          rsrp = sig.dbm.validDbm(),
          rsrq = null,
          sinr = null,
          signalLevel = sig.level,
          freshness = freshness,
          detailNote = "3G WCDMA telemetry (RSRQ/SINR not exposed by 3G API)",
          neighbors = neighbors,
        )
      }
      cellInfo is CellInfoGsm -> {
        val id: CellIdentityGsm = cellInfo.cellIdentity
        val sig: CellSignalStrengthGsm = cellInfo.cellSignalStrength
        val cid = id.cid.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }?.toLong()
        CellularSnapshot(
          timestamp = now,
          operatorName = operatorName,
          networkType = "GSM (2G)",
          simSlot = resolveSimSlot(),
          cellId = cid,
          pci = null,
          band = null,
          earfcn = null,
          rsrp = sig.dbm.validDbm(),
          rsrq = null,
          sinr = null,
          signalLevel = sig.level,
          freshness = freshness,
          detailNote = "2G GSM telemetry",
          neighbors = neighbors,
        )
      }
      else -> CellularSnapshot(
        timestamp = now,
        operatorName = operatorName,
        networkType = fallbackNetworkType,
        freshness = DataFreshness.UNSUPPORTED,
        detailNote = "Unsupported radio cell record type",
        neighbors = neighbors,
      )
    }
  }

  private fun extractNeighbor(cellInfo: CellInfo): NeighborCellSnapshot? {
    return when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cellInfo is CellInfoNr -> {
        val id = cellInfo.cellIdentity as? CellIdentityNr
        val sig = cellInfo.cellSignalStrength as? CellSignalStrengthNr
        NeighborCellSnapshot(
          networkType = "5G NR",
          cellId = id?.nci?.takeIf { it != CellInfo.UNAVAILABLE_LONG && it > 0 },
          pci = id?.pci?.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
          rsrp = sig?.ssRsrp?.validDbm(),
          rsrq = sig?.ssRsrq?.validDbm(),
          earfcn = id?.nrarfcn?.takeIf { it != CellInfo.UNAVAILABLE && it > 0 },
        )
      }
      cellInfo is CellInfoLte -> {
        val id = cellInfo.cellIdentity
        val sig = cellInfo.cellSignalStrength
        NeighborCellSnapshot(
          networkType = "LTE",
          cellId = id.ci.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }?.toLong(),
          pci = id.pci.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
          rsrp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) sig.rsrp.validDbm() else sig.dbm.validDbm(),
          rsrq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) sig.rsrq.validDbm() else null,
          earfcn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) id.earfcn.takeIf { it != CellInfo.UNAVAILABLE && it > 0 } else null,
        )
      }
      else -> null
    }
  }

  @SuppressLint("MissingPermission")
  private fun resolveDataNetworkType(tm: TelephonyManager): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      when (lastDisplayInfo?.overrideNetworkType) {
        TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA -> return "5G NSA"
        TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> return "5G+"
      }
    }
    if (!hasPhoneStatePermission()) return "Cellular"
    val type = runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) tm.dataNetworkType else @Suppress("DEPRECATION") tm.networkType
    }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
    return when (type) {
      TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
      TelephonyManager.NETWORK_TYPE_LTE -> "LTE (4G)"
      TelephonyManager.NETWORK_TYPE_HSPAP,
      TelephonyManager.NETWORK_TYPE_HSPA,
      TelephonyManager.NETWORK_TYPE_UMTS,
      TelephonyManager.NETWORK_TYPE_HSDPA,
      TelephonyManager.NETWORK_TYPE_HSUPA -> "3G HSPA"
      TelephonyManager.NETWORK_TYPE_EDGE,
      TelephonyManager.NETWORK_TYPE_GPRS -> "2G EDGE"
      else -> "Cellular"
    }
  }

  @SuppressLint("MissingPermission")
  private fun resolveSimSlot(): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !hasPhoneStatePermission()) return null
    return runCatching {
      SubscriptionManager.getSlotIndex(requireNotNull(telephonyManager).subscriptionId)
        .takeIf { it >= 0 }
    }.getOrNull()
  }

  private fun Int.validDbm(): Int? =
    takeIf { it != CellInfo.UNAVAILABLE && it != Int.MAX_VALUE && it in -150..-30 }

  private fun Int.validSinr(): Double? =
    takeIf { it != CellInfo.UNAVAILABLE && it != Int.MAX_VALUE && it in -25..50 }?.toDouble()

  private fun estimateLteBand(earfcn: Int): Int? = when (earfcn) {
    in 0..599 -> 1
    in 1200..1949 -> 3
    in 2400..2649 -> 5
    in 2750..3449 -> 7
    in 3450..3799 -> 8
    in 6150..6449 -> 20
    in 9210..9659 -> 28
    in 37750..38249 -> 38
    in 38650..39649 -> 40
    in 39650..41589 -> 41
    in 41590..43589 -> 42
    else -> null
  }

  private fun estimateNrBand(nrarfcn: Int): Int? = when (nrarfcn) {
    in 620000..653333 -> 78
    in 499200..537999 -> 41
    in 422000..434000 -> 1
    in 361000..376000 -> 3
    in 151600..160600 -> 28
    else -> null
  }
}

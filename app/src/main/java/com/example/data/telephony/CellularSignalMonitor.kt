package com.example.data.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrength
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.core.logging.SinfigLogger
import com.example.core.logging.TraceCategory
import com.example.core.math.SignalMath
import com.example.core.model.NetworkKind
import com.example.core.model.SignalReading
import com.example.core.model.SimSubscriptionInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CellularSignalMonitor(private val context: Context) {

  private val baseTelephonyManager =
    context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
  private val subscriptionManager =
    context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager

  fun hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  fun hasPhoneStatePermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
      PackageManager.PERMISSION_GRANTED

  @SuppressLint("MissingPermission")
  fun getActiveSubscriptions(): List<SimSubscriptionInfo> {
    if (!hasPhoneStatePermission() || subscriptionManager == null) return emptyList()
    return try {
      subscriptionManager.activeSubscriptionInfoList.orEmpty().map { info ->
        SimSubscriptionInfo(
          subscriptionId = info.subscriptionId,
          slotIndex = info.simSlotIndex,
          displayName = info.displayName?.toString()?.takeIf { it.isNotBlank() }
            ?: "SIM ${info.simSlotIndex + 1}",
          carrierName = info.carrierName?.toString().orEmpty(),
        )
      }
    } catch (_: SecurityException) {
      emptyList()
    }
  }

  fun resolveDefaultDataSubscriptionId(): Int? {
    val subId = SubscriptionManager.getDefaultDataSubscriptionId()
    return if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) subId else null
  }

  private fun telephonyForSub(subscriptionId: Int?): TelephonyManager {
    val targetSub = subscriptionId ?: resolveDefaultDataSubscriptionId()
    return if (targetSub != null && targetSub != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
      baseTelephonyManager.createForSubscriptionId(targetSub)
    } else {
      baseTelephonyManager
    }
  }

  @SuppressLint("MissingPermission")
  fun observeSignal(subscriptionId: Int?): Flow<SignalReading> = callbackFlow {
    val tm = telephonyForSub(subscriptionId)
    val mainExecutor = ContextCompat.getMainExecutor(context)
    var latestOverrideNetworkType = TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NONE
    var latestSignalStrength: SignalStrength? = null
    var latestCellInfo: List<CellInfo> = emptyList()
    var lastTraceMs = 0L
    var lastLoggedKey = ""
    var lastPollErrorLogged = -1

    SinfigLogger.info(
      TraceCategory.TELEPHONY,
      "Signal monitor started",
      "subId=${subscriptionId ?: "default"}, fineLoc=${hasLocationPermission()}, phoneState=${hasPhoneStatePermission()}, api=${Build.VERSION.SDK_INT}",
    )

    fun buildAndEmit(sourceTag: String) {
      val reading = parseReading(
        tm = tm,
        signalStrength = latestSignalStrength,
        cellInfoList = latestCellInfo,
        overrideNetworkType = latestOverrideNetworkType,
        sourceTag = sourceTag,
      )
      val now = System.currentTimeMillis()
      val stateKey = "${reading.networkKind.name}:${reading.rsrpDbm}:${reading.sinrDb}:${reading.pci}:${reading.bandLabel}"
      if (stateKey != lastLoggedKey && (now - lastTraceMs >= 900L || reading.pci != null && lastLoggedKey.isEmpty())) {
        lastLoggedKey = stateKey
        lastTraceMs = now
        SinfigLogger.info(
          TraceCategory.TELEPHONY,
          "${reading.networkKind.label} via $sourceTag",
          "rsrp=${reading.rsrpDbm ?: reading.dbmFallback ?: "—"}dBm, sinr=${reading.sinrDb ?: "—"}dB, rsrq=${reading.rsrqDb ?: "—"}dB, band=${reading.bandLabel.ifBlank { "—" }}, pci=${reading.pci ?: "—"}, score=${reading.qualityScore.toInt()}",
        )
      }
      trySend(reading)
    }

    fun triggerCellInfoRefresh() {
      if (!hasLocationPermission()) return
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          tm.requestCellInfoUpdate(
            mainExecutor,
            object : TelephonyManager.CellInfoCallback() {
              override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                latestCellInfo = cellInfo
                lastPollErrorLogged = -1
                buildAndEmit("CellInfo")
              }

              override fun onError(errorCode: Int, detail: Throwable?) {
                if (lastPollErrorLogged != errorCode) {
                  lastPollErrorLogged = errorCode
                  SinfigLogger.warn(
                    TraceCategory.TELEPHONY,
                    "requestCellInfoUpdate error",
                    "code=$errorCode, msg=${detail?.message ?: "throttled/unavailable"}",
                  )
                }
                try {
                  latestCellInfo = tm.allCellInfo.orEmpty()
                } catch (_: SecurityException) {
                }
                buildAndEmit("SignalStrength")
              }
            },
          )
        } else {
          latestCellInfo = tm.allCellInfo.orEmpty()
          buildAndEmit("AllCellInfo")
        }
      } catch (e: SecurityException) {
        SinfigLogger.warn(TraceCategory.TELEPHONY, "CellInfo SecurityException", e.message.orEmpty())
      } catch (e: IllegalStateException) {
        SinfigLogger.warn(TraceCategory.TELEPHONY, "CellInfo IllegalState", e.message.orEmpty())
      }
    }

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        latestSignalStrength = tm.signalStrength
      }
      if (hasLocationPermission()) {
        latestCellInfo = tm.allCellInfo.orEmpty()
      }
      buildAndEmit("Initial")
    } catch (_: SecurityException) {
      buildAndEmit("Permission Needed")
    }

    var callbackRef: Any? = null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val callback = object :
        TelephonyCallback(),
        TelephonyCallback.SignalStrengthsListener,
        TelephonyCallback.CellInfoListener,
        TelephonyCallback.DisplayInfoListener {
        override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
          latestSignalStrength = signalStrength
          buildAndEmit("Modem Live")
        }

        override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
          latestCellInfo = cellInfo
          buildAndEmit("CellInfo Live")
        }

        override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
          latestOverrideNetworkType = telephonyDisplayInfo.overrideNetworkType
          SinfigLogger.info(
            TraceCategory.TELEPHONY,
            "DisplayInfo changed",
            "overrideType=${telephonyDisplayInfo.overrideNetworkType}",
          )
          buildAndEmit("DisplayInfo")
        }
      }
      try {
        tm.registerTelephonyCallback(mainExecutor, callback)
        callbackRef = callback
      } catch (se: SecurityException) {
        SinfigLogger.warn(TraceCategory.TELEPHONY, "Full TelephonyCallback denied, using basic listener", se.message.orEmpty())
        val basicCallback = object :
          TelephonyCallback(),
          TelephonyCallback.SignalStrengthsListener {
          override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
            latestSignalStrength = signalStrength
            buildAndEmit("Modem Live")
          }
        }
        try {
          tm.registerTelephonyCallback(mainExecutor, basicCallback)
          callbackRef = basicCallback
        } catch (_: SecurityException) {
        }
      }
    } else {
      @Suppress("DEPRECATION")
      val listener = object : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
          latestSignalStrength = signalStrength
          buildAndEmit("Legacy Live")
        }

        @Deprecated("Deprecated in Java")
        override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>?) {
          if (cellInfo != null) {
            latestCellInfo = cellInfo
            buildAndEmit("CellInfo Live")
          }
        }
      }
      try {
        @Suppress("DEPRECATION")
        tm.listen(
          listener,
          PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_CELL_INFO,
        )
        callbackRef = listener
      } catch (_: SecurityException) {
      }
    }

    val pollJob = launch {
      while (isActive) {
        triggerCellInfoRefresh()
        delay(1600L)
      }
    }

    awaitClose {
      pollJob.cancel()
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (callbackRef as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
        } else {
          @Suppress("DEPRECATION")
          (callbackRef as? PhoneStateListener)?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
        }
      } catch (_: Exception) {
      }
    }
  }

  private fun parseReading(
    tm: TelephonyManager,
    signalStrength: SignalStrength?,
    cellInfoList: List<CellInfo>,
    overrideNetworkType: Int,
    sourceTag: String,
  ): SignalReading {
    val now = System.currentTimeMillis()
    val operator = runCatching { tm.networkOperatorName.orEmpty() }.getOrDefault("")
      .ifBlank { runCatching { tm.simOperatorName.orEmpty() }.getOrDefault("") }

    val nrCell = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      cellInfoList.filterIsInstance<CellInfoNr>().firstOrNull { it.isRegistered }
        ?: cellInfoList.filterIsInstance<CellInfoNr>().firstOrNull()
    } else null

    val lteCell = cellInfoList.filterIsInstance<CellInfoLte>().firstOrNull { it.isRegistered }

    val nrStrengthFromCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      signalStrength?.cellSignalStrengths?.filterIsInstance<CellSignalStrengthNr>()?.firstOrNull()
    } else null

    val lteStrengthFromCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      signalStrength?.cellSignalStrengths?.filterIsInstance<CellSignalStrengthLte>()?.firstOrNull()
    } else null

    val hasNrFromDisplay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (
      overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA ||
        overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED ||
        overrideNetworkType == 4
      )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (nrCell != null || nrStrengthFromCallback != null)) {
      val nrCellSig = nrCell?.cellSignalStrength as? CellSignalStrengthNr
      val nrIdentity = nrCell?.cellIdentity as? CellIdentityNr

      val ssRsrp = validDbm(nrStrengthFromCallback?.ssRsrp) ?: validDbm(nrCellSig?.ssRsrp)
      val ssRsrq = validDb(nrStrengthFromCallback?.ssRsrq) ?: validDb(nrCellSig?.ssRsrq)
      val ssSinr = validDb(nrStrengthFromCallback?.ssSinr) ?: validDb(nrCellSig?.ssSinr)
      val csiRsrp = validDbm(nrStrengthFromCallback?.csiRsrp) ?: validDbm(nrCellSig?.csiRsrp)
      val csiSinr = validDb(nrStrengthFromCallback?.csiSinr) ?: validDb(nrCellSig?.csiSinr)
      val fallbackDbm = validDbm(nrStrengthFromCallback?.dbm) ?: validDbm(nrCellSig?.dbm)

      val bestRsrp = ssRsrp ?: csiRsrp
      val bestSinr = ssSinr ?: csiSinr

      val nrarfcn = nrIdentity?.nrarfcn?.takeIf { it != Int.MAX_VALUE && it >= 0 }
      val pci = nrIdentity?.pci?.takeIf { it != Int.MAX_VALUE && it >= 0 }
      val tac = nrIdentity?.tac?.takeIf { it != Int.MAX_VALUE && it >= 0 }
      val nci = nrIdentity?.nci?.takeIf { it != Long.MAX_VALUE && it >= 0L }

      val networkKind = when {
        hasNrFromDisplay && lteCell != null -> NetworkKind.NR_NSA
        lteCell == null && nrCell?.isRegistered == true -> NetworkKind.NR_SA
        hasNrFromDisplay -> NetworkKind.NR_NSA
        else -> NetworkKind.NR_SA
      }

      val score = SignalMath.computeQualityScore(
        rsrpDbm = bestRsrp,
        sinrDb = bestSinr,
        rsrqDb = ssRsrq,
        fallbackDbm = fallbackDbm,
      )
      val hasMetrics = bestRsrp != null || fallbackDbm != null

      return SignalReading(
        networkKind = networkKind,
        operatorName = operator,
        rsrpDbm = bestRsrp,
        rsrqDb = ssRsrq,
        sinrDb = bestSinr,
        csiRsrpDbm = csiRsrp,
        csiSinrDb = csiSinr,
        dbmFallback = fallbackDbm,
        arfcn = nrarfcn,
        bandLabel = SignalMath.nrBandFromArfcn(nrarfcn),
        pci = pci,
        tac = tac,
        cellId = nci,
        level = nrStrengthFromCallback?.level ?: nrCellSig?.level ?: 0,
        qualityScore = score,
        tier = SignalMath.classifyTier(score, hasMetrics),
        isRegistered = nrCell?.isRegistered ?: hasMetrics,
        timestampMs = now,
        sourceTag = sourceTag,
      )
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (lteCell != null || lteStrengthFromCallback != null)) {
      val lteCellSig = lteCell?.cellSignalStrength
      val lteIdentity: CellIdentityLte? = lteCell?.cellIdentity

      val rsrp = validDbm(lteStrengthFromCallback?.rsrp) ?: validDbm(lteCellSig?.rsrp)
      val rsrq = validDb(lteStrengthFromCallback?.rsrq) ?: validDb(lteCellSig?.rsrq)
      val rssnr = validDb(lteStrengthFromCallback?.rssnr) ?: validDb(lteCellSig?.rssnr)
      val fallbackDbm = validDbm(lteStrengthFromCallback?.dbm) ?: validDbm(lteCellSig?.dbm)

      val earfcn = lteIdentity?.earfcn?.takeIf { it != Int.MAX_VALUE && it >= 0 }
      val pci = lteIdentity?.pci?.takeIf { it != Int.MAX_VALUE && it >= 0 }
      val tac = lteIdentity?.tac?.takeIf { it != Int.MAX_VALUE && it >= 0 }
      val ci = lteIdentity?.ci?.takeIf { it != Int.MAX_VALUE && it >= 0 }?.toLong()

      val networkKind = if (hasNrFromDisplay) NetworkKind.NR_NSA else NetworkKind.LTE
      val score = SignalMath.computeQualityScore(
        rsrpDbm = rsrp,
        sinrDb = rssnr,
        rsrqDb = rsrq,
        fallbackDbm = fallbackDbm,
      )
      val hasMetrics = rsrp != null || fallbackDbm != null

      return SignalReading(
        networkKind = networkKind,
        operatorName = operator,
        rsrpDbm = rsrp,
        rsrqDb = rsrq,
        sinrDb = rssnr,
        dbmFallback = fallbackDbm,
        arfcn = earfcn,
        bandLabel = SignalMath.lteBandFromEarfcn(earfcn),
        pci = pci,
        tac = tac,
        cellId = ci,
        level = lteStrengthFromCallback?.level ?: lteCellSig?.level ?: 0,
        qualityScore = score,
        tier = SignalMath.classifyTier(score, hasMetrics),
        isRegistered = lteCell?.isRegistered ?: hasMetrics,
        timestampMs = now,
        sourceTag = sourceTag,
      )
    }

    val genericStrength: CellSignalStrength? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      signalStrength?.cellSignalStrengths?.firstOrNull()
    } else null
    val fallbackDbm = validDbm(genericStrength?.dbm)

    val score = SignalMath.computeQualityScore(
      rsrpDbm = null,
      sinrDb = null,
      rsrqDb = null,
      fallbackDbm = fallbackDbm,
    )
    val hasMetrics = fallbackDbm != null

    return SignalReading(
      networkKind = if (hasMetrics) NetworkKind.LEGACY else NetworkKind.NONE,
      operatorName = operator,
      dbmFallback = fallbackDbm,
      level = genericStrength?.level ?: 0,
      qualityScore = score,
      tier = SignalMath.classifyTier(score, hasMetrics),
      isRegistered = hasMetrics,
      timestampMs = now,
      sourceTag = sourceTag,
    )
  }

  private fun validDbm(value: Int?): Int? {
    if (value == null) return null
    if (value == Int.MAX_VALUE || value == CellInfo.UNAVAILABLE) return null
    if (value < -150 || value > -20) return null
    return value
  }

  private fun validDb(value: Int?): Int? {
    if (value == null) return null
    if (value == Int.MAX_VALUE || value == CellInfo.UNAVAILABLE) return null
    if (value < -40 || value > 60) return null
    return value
  }
}

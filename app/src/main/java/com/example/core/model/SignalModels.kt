package com.example.core.model

import androidx.compose.runtime.Immutable

enum class NetworkKind(val label: String) {
  NR_SA("5G SA"),
  NR_NSA("5G NSA"),
  NR_UNKNOWN("5G NR"),
  LTE("4G LTE"),
  LEGACY("3G/2G"),
  NONE("No Signal"),
}

enum class SensorAccuracy(val label: String) {
  HIGH("High"),
  MEDIUM("Fair"),
  LOW("Low"),
  UNRELIABLE("Calibrate"),
}

enum class SignalTier(val label: String) {
  EXCELLENT("Peak Lock"),
  STRONG("Strong"),
  GOOD("Usable"),
  FAIR("Weak"),
  POOR("Dead Zone"),
  NONE("Waiting"),
}

enum class ThemePreference(val label: String) {
  OLED_DARK("OLED Dark"),
  SYSTEM("System"),
  LIGHT("Light"),
}

enum class TickSoundMode(val label: String) {
  LIVE_SIGNAL("Signal Strength"),
  TARGET_ALIGNMENT("Target Lock"),
}

enum class AppDestination {
  FIND,
  SIGNAL,
  SPOTS,
  LOGS,
}

@Immutable
data class SimSubscriptionInfo(
  val subscriptionId: Int,
  val slotIndex: Int,
  val displayName: String,
  val carrierName: String,
)

@Immutable
data class OrientationReading(
  val azimuthDeg: Float = 0f,       // [0, 360) magnetic north clockwise
  val pitchDeg: Float = 0f,         // [-90, 90] Z-axis elevation: 0° flat, +90° upright facing ahead
  val rollDeg: Float = 0f,          // [-180, 180] bank left/right polarization tilt
  val usedUprightRemap: Boolean = false,
  val displayRotationDeg: Int = 0,
  val accuracy: SensorAccuracy = SensorAccuracy.MEDIUM,
  val sensorSource: String = "Initializing",
  val timestampMs: Long = 0L,
  val hasValidReading: Boolean = false,
)

@Immutable
data class SignalReading(
  val networkKind: NetworkKind = NetworkKind.NONE,
  val operatorName: String = "",
  val rsrpDbm: Int? = null,         // SS-RSRP for NR, RSRP for LTE
  val rsrqDb: Int? = null,          // SS-RSRQ / RSRQ
  val sinrDb: Int? = null,          // SS-SINR / RSSNR (critical for Jio 5G speed!)
  val csiRsrpDbm: Int? = null,      // CSI-RSRP when reported by modem
  val csiSinrDb: Int? = null,       // CSI-SINR when reported by modem
  val dbmFallback: Int? = null,
  val arfcn: Int? = null,           // NRARFCN or EARFCN
  val bandLabel: String = "",       // e.g. "n78 (3.5 GHz)" or "n28 (700 MHz)"
  val pci: Int? = null,
  val tac: Int? = null,
  val cellId: Long? = null,         // NCI for NR, CI for LTE
  val level: Int = 0,               // Android 0..4 bars
  val qualityScore: Float = 0f,     // Composite 0..100
  val tier: SignalTier = SignalTier.NONE,
  val isRegistered: Boolean = false,
  val timestampMs: Long = 0L,
  val sourceTag: String = "Modem",
) {
  val hasLiveMetrics: Boolean
    get() = rsrpDbm != null || dbmFallback != null
}

/**
 * 2D planar azimuth sector (5° each, 72 bins) projected as the max/best across all
 * Z-axis elevations at that compass heading, powering the outer 360° heatmap ring.
 */
@Immutable
data class SectorBin(
  val index: Int,                   // 0..71 (5° each)
  val centerAzimuthDeg: Float,
  val bestScore: Float = 0f,
  val avgScore: Float = 0f,
  val bestRsrpDbm: Int? = null,
  val avgRsrpDbm: Float? = null,
  val bestSinrDb: Int? = null,
  val bestRsrqDb: Int? = null,
  val bestPitchDeg: Float = 0f,
  val bestRollDeg: Float = 0f,
  val bandLabel: String = "",
  val pci: Int? = null,
  val networkKind: NetworkKind = NetworkKind.NONE,
  val sampleCount: Int = 0,
  val lastUpdatedMs: Long = 0L,
) {
  val isSampled: Boolean get() = sampleCount > 0
}

/**
 * True 3D spherical cell: (azimuthBin 0..35 [10° each]) × (elevationBin 0..8 [20° each from -90°..+90°]).
 * Accurately separates holding the phone flat vs propped at 45° vs upright at 85° at the SAME heading!
 */
@Immutable
data class VoxelBin(
  val azBin: Int,                   // 0..35 (10° wide)
  val elBin: Int,                   // 0..8 (20° tall covering -90°..+90°)
  val centerAzimuthDeg: Float,
  val centerElevationDeg: Float,
  val bestScore: Float = 0f,
  val avgScore: Float = 0f,
  val bestRsrpDbm: Int? = null,
  val bestSinrDb: Int? = null,
  val bestRsrqDb: Int? = null,
  val bestRollDeg: Float = 0f,
  val bandLabel: String = "",
  val pci: Int? = null,
  val networkKind: NetworkKind = NetworkKind.NONE,
  val sampleCount: Int = 0,
  val lastUpdatedMs: Long = 0L,
) {
  val key: Int get() = azBin * 100 + elBin
}

@Immutable
data class LockTarget(
  val label: String,
  val azimuthDeg: Float,
  val pitchDeg: Float,
  val rollDeg: Float,
  val referenceRsrpDbm: Int?,
  val referenceSinrDb: Int?,
  val referenceScore: Float,
  val bandLabel: String,
  val pci: Int? = null,
  val sampleCount: Int = 1,
  val fromSavedSpotId: Long? = null,
  val isAutoBest: Boolean = true,
)

@Immutable
data class SavedSpot(
  val id: Long = 0L,
  val name: String,
  val azimuthDeg: Float,
  val pitchDeg: Float,
  val rollDeg: Float,
  val rsrpDbm: Int?,
  val sinrDb: Int?,
  val rsrqDb: Int?,
  val qualityScore: Float,
  val bandLabel: String,
  val networkKindLabel: String,
  val operatorName: String,
  val pci: Int?,
  val note: String = "",
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Immutable
data class SpeedProbeResult(
  val isRunning: Boolean = false,
  val latencyMs: Int? = null,
  val downloadMbps: Float? = null,
  val bytesTransferred: Long = 0L,
  val azimuthAtTest: Float? = null,
  val pitchAtTest: Float? = null,
  val rsrpAtTest: Int? = null,
  val sinrAtTest: Int? = null,
  val errorMessage: String? = null,
  val completedAtMs: Long? = null,
)

@Immutable
data class SignalHistoryPoint(
  val timestampMs: Long,
  val rsrpDbm: Int,
  val sinrDb: Int?,
  val score: Float,
  val azimuthDeg: Float,
  val pitchDeg: Float,
)

@Immutable
data class ScanSessionMeta(
  val lastCellId: Long? = null,
  val lastTac: Int? = null,
  val lastPci: Int? = null,
  val lastOperator: String = "",
  val lastUpdatedMs: Long = 0L,
)

@Immutable
data class AppPreferences(
  val hapticsEnabled: Boolean = true,
  val audioTickEnabled: Boolean = true,
  val tickSoundMode: TickSoundMode = TickSoundMode.TARGET_ALIGNMENT,
  val autoResetOnTowerChange: Boolean = false,
  val smoothingAlpha: Float = 0.18f,
  val toleranceDeg: Float = 12f,
  val themePreference: ThemePreference = ThemePreference.OLED_DARK,
  val preferredSubId: Int? = null,
)

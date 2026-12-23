package com.example.core.math

import com.example.core.model.LockTarget
import com.example.core.model.SectorBin
import com.example.core.model.SignalReading
import com.example.core.model.SignalTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object SignalMath {
  const val SECTOR_COUNT = 72
  const val SECTOR_WIDTH_DEG = 360f / SECTOR_COUNT // 5° precision bins

  fun normalizeAzimuth(deg: Float): Float {
    val mod = deg % 360f
    return if (mod < 0f) mod + 360f else mod
  }

  /**
   * Shortest signed angular delta from [currentDeg] to [targetDeg] in [-180, +180].
   * Positive = turn right (clockwise). Negative = turn left (counter-clockwise).
   */
  fun shortestAngleDelta(currentDeg: Float, targetDeg: Float): Float {
    var diff = (targetDeg - currentDeg) % 360f
    if (diff > 180f) diff -= 360f
    if (diff < -180f) diff += 360f
    return diff
  }

  /**
   * Circular exponential low-pass filter using unit vector (sin, cos) blending
   * so heading never snaps or averages incorrectly across the 359° <-> 0° seam.
   */
  fun smoothAngleDeg(previousDeg: Float, rawDeg: Float, alpha: Float): Float {
    val clamped = alpha.coerceIn(0.03f, 1f)
    val prevRad = previousDeg * (PI / 180.0)
    val rawRad = rawDeg * (PI / 180.0)
    val x = (1.0 - clamped) * cos(prevRad) + clamped * cos(rawRad)
    val y = (1.0 - clamped) * sin(prevRad) + clamped * sin(rawRad)
    return normalizeAzimuth((atan2(y, x) * (180.0 / PI)).toFloat())
  }

  fun smoothLinear(previous: Float, raw: Float, alpha: Float): Float {
    val clamped = alpha.coerceIn(0.03f, 1f)
    return previous + (raw - previous) * clamped
  }

  fun cardinalLabel(azimuthDeg: Float): String {
    val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    val index = ((normalizeAzimuth(azimuthDeg) + 11.25f) / 22.5f).toInt() % 16
    return dirs[index]
  }

  fun sectorIndex(azimuthDeg: Float): Int {
    val norm = normalizeAzimuth(azimuthDeg)
    return (norm / SECTOR_WIDTH_DEG).toInt().coerceIn(0, SECTOR_COUNT - 1)
  }

  fun emptySectors(): List<SectorBin> =
    List(SECTOR_COUNT) { idx ->
      SectorBin(
        index = idx,
        centerAzimuthDeg = idx * SECTOR_WIDTH_DEG + SECTOR_WIDTH_DEG / 2f,
      )
    }

  /**
   * Composite cellular quality score (0..100) tuned for real 5G NR / LTE throughput:
   * - 58% RSRP (-125 dBm => 0, -68 dBm => 100)
   * - 30% SINR (-10 dB => 0, +26 dB => 100) — huge predictor of Jio 5G speed!
   * - 12% RSRQ (-20 dB => 0, -4 dB => 100)
   * Gracefully re-weights if SINR or RSRQ is unavailable from the modem.
   */
  fun computeQualityScore(
    rsrpDbm: Int?,
    sinrDb: Int?,
    rsrqDb: Int?,
    fallbackDbm: Int? = null,
  ): Float {
    val effectiveRsrp = rsrpDbm ?: fallbackDbm ?: return 0f
    val rsrpNorm = ((effectiveRsrp + 125f) / 57f).coerceIn(0f, 1f)

    var weightedSum = rsrpNorm * 0.58f
    var totalWeight = 0.58f

    if (sinrDb != null) {
      val sinrNorm = ((sinrDb + 10f) / 36f).coerceIn(0f, 1f)
      weightedSum += sinrNorm * 0.30f
      totalWeight += 0.30f
    }
    if (rsrqDb != null) {
      val rsrqNorm = ((rsrqDb + 20f) / 16f).coerceIn(0f, 1f)
      weightedSum += rsrqNorm * 0.12f
      totalWeight += 0.12f
    }

    return ((weightedSum / totalWeight) * 100f).coerceIn(0f, 100f)
  }

  fun classifyTier(score: Float, hasMetrics: Boolean): SignalTier {
    if (!hasMetrics) return SignalTier.NONE
    return when {
      score >= 78f -> SignalTier.EXCELLENT
      score >= 62f -> SignalTier.STRONG
      score >= 46f -> SignalTier.GOOD
      score >= 28f -> SignalTier.FAIR
      else -> SignalTier.POOR
    }
  }

  /**
   * Updates the 5° azimuth sector bin corresponding to [azimuthDeg] with a fresh
   * reading, keeping running EMA average AND the best peak pose (pitch, roll).
   */
  fun recordIntoSector(
    sectors: List<SectorBin>,
    azimuthDeg: Float,
    pitchDeg: Float,
    rollDeg: Float,
    reading: SignalReading,
  ): List<SectorBin> {
    if (!reading.hasLiveMetrics) return sectors
    val idx = sectorIndex(azimuthDeg)
    val prev = sectors[idx]
    val newCount = prev.sampleCount + 1
    val rsrp = reading.rsrpDbm ?: reading.dbmFallback
    val blendWeight = if (prev.sampleCount == 0) 1f else (1f / newCount.coerceAtMost(8))

    val newAvgScore = if (prev.sampleCount == 0) reading.qualityScore
    else prev.avgScore + (reading.qualityScore - prev.avgScore) * blendWeight

    val newAvgRsrp = when {
      rsrp == null -> prev.avgRsrpDbm
      prev.avgRsrpDbm == null -> rsrp.toFloat()
      else -> prev.avgRsrpDbm + (rsrp - prev.avgRsrpDbm) * blendWeight
    }

    val isNewBest = prev.sampleCount == 0 || reading.qualityScore >= prev.bestScore
    val updated = prev.copy(
      bestScore = if (isNewBest) reading.qualityScore else prev.bestScore,
      avgScore = newAvgScore,
      bestRsrpDbm = if (isNewBest) rsrp ?: prev.bestRsrpDbm else prev.bestRsrpDbm,
      avgRsrpDbm = newAvgRsrp,
      bestSinrDb = if (isNewBest) reading.sinrDb ?: prev.bestSinrDb else prev.bestSinrDb,
      bestRsrqDb = if (isNewBest) reading.rsrqDb ?: prev.bestRsrqDb else prev.bestRsrqDb,
      bestPitchDeg = if (isNewBest) pitchDeg else prev.bestPitchDeg,
      bestRollDeg = if (isNewBest) rollDeg else prev.bestRollDeg,
      bandLabel = if (isNewBest && reading.bandLabel.isNotBlank()) reading.bandLabel else prev.bandLabel,
      pci = if (isNewBest && reading.pci != null) reading.pci else prev.pci,
      networkKind = if (isNewBest) reading.networkKind else prev.networkKind,
      sampleCount = newCount,
      lastUpdatedMs = reading.timestampMs,
    )

    val copy = sectors.toMutableList()
    copy[idx] = updated
    return copy
  }

  /**
   * Finds the highest-confidence peak direction across scanned sectors.
   * Uses a 3-bin Gaussian-like neighbor smoothing so a single noisy spike
   * doesn't beat a genuinely wide, consistent signal lobe!
   */
  fun findBestPeakTarget(sectors: List<SectorBin>): LockTarget? {
    val sampled = sectors.filter { it.isSampled }
    if (sampled.isEmpty()) return null

    var bestSector: SectorBin = sampled.first()
    var bestWeighted = -1f

    for (bin in sampled) {
      val left = sectors[(bin.index - 1 + SECTOR_COUNT) % SECTOR_COUNT]
      val right = sectors[(bin.index + 1) % SECTOR_COUNT]
      val selfMetric = bin.avgScore * 0.65f + bin.bestScore * 0.35f
      var sum = selfMetric * 0.6f
      var weight = 0.6f
      if (left.isSampled) {
        sum += (left.avgScore * 0.65f + left.bestScore * 0.35f) * 0.2f
        weight += 0.2f
      }
      if (right.isSampled) {
        sum += (right.avgScore * 0.65f + right.bestScore * 0.35f) * 0.2f
        weight += 0.2f
      }
      // Subtle bonus for multi-sample stability
      val stabilityBonus = (bin.sampleCount.coerceAtMost(5) - 1) * 0.4f
      val candidateScore = (sum / weight) + stabilityBonus
      if (candidateScore > bestWeighted) {
        bestWeighted = candidateScore
        bestSector = bin
      }
    }

    return LockTarget(
      label = "Peak · ${bestSector.centerAzimuthDeg.roundToInt()}° ${cardinalLabel(bestSector.centerAzimuthDeg)}",
      azimuthDeg = bestSector.centerAzimuthDeg,
      pitchDeg = bestSector.bestPitchDeg,
      rollDeg = bestSector.bestRollDeg,
      referenceRsrpDbm = bestSector.bestRsrpDbm,
      referenceSinrDb = bestSector.bestSinrDb,
      referenceScore = bestSector.bestScore,
      bandLabel = bestSector.bandLabel,
    )
  }

  /**
   * Computes alignment factor in [0f, 1f] combining azimuth delta + pitch/roll delta.
   * 1.0 = dead center on both compass direction and phone angle!
   */
  fun alignmentFactor(
    currentAzimuth: Float,
    currentPitch: Float,
    currentRoll: Float,
    target: LockTarget,
    toleranceDeg: Float,
  ): Float {
    val azDelta = abs(shortestAngleDelta(currentAzimuth, target.azimuthDeg))
    val pitchDelta = abs(currentPitch - target.pitchDeg)
    val rollDelta = abs(shortestAngleDelta(currentRoll, target.rollDeg)).coerceAtMost(90f)
    val combinedError = azDelta * 0.72f + pitchDelta * 0.20f + rollDelta * 0.08f
    val normalized = 1f - (combinedError / (toleranceDeg * 5f)).coerceIn(0f, 1f)
    return normalized
  }

  /**
   * Resolves human-readable 5G NR band from NRARFCN (covers Indian Jio/Airtel 5G bands
   * like n78 3.5GHz, n28 700MHz, n77, n41, n40, n3, n1, n258 mmWave).
   */
  fun nrBandFromArfcn(nrarfcn: Int?): String {
    if (nrarfcn == null || nrarfcn < 0) return ""
    return when (nrarfcn) {
      in 151600..160600 -> "n28 (700 MHz)"
      in 361000..376000 -> "n3 (1800 MHz)"
      in 422000..434000 -> "n1 (2100 MHz)"
      in 460000..480000 -> "n40 (2300 MHz)"
      in 499200..537999 -> "n41 (2500 MHz)"
      in 620000..653333 -> "n78 (3.5 GHz)"
      in 620000..680000 -> "n77 (3.7 GHz)"
      in 2016667..2070833 -> "n258 (26 GHz)"
      else -> "NR $nrarfcn"
    }
  }

  /**
   * Resolves common LTE band from EARFCN (covers Jio/Airtel India LTE bands B1, B3, B5, B8, B40, B41).
   */
  fun lteBandFromEarfcn(earfcn: Int?): String {
    if (earfcn == null || earfcn < 0) return ""
    return when (earfcn) {
      in 0..599 -> "B1 (2100 MHz)"
      in 1200..1949 -> "B3 (1800 MHz)"
      in 2400..2649 -> "B5 (850 MHz)"
      in 3450..3799 -> "B8 (900 MHz)"
      in 38650..39649 -> "B40 (2300 MHz)"
      in 39650..41589 -> "B41 (2500 MHz)"
      in 9210..9659 -> "B28 (700 MHz)"
      else -> "LTE $earfcn"
    }
  }
}

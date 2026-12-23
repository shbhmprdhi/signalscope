package com.example.core.math

import com.example.core.model.LockTarget
import com.example.core.model.SectorBin
import com.example.core.model.SignalReading
import com.example.core.model.SignalTier
import com.example.core.model.VoxelBin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object SignalMath {
  const val SECTOR_COUNT = 72
  const val SECTOR_WIDTH_DEG = 360f / SECTOR_COUNT // 5° planar ring bins

  // True 3D spherical voxel grid: 36 azimuth (10° wide) × 9 elevation (20° tall covering -90°..+90°)
  const val VOXEL_AZ_BINS = 36
  const val VOXEL_AZ_WIDTH_DEG = 360f / VOXEL_AZ_BINS // 10°
  const val VOXEL_EL_BINS = 9
  const val VOXEL_EL_WIDTH_DEG = 180f / VOXEL_EL_BINS // 20°
  const val TOTAL_VOXELS = VOXEL_AZ_BINS * VOXEL_EL_BINS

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

  fun elevationLabel(pitchDeg: Float): String = when {
    pitchDeg >= 72f -> "Upright"
    pitchDeg >= 38f -> "Tilted Up"
    pitchDeg >= 12f -> "Angled"
    pitchDeg > -12f -> "Flat"
    pitchDeg > -45f -> "Face Down"
    else -> "Inverted"
  }

  fun sectorIndex(azimuthDeg: Float): Int {
    val norm = normalizeAzimuth(azimuthDeg)
    return (norm / SECTOR_WIDTH_DEG).toInt().coerceIn(0, SECTOR_COUNT - 1)
  }

  fun voxelAzIndex(azimuthDeg: Float): Int {
    val norm = normalizeAzimuth(azimuthDeg)
    return (norm / VOXEL_AZ_WIDTH_DEG).toInt().coerceIn(0, VOXEL_AZ_BINS - 1)
  }

  fun voxelElIndex(pitchDeg: Float): Int {
    val shifted = (pitchDeg.coerceIn(-90f, 89.99f) + 90f)
    return (shifted / VOXEL_EL_WIDTH_DEG).toInt().coerceIn(0, VOXEL_EL_BINS - 1)
  }

  fun voxelKey(azBin: Int, elBin: Int): Int = azBin * 100 + elBin

  fun voxelCenterAz(azBin: Int): Float = azBin * VOXEL_AZ_WIDTH_DEG + VOXEL_AZ_WIDTH_DEG / 2f

  fun voxelCenterEl(elBin: Int): Float = -90f + elBin * VOXEL_EL_WIDTH_DEG + VOXEL_EL_WIDTH_DEG / 2f

  fun emptySectors(): List<SectorBin> =
    List(SECTOR_COUNT) { idx ->
      SectorBin(
        index = idx,
        centerAzimuthDeg = idx * SECTOR_WIDTH_DEG + SECTOR_WIDTH_DEG / 2f,
      )
    }

  /**
   * Projects a restored/updated 3D voxel map down onto the 72-sector planar radar ring
   * so both the outer 2D ring and the full 3D sphere heatmap stay perfectly in sync!
   */
  fun projectVoxelsToSectors(voxels: Map<Int, VoxelBin>): List<SectorBin> {
    val mutable = emptySectors().toMutableList()
    for (voxel in voxels.values) {
      if (voxel.sampleCount <= 0) continue
      // Each 10° voxel covers two adjacent 5° ring sectors for crisp visual continuity
      val startSector = (voxel.azBin * 2).coerceIn(0, SECTOR_COUNT - 2)
      for (offset in 0..1) {
        val idx = startSector + offset
        val existing = mutable[idx]
        val better = !existing.isSampled || voxel.bestScore >= existing.bestScore
        val totalSamples = existing.sampleCount + voxel.sampleCount
        val mergedAvg = if (!existing.isSampled) voxel.avgScore
        else ((existing.avgScore * existing.sampleCount) + (voxel.avgScore * voxel.sampleCount)) / totalSamples
        mutable[idx] = existing.copy(
          bestScore = if (better) voxel.bestScore else existing.bestScore,
          avgScore = mergedAvg,
          bestRsrpDbm = if (better) voxel.bestRsrpDbm ?: existing.bestRsrpDbm else existing.bestRsrpDbm,
          avgRsrpDbm = if (better) voxel.bestRsrpDbm?.toFloat() ?: existing.avgRsrpDbm else existing.avgRsrpDbm,
          bestSinrDb = if (better) voxel.bestSinrDb ?: existing.bestSinrDb else existing.bestSinrDb,
          bestRsrqDb = if (better) voxel.bestRsrqDb ?: existing.bestRsrqDb else existing.bestRsrqDb,
          bestPitchDeg = if (better) voxel.centerElevationDeg else existing.bestPitchDeg,
          bestRollDeg = if (better) voxel.bestRollDeg else existing.bestRollDeg,
          bandLabel = if (better && voxel.bandLabel.isNotBlank()) voxel.bandLabel else existing.bandLabel,
          pci = if (better && voxel.pci != null) voxel.pci else existing.pci,
          networkKind = if (better) voxel.networkKind else existing.networkKind,
          sampleCount = totalSamples,
          lastUpdatedMs = maxOf(existing.lastUpdatedMs, voxel.lastUpdatedMs),
        )
      }
    }
    return mutable
  }

  /**
   * Composite cellular quality score (0..100) tuned for real 5G NR / LTE throughput:
   * - 58% RSRP (-125 dBm => 0, -68 dBm => 100)
   * - 30% SINR (-10 dB => 0, +26 dB => 100) — huge predictor of Jio 5G speed!
   * - 12% RSRQ (-20 dB => 0, -4 dB => 100)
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
   * Records a fresh cellular reading into the exact 3D (azimuth, elevation) spherical voxel,
   * preserving running EMA average + peak pose (roll polarization) + modem metadata.
   */
  fun recordIntoVoxel(
    voxels: Map<Int, VoxelBin>,
    azimuthDeg: Float,
    pitchDeg: Float,
    rollDeg: Float,
    reading: SignalReading,
  ): Pair<Map<Int, VoxelBin>, VoxelBin> {
    val azBin = voxelAzIndex(azimuthDeg)
    val elBin = voxelElIndex(pitchDeg)
    val key = voxelKey(azBin, elBin)
    val prev = voxels[key]
    val rsrp = reading.rsrpDbm ?: reading.dbmFallback

    val updated = if (prev == null) {
      VoxelBin(
        azBin = azBin,
        elBin = elBin,
        centerAzimuthDeg = voxelCenterAz(azBin),
        centerElevationDeg = pitchDeg,
        bestScore = reading.qualityScore,
        avgScore = reading.qualityScore,
        bestRsrpDbm = rsrp,
        bestSinrDb = reading.sinrDb,
        bestRsrqDb = reading.rsrqDb,
        bestRollDeg = rollDeg,
        bandLabel = reading.bandLabel,
        pci = reading.pci,
        networkKind = reading.networkKind,
        sampleCount = 1,
        lastUpdatedMs = reading.timestampMs,
      )
    } else {
      val newCount = prev.sampleCount + 1
      val blend = 1f / newCount.coerceAtMost(8)
      val newAvg = prev.avgScore + (reading.qualityScore - prev.avgScore) * blend
      val isNewBest = reading.qualityScore >= prev.bestScore
      prev.copy(
        centerElevationDeg = if (isNewBest) pitchDeg else prev.centerElevationDeg,
        bestScore = if (isNewBest) reading.qualityScore else prev.bestScore,
        avgScore = newAvg,
        bestRsrpDbm = if (isNewBest) rsrp ?: prev.bestRsrpDbm else prev.bestRsrpDbm,
        bestSinrDb = if (isNewBest) reading.sinrDb ?: prev.bestSinrDb else prev.bestSinrDb,
        bestRsrqDb = if (isNewBest) reading.rsrqDb ?: prev.bestRsrqDb else prev.bestRsrqDb,
        bestRollDeg = if (isNewBest) rollDeg else prev.bestRollDeg,
        bandLabel = if (isNewBest && reading.bandLabel.isNotBlank()) reading.bandLabel else prev.bandLabel,
        pci = if (isNewBest && reading.pci != null) reading.pci else prev.pci,
        networkKind = if (isNewBest) reading.networkKind else prev.networkKind,
        sampleCount = newCount,
        lastUpdatedMs = reading.timestampMs,
      )
    }

    val nextMap = voxels.toMutableMap()
    nextMap[key] = updated
    return nextMap to updated
  }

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
   * Finds the highest-confidence 3D peak voxel across azimuth AND elevation (Z-axis),
   * using neighbor smoothing across adjacent azimuth & elevation voxels so a single
   * transient modem spike doesn't falsely beat a true, repeatable high-speed beam!
   */
  fun findBestPeakFromVoxels(voxels: Map<Int, VoxelBin>): LockTarget? {
    if (voxels.isEmpty()) return null
    var bestVoxel: VoxelBin? = null
    var bestWeighted = -1f

    for (v in voxels.values) {
      if (v.sampleCount <= 0) continue
      val selfMetric = v.avgScore * 0.60f + v.bestScore * 0.40f
      var sum = selfMetric * 0.56f
      var weight = 0.56f

      val neighbors = listOf(
        voxelKey((v.azBin - 1 + VOXEL_AZ_BINS) % VOXEL_AZ_BINS, v.elBin),
        voxelKey((v.azBin + 1) % VOXEL_AZ_BINS, v.elBin),
        voxelKey(v.azBin, (v.elBin - 1).coerceAtLeast(0)),
        voxelKey(v.azBin, (v.elBin + 1).coerceAtMost(VOXEL_EL_BINS - 1)),
      )
      for (nKey in neighbors) {
        if (nKey == v.key) continue
        val n = voxels[nKey] ?: continue
        sum += (n.avgScore * 0.60f + n.bestScore * 0.40f) * 0.11f
        weight += 0.11f
      }
      val stabilityBonus = (v.sampleCount.coerceAtMost(6) - 1) * 0.55f
      val candidateScore = (sum / weight) + stabilityBonus

      if (candidateScore > bestWeighted) {
        bestWeighted = candidateScore
        bestVoxel = v
      }
    }

    val win = bestVoxel ?: return null
    return LockTarget(
      label = "${win.centerAzimuthDeg.roundToInt()}° ${cardinalLabel(win.centerAzimuthDeg)} · ${win.centerElevationDeg.roundToInt()}°",
      azimuthDeg = win.centerAzimuthDeg,
      pitchDeg = win.centerElevationDeg,
      rollDeg = win.bestRollDeg,
      referenceRsrpDbm = win.bestRsrpDbm,
      referenceSinrDb = win.bestSinrDb,
      referenceScore = win.bestScore,
      bandLabel = win.bandLabel,
      pci = win.pci,
      sampleCount = win.sampleCount,
      isAutoBest = true,
    )
  }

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
      pci = bestSector.pci,
      sampleCount = bestSector.sampleCount,
      isAutoBest = true,
    )
  }

  /**
   * Determines whether a newly computed auto-peak should replace the current locked best,
   * using hysteresis so tiny modem noise doesn't cause jittery jumps while genuine better
   * directions/angles upgrade immediately!
   */
  fun shouldUpgradeAutoPeak(current: LockTarget?, candidate: LockTarget?): Boolean {
    if (candidate == null) return false
    if (current == null || current.fromSavedSpotId != null) return true
    val azMoved = abs(shortestAngleDelta(current.azimuthDeg, candidate.azimuthDeg))
    val elMoved = abs(current.pitchDeg - candidate.pitchDeg)
    // Same beam/voxel: always refresh metadata smoothly
    if (azMoved <= 12f && elMoved <= 16f) return true
    // Different direction/elevation: require genuine improvement (+2.0 score or +3 dB better RSRP)
    val scoreBeat = candidate.referenceScore >= current.referenceScore + 2.0f
    val rsrpBeat = (candidate.referenceRsrpDbm != null && current.referenceRsrpDbm != null &&
      candidate.referenceRsrpDbm >= current.referenceRsrpDbm + 3)
    return scoreBeat || rsrpBeat
  }

  /**
   * Computes true 3D spherical alignment factor in [0f, 1f] combining azimuth delta,
   * Z-axis elevation (pitch) delta, and roll polarization delta.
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
    val combinedError = azDelta * 0.62f + pitchDelta * 0.28f + rollDelta * 0.10f
    return (1f - (combinedError / (toleranceDeg * 5.2f)).coerceIn(0f, 1f)).coerceIn(0f, 1f)
  }

  /**
   * Resolves human-readable 5G NR band from NRARFCN (covers Jio/Airtel 5G bands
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

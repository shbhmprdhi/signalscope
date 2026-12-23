package com.example

import com.example.core.math.SignalMath
import com.example.core.model.NetworkKind
import com.example.core.model.SignalReading
import com.example.core.model.SignalTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalMathTest {

  @Test
  fun shortestAngleDelta_wrapsAcrossNorthCorrectly() {
    assertEquals(2f, SignalMath.shortestAngleDelta(359f, 1f), 0.01f)
    assertEquals(-2f, SignalMath.shortestAngleDelta(1f, 359f), 0.01f)
    assertEquals(90f, SignalMath.shortestAngleDelta(270f, 0f), 0.01f)
    assertEquals(-90f, SignalMath.shortestAngleDelta(0f, 270f), 0.01f)
  }

  @Test
  fun smoothAngleDeg_blendsAcrossZeroBoundaryWithoutFlip() {
    val smoothed = SignalMath.smoothAngleDeg(previousDeg = 358f, rawDeg = 2f, alpha = 0.5f)
    assertTrue("Expected near 0°, got $smoothed", smoothed < 1f || smoothed > 359f)
  }

  @Test
  fun qualityScore_balancesRsrpAndSinrFor5GSpeed() {
    val strongClean = SignalMath.computeQualityScore(rsrpDbm = -75, sinrDb = 24, rsrqDb = -6)
    val strongNoisy = SignalMath.computeQualityScore(rsrpDbm = -75, sinrDb = -2, rsrqDb = -16)
    assertTrue("Clean SINR should beat noisy signal ($strongClean vs $strongNoisy)", strongClean > strongNoisy)
    assertEquals(SignalTier.EXCELLENT, SignalMath.classifyTier(strongClean, hasMetrics = true))
  }

  @Test
  fun findBestPeakTarget_identifiesStrongestLobeAndPose() {
    var sectors = SignalMath.emptySectors()
    val weakReading = SignalReading(
      networkKind = NetworkKind.NR_SA,
      rsrpDbm = -110,
      sinrDb = 0,
      rsrqDb = -15,
      qualityScore = SignalMath.computeQualityScore(-110, 0, -15),
      bandLabel = "n28 (700 MHz)",
      timestampMs = 1L,
    )
    val strongReading = SignalReading(
      networkKind = NetworkKind.NR_SA,
      rsrpDbm = -72,
      sinrDb = 22,
      rsrqDb = -6,
      qualityScore = SignalMath.computeQualityScore(-72, 22, -6),
      bandLabel = "n78 (3.5 GHz)",
      timestampMs = 2L,
    )

    sectors = SignalMath.recordIntoSector(sectors, 10f, 15f, 0f, weakReading)
    sectors = SignalMath.recordIntoSector(sectors, 142f, 52f, -4f, strongReading)
    sectors = SignalMath.recordIntoSector(sectors, 147f, 54f, -3f, strongReading)

    val peak = SignalMath.findBestPeakTarget(sectors)
    assertNotNull(peak)
    assertTrue("Peak azimuth should be near 142-147°, got ${peak!!.azimuthDeg}", peak.azimuthDeg in 140f..150f)
    assertEquals("n78 (3.5 GHz)", peak.bandLabel)
  }

  @Test
  fun nrBandFromArfcn_detectsIndianJio5GBands() {
    assertEquals("n78 (3.5 GHz)", SignalMath.nrBandFromArfcn(634080))
    assertEquals("n28 (700 MHz)", SignalMath.nrBandFromArfcn(154590))
    assertEquals("B40 (2300 MHz)", SignalMath.lteBandFromEarfcn(38950))
  }
}

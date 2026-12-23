package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.core.math.SignalMath
import com.example.core.model.LockTarget
import com.example.core.model.SectorBin
import com.example.core.model.SignalHistoryPoint
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldLight
import com.example.ui.theme.signalQualityColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 360° Polar Antenna Radiation Pattern Plot showing measured cellular quality
 * across all azimuth sectors (0°..360° North-up fixed frame).
 */
@Composable
fun PolarSignalChart(
  sectors: List<SectorBin>,
  currentAzimuthDeg: Float,
  target: LockTarget?,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val primary = if (isDark) SignalEmerald else SignalEmeraldLight
  val gridColor = if (isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.11f)
  val labelColor = if (isDark) android.graphics.Color.argb(190, 200, 220, 214)
  else android.graphics.Color.argb(200, 20, 42, 36)

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .aspectRatio(1f)
      .semantics { contentDescription = "360 degree polar signal pattern chart" },
  ) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val maxR = size.minDimension * 0.42f

    // Concentric quality rings (25%, 50%, 75%, 100%)
    listOf(0.25f, 0.50f, 0.75f, 1f).forEach { frac ->
      drawCircle(
        color = gridColor,
        radius = maxR * frac,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )
    }

    // Radial spokes every 45°
    for (deg in 0 until 360 step 45) {
      val rad = (deg - 90f) * PI / 180.0
      val end = Offset(center.x + (cos(rad) * maxR).toFloat(), center.y + (sin(rad) * maxR).toFloat())
      drawLine(color = gridColor, start = center, end = end, strokeWidth = 1.dp.toPx())
    }

    // Cardinal labels (N/E/S/W)
    listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W").forEach { (deg, txt) ->
      val rad = (deg - 90f) * PI / 180.0
      val tx = center.x + (cos(rad) * (maxR + 18.dp.toPx())).toFloat()
      val ty = center.y + (sin(rad) * (maxR + 18.dp.toPx())).toFloat()
      drawContext.canvas.nativeCanvas.apply {
        val p = android.graphics.Paint().apply {
          isAntiAlias = true
          textAlign = android.graphics.Paint.Align.CENTER
          textSize = 12.dp.toPx()
          color = labelColor
          typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        drawText(txt, tx, ty + p.textSize * 0.35f, p)
      }
    }

    // Filled polygon connecting sampled sectors
    val sampled = sectors.filter { it.isSampled }
    if (sampled.size >= 2) {
      val lobePath = Path()
      sampled.forEachIndexed { idx, bin ->
        val scoreFrac = (bin.avgScore / 100f).coerceIn(0.08f, 1f)
        val r = maxR * scoreFrac
        val rad = (bin.centerAzimuthDeg - 90f) * PI / 180.0
        val pt = Offset(center.x + (cos(rad) * r).toFloat(), center.y + (sin(rad) * r).toFloat())
        if (idx == 0) lobePath.moveTo(pt.x, pt.y) else lobePath.lineTo(pt.x, pt.y)
      }
      if (sampled.size >= 3) lobePath.close()

      drawPath(
        path = lobePath,
        brush = Brush.radialGradient(
          colors = listOf(primary.copy(alpha = 0.08f), primary.copy(alpha = 0.34f)),
          center = center,
          radius = maxR,
        ),
      )
      drawPath(
        path = lobePath,
        color = primary,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
      )
    }

    // Individual sector sample dots
    for (bin in sampled) {
      val scoreFrac = (bin.bestScore / 100f).coerceIn(0.08f, 1f)
      val r = maxR * scoreFrac
      val rad = (bin.centerAzimuthDeg - 90f) * PI / 180.0
      val pt = Offset(center.x + (cos(rad) * r).toFloat(), center.y + (sin(rad) * r).toFloat())
      drawCircle(
        color = signalQualityColor(bin.bestScore, isDark),
        radius = 3.2.dp.toPx(),
        center = pt,
      )
    }

    // Target peak vector ray
    if (target != null) {
      val rad = (target.azimuthDeg - 90f) * PI / 180.0
      val tip = Offset(center.x + (cos(rad) * maxR).toFloat(), center.y + (sin(rad) * maxR).toFloat())
      drawLine(
        color = SignalAmber,
        start = center,
        end = tip,
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
      )
      drawCircle(color = SignalAmber, radius = 5.dp.toPx(), center = tip)
    }

    // Current phone heading ray
    val curRad = (currentAzimuthDeg - 90f) * PI / 180.0
    val curTip = Offset(center.x + (cos(curRad) * maxR * 0.92f).toFloat(), center.y + (sin(curRad) * maxR * 0.92f).toFloat())
    drawLine(
      color = SignalCyan,
      start = center,
      end = curTip,
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
    drawCircle(color = SignalCyan, radius = 4.5.dp.toPx(), center = curTip)
    drawCircle(color = primary, radius = 3.5.dp.toPx(), center = center)
  }
}

/**
 * Scrolling RSRP (dBm) history line chart so users can inspect modem stability
 * and verify jitter / fade over time.
 */
@Composable
fun SignalSparklineChart(
  history: List<SignalHistoryPoint>,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val lineColor = if (isDark) SignalEmerald else SignalEmeraldLight
  val gridColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
  val emptyColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)

  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(116.dp)
      .semantics { contentDescription = "Recent signal strength history chart" },
  ) {
    // Horizontal reference guides (-65, -90, -115 dBm)
    listOf(0.12f, 0.5f, 0.88f).forEach { frac ->
      val y = size.height * frac
      drawLine(
        color = gridColor,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1.dp.toPx(),
      )
    }

    if (history.size < 2) {
      drawLine(
        color = emptyColor,
        start = Offset(0f, size.height * 0.5f),
        end = Offset(size.width, size.height * 0.5f),
        strokeWidth = 1.5.dp.toPx(),
      )
      return@Canvas
    }

    val minDbm = -125f
    val maxDbm = -60f
    val range = maxDbm - minDbm
    val stepX = size.width / (history.size - 1).coerceAtLeast(1)

    val linePath = Path()
    val fillPath = Path()

    history.forEachIndexed { idx, pt ->
      val x = idx * stepX
      val norm = ((pt.rsrpDbm - minDbm) / range).coerceIn(0f, 1f)
      val y = size.height - norm * (size.height * 0.84f) - size.height * 0.08f
      if (idx == 0) {
        linePath.moveTo(x, y)
        fillPath.moveTo(x, size.height)
        fillPath.lineTo(x, y)
      } else {
        linePath.lineTo(x, y)
        fillPath.lineTo(x, y)
      }
    }
    fillPath.lineTo((history.size - 1) * stepX, size.height)
    fillPath.close()

    drawPath(
      path = fillPath,
      brush = Brush.verticalGradient(
        colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
      ),
    )
    drawPath(
      path = linePath,
      color = lineColor,
      style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
    )

    // Latest sample dot
    val last = history.last()
    val lastNorm = ((last.rsrpDbm - minDbm) / range).coerceIn(0f, 1f)
    val lastY = size.height - lastNorm * (size.height * 0.84f) - size.height * 0.08f
    drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(size.width, lastY))
  }
}

/**
 * Compact bearing thumbnail displayed on each saved spot card.
 */
@Composable
fun MiniCompassBadge(
  bearingDeg: Float,
  qualityScore: Float,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val accent = signalQualityColor(qualityScore, isDark)
  val ringColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

  Canvas(
    modifier = modifier
      .size(52.dp)
      .semantics {
        contentDescription = "Saved spot bearing ${bearingDeg.toInt()} degrees ${SignalMath.cardinalLabel(bearingDeg)}"
      },
  ) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = size.minDimension * 0.44f
    drawCircle(color = accent.copy(alpha = 0.12f), radius = r, center = c)
    drawCircle(color = ringColor, radius = r, center = c, style = Stroke(width = 1.2.dp.toPx()))
    // Cardinal tiny ticks
    for (deg in 0 until 360 step 90) {
      val rad = (deg - 90f) * PI / 180.0
      val p1 = Offset(c.x + (cos(rad) * r).toFloat(), c.y + (sin(rad) * r).toFloat())
      val p2 = Offset(c.x + (cos(rad) * (r - 4.dp.toPx())).toFloat(), c.y + (sin(rad) * (r - 4.dp.toPx())).toFloat())
      drawLine(color = ringColor, start = p1, end = p2, strokeWidth = 1.2.dp.toPx())
    }
    rotate(degrees = bearingDeg, pivot = c) {
      val needle = Path().apply {
        moveTo(c.x, c.y - r * 0.78f)
        lineTo(c.x - 5.dp.toPx(), c.y + 4.dp.toPx())
        lineTo(c.x, c.y)
        lineTo(c.x + 5.dp.toPx(), c.y + 4.dp.toPx())
        close()
      }
      drawPath(path = needle, color = accent)
    }
    drawCircle(color = accent, radius = 2.5.dp.toPx(), center = c)
  }
}

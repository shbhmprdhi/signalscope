package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.math.SignalMath
import com.example.core.model.LockTarget
import com.example.core.model.OrientationReading
import com.example.core.model.SectorBin
import com.example.core.model.SignalReading
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldLight
import com.example.ui.theme.signalQualityColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Signature Apple Find My inspired 360° Precision Radar Dome.
 * Displays:
 * - Atmospheric radial pulse aura that shifts from slate/amber -> radiant emerald on peak lock
 * - 72-sector (5°) live cellular signal heatmap ring rotating relative to current phone heading
 * - Precision bearing guide arrow pointing toward the peak/locked azimuth
 * - Dual-axis inner tilt/pitch bubble level so users match both compass direction AND exact angle
 */
@Composable
fun PrecisionRadarDome(
  orientation: OrientationReading,
  signal: SignalReading,
  sectors: List<SectorBin>,
  target: LockTarget?,
  isLockedManually: Boolean,
  isAligned: Boolean,
  toleranceDeg: Float,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val primaryAccent = if (isDark) SignalEmerald else SignalEmeraldLight

  val azDelta = target?.let { SignalMath.shortestAngleDelta(orientation.azimuthDeg, it.azimuthDeg) }
  val pitchDelta = target?.let { it.pitchDeg - orientation.pitchDeg } ?: 0f
  val rollDelta = target?.let { SignalMath.shortestAngleDelta(orientation.rollDeg, it.rollDeg) } ?: 0f

  val targetColor by animateColorAsState(
    targetValue = when {
      isAligned -> primaryAccent
      signal.hasLiveMetrics -> signalQualityColor(signal.qualityScore, isDark)
      else -> MaterialTheme.colorScheme.outline
    },
    animationSpec = tween(320),
    label = "accentColor",
  )

  val smoothAzDelta by animateFloatAsState(
    targetValue = azDelta ?: 0f,
    animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
    label = "azDelta",
  )

  val infinite = rememberInfiniteTransition(label = "radarPulse")
  val pulseFraction by infinite.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = if (isAligned) 1500 else 2800, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "pulseFrac",
  )
  val sweepAngle by infinite.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 5200, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "sweep",
  )

  val surfaceTrackColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
  val tickColor = if (isDark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.28f)
  val labelTextColor = if (isDark) android.graphics.Color.argb(210, 225, 240, 234)
  else android.graphics.Color.argb(215, 16, 40, 34)
  val northColor = if (isDark) android.graphics.Color.rgb(255, 94, 108) else android.graphics.Color.rgb(211, 47, 68)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .widthIn(max = 390.dp)
      .aspectRatio(1f)
      .semantics {
        contentDescription = "360 degree precision signal finder radar compass"
      },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val center = Offset(size.width / 2f, size.height / 2f)
      val outerR = size.minDimension * 0.485f
      val heatmapOuterR = outerR * 0.96f
      val heatmapStroke = outerR * 0.095f
      val heatmapRadius = heatmapOuterR - heatmapStroke / 2f
      val dialR = outerR * 0.80f
      val innerRingR = outerR * 0.56f
      val bubbleR = outerR * 0.40f

      // 1. Soft atmospheric radial aura
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            targetColor.copy(alpha = if (isAligned) 0.30f else if (signal.hasLiveMetrics) 0.16f else 0.06f),
            targetColor.copy(alpha = if (isAligned) 0.11f else 0.04f),
            Color.Transparent,
          ),
          center = center,
          radius = outerR * 1.12f,
        ),
        radius = outerR * 1.12f,
        center = center,
      )

      // 2. Concentric expanding radar pulse wave
      val waveR = innerRingR * 0.45f + (outerR * 0.90f - innerRingR * 0.45f) * pulseFraction
      drawCircle(
        color = targetColor.copy(alpha = (1f - pulseFraction) * if (isAligned) 0.42f else 0.20f),
        radius = waveR,
        center = center,
        style = Stroke(width = if (isAligned) 2.5.dp.toPx() else 1.5.dp.toPx()),
      )

      // 3. Subtle sweeping scan beam while not manually locked
      if (!isLockedManually && !isAligned) {
        rotate(degrees = sweepAngle, pivot = center) {
          drawArc(
            brush = Brush.sweepGradient(
              0.0f to Color.Transparent,
              0.82f to Color.Transparent,
              1.0f to targetColor.copy(alpha = 0.20f),
              center = center,
            ),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = true,
            topLeft = Offset(center.x - dialR, center.y - dialR),
            size = Size(dialR * 2f, dialR * 2f),
          )
        }
      }

      // 4. Outer 360° track circle
      drawCircle(
        color = surfaceTrackColor,
        radius = heatmapRadius,
        center = center,
        style = Stroke(width = heatmapStroke),
      )

      // 5. 72-sector (5°) LIVE cellular signal heatmap ring rotating with compass heading
      val topLeftHeat = Offset(center.x - heatmapRadius, center.y - heatmapRadius)
      val heatSize = Size(heatmapRadius * 2f, heatmapRadius * 2f)
      for (bin in sectors) {
        if (!bin.isSampled) continue
        // World azimuth relative to current phone heading (0° = straight ahead = -90° in Canvas space)
        val relDeg = bin.index * SignalMath.SECTOR_WIDTH_DEG - orientation.azimuthDeg - 90f
        val binColor = signalQualityColor(bin.bestScore * 0.5f + bin.avgScore * 0.5f, isDark)
        drawArc(
          color = binColor.copy(alpha = 0.88f),
          startAngle = relDeg + 0.4f,
          sweepAngle = SignalMath.SECTOR_WIDTH_DEG - 0.8f,
          useCenter = false,
          topLeft = topLeftHeat,
          size = heatSize,
          style = Stroke(width = heatmapStroke, cap = StrokeCap.Butt),
        )
      }

      // 6. Rotating compass scale ticks & N/E/S/W labels
      drawCircle(
        color = tickColor.copy(alpha = 0.45f),
        radius = dialR,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )

      for (deg in 0 until 360 step 5) {
        val isMajor = deg % 90 == 0
        val isMid = deg % 30 == 0
        val isTen = deg % 10 == 0
        val relRad = ((deg - orientation.azimuthDeg - 90f) * PI / 180.0)
        val outerTick = dialR
        val tickLen = when {
          isMajor -> outerR * 0.085f
          isMid -> outerR * 0.06f
          isTen -> outerR * 0.038f
          else -> outerR * 0.022f
        }
        val innerTick = outerTick - tickLen
        val p1 = Offset(center.x + (cos(relRad) * outerTick).toFloat(), center.y + (sin(relRad) * outerTick).toFloat())
        val p2 = Offset(center.x + (cos(relRad) * innerTick).toFloat(), center.y + (sin(relRad) * innerTick).toFloat())
        drawLine(
          color = when {
            deg == 0 -> SignalCoral
            isMajor -> if (isDark) Color.White.copy(alpha = 0.78f) else Color.Black.copy(alpha = 0.78f)
            isMid -> tickColor.copy(alpha = 0.65f)
            else -> tickColor.copy(alpha = 0.35f)
          },
          start = p1,
          end = p2,
          strokeWidth = if (isMajor) 2.2.dp.toPx() else if (isMid) 1.4.dp.toPx() else 0.9.dp.toPx(),
          cap = StrokeCap.Round,
        )

        if (isMajor) {
          val label = when (deg) {
            0 -> "N"
            90 -> "E"
            180 -> "S"
            else -> "W"
          }
          val textR = innerTick - outerR * 0.068f
          val tx = center.x + (cos(relRad) * textR).toFloat()
          val ty = center.y + (sin(relRad) * textR).toFloat()
          drawContext.canvas.nativeCanvas.apply {
            val paint = android.graphics.Paint().apply {
              isAntiAlias = true
              textAlign = android.graphics.Paint.Align.CENTER
              textSize = outerR * 0.082f
              color = if (deg == 0) northColor else labelTextColor
              typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            drawText(label, tx, ty + paint.textSize * 0.35f, paint)
          }
        }
      }

      // 7. Inner structural reticle rings
      drawCircle(
        color = surfaceTrackColor.copy(alpha = if (isDark) 0.14f else 0.12f),
        radius = innerRingR,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )
      drawCircle(
        color = targetColor.copy(alpha = if (isAligned) 0.60f else 0.22f),
        radius = bubbleR,
        center = center,
        style = Stroke(width = if (isAligned) 2.dp.toPx() else 1.2.dp.toPx()),
      )

      // Fixed top "phone pointing forward" reference notch
      val notchPath = Path().apply {
        moveTo(center.x, center.y - outerR * 1.00f)
        lineTo(center.x - 6.dp.toPx(), center.y - outerR * 0.945f)
        lineTo(center.x + 6.dp.toPx(), center.y - outerR * 0.945f)
        close()
      }
      drawPath(notchPath, color = if (isDark) Color.White else Color(0xFF0A1613))

      // 8. Target tolerance cone & glowing directional Find My Arrow!
      if (target != null) {
        val wedgeColor = if (isAligned) primaryAccent else SignalAmber
        // Highlighted target sector cone on outer heatmap edge
        rotate(degrees = smoothAzDelta, pivot = center) {
          drawArc(
            color = wedgeColor.copy(alpha = if (isAligned) 0.32f else 0.18f),
            startAngle = -90f - toleranceDeg,
            sweepAngle = toleranceDeg * 2f,
            useCenter = true,
            topLeft = Offset(center.x - dialR, center.y - dialR),
            size = Size(dialR * 2f, dialR * 2f),
          )
          // Crisp precision arrow hovering just inside the compass ring
          val arrowTipY = center.y - heatmapRadius - heatmapStroke * 0.12f
          val arrowBaseY = center.y - dialR + outerR * 0.055f
          val arrowPath = Path().apply {
            moveTo(center.x, arrowTipY)
            lineTo(center.x - 13.dp.toPx(), arrowBaseY)
            lineTo(center.x, arrowBaseY - 7.dp.toPx())
            lineTo(center.x + 13.dp.toPx(), arrowBaseY)
            close()
          }
          drawPath(
            path = arrowPath,
            color = wedgeColor,
          )
          // Glowing beacon dot on target rim
          drawCircle(
            color = Color.White,
            radius = 4.dp.toPx(),
            center = Offset(center.x, center.y - heatmapRadius),
          )
        }
      }

      // 9. Dual-Axis Tilt / Angle Crosshair Bubble (shows exact phone pitch & roll alignment!)
      // Subtle center crosshairs
      drawLine(
        color = tickColor.copy(alpha = 0.35f),
        start = Offset(center.x - bubbleR * 0.65f, center.y),
        end = Offset(center.x + bubbleR * 0.65f, center.y),
        strokeWidth = 1.dp.toPx(),
      )
      drawLine(
        color = tickColor.copy(alpha = 0.35f),
        start = Offset(center.x, center.y - bubbleR * 0.65f),
        end = Offset(center.x, center.y + bubbleR * 0.65f),
        strokeWidth = 1.dp.toPx(),
      )

      if (target != null && orientation.hasValidReading) {
        val maxOffset = bubbleR * 0.72f
        val dy = (-pitchDelta / 45f).coerceIn(-1f, 1f) * maxOffset
        val dx = (rollDelta / 45f).coerceIn(-1f, 1f) * maxOffset
        val bubbleCenter = Offset(center.x + dx, center.y + dy)
        val bubbleColor = if (abs(pitchDelta) <= toleranceDeg + 8f) primaryAccent else SignalCyan
        drawCircle(
          color = bubbleColor.copy(alpha = 0.25f),
          radius = 12.dp.toPx(),
          center = bubbleCenter,
        )
        drawCircle(
          color = bubbleColor,
          radius = 6.dp.toPx(),
          center = bubbleCenter,
          style = Stroke(width = 2.dp.toPx()),
        )
      }
    }

    // Center crisp numeric readout (Apple Find My style)
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(24.dp),
    ) {
      val displayRsrp = signal.rsrpDbm ?: signal.dbmFallback
      when {
        isAligned && target != null -> {
          Text(
            text = "LOCKED",
            style = MaterialTheme.typography.labelMedium,
            color = primaryAccent,
            letterSpacing = 1.8.sp,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = displayRsrp?.let { "$it" } ?: "—",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = if (displayRsrp != null) "dBm · Sweet Spot" else "Sweet Spot",
            style = MaterialTheme.typography.labelSmall,
            color = primaryAccent,
          )
        }
        target != null && azDelta != null && abs(azDelta) > toleranceDeg -> {
          val turnDir = if (azDelta > 0) "RIGHT" else "LEFT"
          Text(
            text = "TURN $turnDir",
            style = MaterialTheme.typography.labelMedium,
            color = SignalAmber,
            letterSpacing = 1.4.sp,
          )
          Text(
            text = "${abs(azDelta).roundToInt()}°",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = displayRsrp?.let { "Now $it dBm" } ?: "Searching…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        displayRsrp != null -> {
          Text(
            text = signal.tier.label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = targetColor,
            letterSpacing = 1.4.sp,
          )
          Text(
            text = "$displayRsrp",
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "dBm RSRP",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        else -> {
          Text(
            text = "COMPASS",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.6.sp,
          )
          Text(
            text = "${orientation.azimuthDeg.roundToInt()}°",
            style = MaterialTheme.typography.displayLarge.copy(fontFamily = JetBrainsMono),
            color = MaterialTheme.colorScheme.onBackground,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = SignalMath.cardinalLabel(orientation.azimuthDeg),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    }
  }
}

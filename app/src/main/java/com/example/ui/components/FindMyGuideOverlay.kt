package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.math.SignalMath
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.viewmodel.SinfigUiState
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-screen Apple Find My Precision Finding inspired guidance overlay.
 * Guides the user in true 3D:
 * - Giant rotating directional arrow (azimuth delta)
 * - Z-axis elevation bar ("TILT UP 14°" / "TILT DOWN 8°" / "ANGLE MATCHED")
 * - Atmospheric full-bleed color shift from obsidian -> amber -> vivid emerald green when locked!
 */
@Composable
fun FindMyGuideOverlay(
  state: SinfigUiState,
  onToggleAudio: (Boolean) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onClose)

  val target = state.activeTarget
  val azDelta = target?.let { SignalMath.shortestAngleDelta(state.orientation.azimuthDeg, it.azimuthDeg) } ?: 0f
  val pitchDelta = target?.let { it.pitchDeg - state.orientation.pitchDeg } ?: 0f
  val rollDelta = target?.let { SignalMath.shortestAngleDelta(state.orientation.rollDeg, it.rollDeg) } ?: 0f
  val absAz = abs(azDelta)
  val absPitch = abs(pitchDelta)

  val isAlignedAz = absAz <= state.preferences.toleranceDeg
  val isAlignedPitch = absPitch <= (state.preferences.toleranceDeg + 8f)
  val isFullLock = isAlignedAz && isAlignedPitch

  val smoothArrowDeg by animateFloatAsState(
    targetValue = azDelta,
    animationSpec = spring(dampingRatio = 0.72f, stiffness = 240f),
    label = "guideArrow",
  )

  val bgTop by animateColorAsState(
    targetValue = when {
      isFullLock -> Color(0xFF00D679)
      state.alignmentScore >= 0.65f -> Color(0xFF077346)
      state.alignmentScore >= 0.42f -> Color(0xFF5D460B)
      else -> Color(0xFF0C1215)
    },
    animationSpec = tween(380),
    label = "guideBgTop",
  )

  val bgBottom by animateColorAsState(
    targetValue = when {
      isFullLock -> Color(0xFF028048)
      state.alignmentScore >= 0.65f -> Color(0xFF05291B)
      else -> Color(0xFF050809)
    },
    animationSpec = tween(380),
    label = "guideBgBottom",
  )

  val fgColor = Color.White
  val infinite = rememberInfiniteTransition(label = "guidePulse")
  val pulse by infinite.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(if (isFullLock) 1100 else 2200, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "guidePulseVal",
  )

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(horizontal = 24.dp, vertical = 16.dp),
  ) {
    // Top minimal header
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.TopCenter),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text(
          text = "FINDING BEST SIGNAL",
          style = MaterialTheme.typography.labelMedium,
          color = fgColor.copy(alpha = 0.78f),
          letterSpacing = 1.6.sp,
        )
        Text(
          text = target?.let {
            if (it.isAutoBest) "Auto-Locked · ${it.azimuthDeg.roundToInt()}° ${SignalMath.cardinalLabel(it.azimuthDeg)}"
            else it.label
          } ?: "Scanning…",
          style = MaterialTheme.typography.titleMedium,
          color = fgColor,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.25f),
        ) {
          IconButton(
            onClick = { onToggleAudio(!state.preferences.audioTickEnabled) },
            modifier = Modifier.testTag("guide_audio_toggle"),
          ) {
            Icon(
              imageVector = if (state.preferences.audioTickEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
              contentDescription = "Toggle satellite finder tick sound",
              tint = fgColor,
            )
          }
        }
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.25f),
        ) {
          IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("close_guide_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Exit guidance mode",
              tint = fgColor,
            )
          }
        }
      }
    }

    // Center giant Find My directional arrow + pulse rings
    Column(
      modifier = Modifier.align(Alignment.Center),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier.size(260.dp),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val c = Offset(size.width / 2f, size.height / 2f)
          val maxR = size.minDimension * 0.48f

          // Subtle expanding sonar halo
          val waveR = maxR * 0.30f + maxR * 0.68f * pulse
          drawCircle(
            color = fgColor.copy(alpha = (1f - pulse) * if (isFullLock) 0.42f else 0.18f),
            radius = waveR,
            center = c,
            style = Stroke(width = if (isFullLock) 3.dp.toPx() else 1.5.dp.toPx()),
          )

          if (isFullLock) {
            // Solid bright beacon orb when locked on in 3D!
            drawCircle(
              color = fgColor.copy(alpha = 0.22f),
              radius = maxR * 0.56f,
              center = c,
            )
            drawCircle(
              color = fgColor,
              radius = maxR * 0.26f,
              center = c,
            )
          } else {
            // Giant crisp Apple Find My directional arrow
            rotate(degrees = smoothArrowDeg, pivot = c) {
              val arrow = Path().apply {
                moveTo(c.x, c.y - maxR * 0.72f)
                lineTo(c.x + maxR * 0.44f, c.y + maxR * 0.42f)
                lineTo(c.x, c.y + maxR * 0.14f)
                lineTo(c.x - maxR * 0.44f, c.y + maxR * 0.42f)
                close()
              }
              drawPath(path = arrow, color = fgColor)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Huge Apple-style heading readout
      Text(
        text = when {
          isFullLock -> "HERE"
          isAlignedAz -> "TILT ${if (pitchDelta > 0) "UP" else "DOWN"}"
          else -> "${absAz.roundToInt()}°"
        },
        style = MaterialTheme.typography.displayLarge.copy(fontSize = 62.sp, lineHeight = 66.sp),
        color = fgColor,
        textAlign = TextAlign.Center,
      )
      Text(
        text = when {
          isFullLock -> "Exact direction & angle matched"
          isAlignedAz -> "${absPitch.roundToInt()}° ${if (pitchDelta > 0) "higher" else "lower"} on Z-axis"
          else -> if (azDelta > 0) "to your right" else "to your left"
        },
        style = MaterialTheme.typography.headlineMedium,
        color = fgColor.copy(alpha = 0.88f),
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(22.dp))

      // Dedicated Z-Axis Elevation & Roll Match Strip
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Black.copy(alpha = 0.24f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Z-AXIS TILT",
              style = MaterialTheme.typography.labelSmall,
              color = fgColor.copy(alpha = 0.75f),
            )
            Text(
              text = if (isAlignedPitch) {
                "MATCHED (${state.orientation.pitchDeg.roundToInt()}°)"
              } else {
                "Now ${state.orientation.pitchDeg.roundToInt()}° → Target ${target?.pitchDeg?.roundToInt() ?: 0}°"
              },
              style = MaterialTheme.typography.labelMedium,
              color = if (isAlignedPitch) SignalEmerald else SignalAmber,
              fontWeight = FontWeight.Bold,
            )
          }

          // Linear elevation match meter (-90° .. +90°)
          Canvas(
            modifier = Modifier
              .fillMaxWidth()
              .height(20.dp),
          ) {
            val cy = size.height / 2f
            drawLine(
              color = fgColor.copy(alpha = 0.26f),
              start = Offset(0f, cy),
              end = Offset(size.width, cy),
              strokeWidth = 6.dp.toPx(),
              cap = StrokeCap.Round,
            )
            val targetFrac = (((target?.pitchDeg ?: 0f) + 90f) / 180f).coerceIn(0f, 1f)
            val currentFrac = ((state.orientation.pitchDeg + 90f) / 180f).coerceIn(0f, 1f)
            val targetX = targetFrac * size.width
            val curX = currentFrac * size.width

            drawCircle(
              color = SignalAmber.copy(alpha = 0.45f),
              radius = 9.dp.toPx(),
              center = Offset(targetX, cy),
            )
            drawCircle(
              color = if (isAlignedPitch) SignalEmerald else fgColor,
              radius = 6.dp.toPx(),
              center = Offset(curX, cy),
            )
          }

          if (abs(rollDelta) > 18f) {
            Text(
              text = "Roll ${if (rollDelta > 0) "clockwise" else "counter-clockwise"} ~${abs(rollDelta).roundToInt()}° for exact polarization",
              style = MaterialTheme.typography.labelSmall,
              color = fgColor.copy(alpha = 0.72f),
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    }

    // Bottom comparison strip (Live vs Best RSRP/SINR)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter)
        .padding(bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      GuideMetricPill(
        label = "LIVE RSRP",
        value = (state.signal.rsrpDbm ?: state.signal.dbmFallback)?.let { "$it dBm" } ?: "—",
        modifier = Modifier.weight(1f),
      )
      GuideMetricPill(
        label = "PEAK BEST",
        value = target?.referenceRsrpDbm?.let { "$it dBm" } ?: "—",
        modifier = Modifier.weight(1f),
      )
      GuideMetricPill(
        label = "MATCH",
        value = "${(state.alignmentScore * 100f).roundToInt()}%",
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun GuideMetricPill(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = Color.Black.copy(alpha = 0.24f),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = 0.72f),
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = Color.White,
        maxLines = 1,
      )
    }
  }
}

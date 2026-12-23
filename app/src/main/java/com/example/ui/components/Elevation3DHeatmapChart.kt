package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.core.math.SignalMath
import com.example.core.model.LockTarget
import com.example.core.model.VoxelBin
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.signalQualityColor

/**
 * True 3D Spherical Signal Heatmap projected as Azimuth (X: 0°..360°) × Elevation/Z-axis (Y: +90° Upright .. -90° Flat/Inverted).
 * Reveals instantly why tilting the phone up/down changes 5G speed even at the exact same compass heading!
 */
@Composable
fun Elevation3DHeatmapChart(
  voxels: Map<Int, VoxelBin>,
  currentAzimuthDeg: Float,
  currentPitchDeg: Float,
  target: LockTarget?,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val emptyCell = if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.06f)

  Column(modifier = modifier) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(148.dp)
        .semantics { contentDescription = "3D azimuth by elevation signal heatmap" },
    ) {
      val cols = SignalMath.VOXEL_AZ_BINS // 36 (10° each)
      val rows = SignalMath.VOXEL_EL_BINS // 9 (20° each)
      val gap = 1.5.dp.toPx()
      val cellW = (size.width - gap * (cols - 1)) / cols
      val cellH = (size.height - gap * (rows - 1)) / rows

      for (el in 0 until rows) {
        // Flip Y so top row = +90° upright facing tower, bottom row = -90° face down
        val drawRow = (rows - 1) - el
        val y = drawRow * (cellH + gap)
        for (az in 0 until cols) {
          val x = az * (cellW + gap)
          val bin = voxels[SignalMath.voxelKey(az, el)]
          val color = if (bin != null && bin.sampleCount > 0) {
            signalQualityColor(bin.bestScore * 0.6f + bin.avgScore * 0.4f, isDark)
          } else {
            emptyCell
          }
          drawRoundRect(
            color = color,
            topLeft = Offset(x, y),
            size = Size(cellW, cellH),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
          )
        }
      }

      // Target 3D peak voxel marker (amber outline)
      if (target != null) {
        val tAz = SignalMath.voxelAzIndex(target.azimuthDeg)
        val tEl = (rows - 1) - SignalMath.voxelElIndex(target.pitchDeg)
        drawRoundRect(
          color = SignalAmber,
          topLeft = Offset(tAz * (cellW + gap) - 1.dp.toPx(), tEl * (cellH + gap) - 1.dp.toPx()),
          size = Size(cellW + 2.dp.toPx(), cellH + 2.dp.toPx()),
          cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
          style = Stroke(width = 2.dp.toPx()),
        )
      }

      // Live phone 3D cursor dot (cyan)
      val curX = (SignalMath.normalizeAzimuth(currentAzimuthDeg) / 360f) * size.width
      val curY = ((90f - currentPitchDeg.coerceIn(-90f, 90f)) / 180f) * size.height
      drawCircle(color = SignalCyan, radius = 4.5.dp.toPx(), center = Offset(curX, curY))
      drawCircle(color = Color.White, radius = 1.8.dp.toPx(), center = Offset(curX, curY))
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("N (0°)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text("E (90°)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text("S (180°)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text("W (270°)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.math.SignalMath
import com.example.core.model.LockTarget
import com.example.core.model.OrientationReading
import com.example.core.model.SignalReading
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SaveSpotDialog(
  orientation: OrientationReading,
  signal: SignalReading,
  target: LockTarget?,
  onDismiss: () -> Unit,
  onSave: (name: String, note: String) -> Unit,
) {
  val az = target?.azimuthDeg ?: orientation.azimuthDeg
  val pitch = target?.pitchDeg ?: orientation.pitchDeg
  val rsrp = target?.referenceRsrpDbm ?: signal.rsrpDbm ?: signal.dbmFallback
  var name by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Save Signal Spot",
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Heading ${az.roundToInt()}° ${SignalMath.cardinalLabel(az)} · Tilt ${pitch.roundToInt()}°" +
            (rsrp?.let { " · $it dBm" } ?: ""),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        OutlinedTextField(
          value = name,
          onValueChange = { if (it.length <= 36) name = it },
          label = { Text("Spot label") },
          placeholder = { Text("e.g. Balcony Corner, Study Desk") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("spot_name_input"),
        )
        OutlinedTextField(
          value = note,
          onValueChange = { if (it.length <= 80) note = it },
          label = { Text("Angle / placement note (optional)") },
          placeholder = { Text("e.g. Propped upright facing window") },
          maxLines = 2,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("spot_note_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(name, note) },
        modifier = Modifier.testTag("confirm_save_spot_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompassCalibrateSheet(
  accuracyLabel: String,
  sensorSource: String,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val infinite = rememberInfiniteTransition(label = "fig8")
  val t by infinite.animateFloat(
    initialValue = 0f,
    targetValue = (2f * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(2600, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "fig8phase",
  )
  val primary = MaterialTheme.colorScheme.primary
  val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp)
        .padding(bottom = 32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = stringResource(R.string.compass_calibrate_title),
        style = MaterialTheme.typography.headlineMedium,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Accuracy: $accuracyLabel",
          style = MaterialTheme.typography.labelMedium,
          color = primary,
        )
        Text(
          text = "Sensor: $sensorSource",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.height(20.dp))

      // Smooth animated Lissajous figure-8 calibration guide
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp),
      ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rx = size.width * 0.32f
        val ry = size.height * 0.36f
        val path = Path()
        for (step in 0..80) {
          val ang = (step / 80f) * 2f * PI.toFloat()
          val px = cx + rx * sin(ang)
          val py = cy + ry * sin(ang) * cos(ang) * 1.45f
          if (step == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(
          path = path,
          color = track,
          style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
        )
        val dotX = cx + rx * sin(t)
        val dotY = cy + ry * sin(t) * cos(t) * 1.45f
        drawCircle(color = primary.copy(alpha = 0.25f), radius = 18.dp.toPx(), center = Offset(dotX, dotY))
        drawCircle(color = primary, radius = 8.dp.toPx(), center = Offset(dotX, dotY))
      }

      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = stringResource(R.string.compass_calibrate_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(20.dp))
      Button(
        onClick = onDismiss,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("dismiss_calibrate_button"),
      ) {
        Text("Done")
      }
    }
  }
}

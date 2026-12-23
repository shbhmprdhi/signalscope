package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.math.SignalMath
import com.example.core.model.SensorAccuracy
import com.example.ui.components.PrecisionRadarDome
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldLight
import com.example.ui.theme.signalQualityColor
import com.example.ui.viewmodel.SinfigUiState
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun FindScreen(
  state: SinfigUiState,
  onRequestPermissions: () -> Unit,
  onGuideToBest: () -> Unit,
  onSaveSpot: () -> Unit,
  onResetScan: () -> Unit,
  onDismissTowerAlert: () -> Unit,
  onToggleAudioTick: (Boolean) -> Unit,
  onOpenCalibrate: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val accent = if (isDark) SignalEmerald else SignalEmeraldLight

  val glowColor by animateColorAsState(
    targetValue = when {
      state.isAlignedLocked -> accent.copy(alpha = if (isDark) 0.28f else 0.16f)
      state.signal.hasLiveMetrics -> signalQualityColor(state.signal.qualityScore, isDark)
        .copy(alpha = if (isDark) 0.14f else 0.08f)
      else -> Color.Transparent
    },
    animationSpec = tween(420),
    label = "findBgGlow",
  )

  val scrollState = rememberScrollState()

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(
            glowColor,
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background,
          ),
        ),
      ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(scrollState)
        .padding(horizontal = 20.dp)
        .padding(top = 12.dp, bottom = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Top floating pill with network, compass accuracy, and quick satellite-finder sound toggle
      TopStatusPill(
        state = state,
        onToggleAudioTick = onToggleAudioTick,
        onOpenCalibrate = onOpenCalibrate,
      )

      Spacer(modifier = Modifier.height(12.dp))

      if (!state.hasLocationPermission) {
        PermissionBannerCard(
          onGrantClick = onRequestPermissions,
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
      } else if (state.towerChangedAlert != null) {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = SignalAmber.copy(alpha = 0.16f),
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp),
        ) {
          Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CellTower,
              contentDescription = null,
              tint = SignalAmber,
              modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "New tower detected",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
              )
              Text(
                text = state.towerChangedAlert,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            TextButton(onClick = onDismissTowerAlert) {
              Text("Keep")
            }
            Button(
              onClick = onResetScan,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.testTag("tower_reset_button"),
            ) {
              Text("Reset")
            }
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
      } else if (state.orientation.accuracy == SensorAccuracy.LOW ||
        state.orientation.accuracy == SensorAccuracy.UNRELIABLE
      ) {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = SignalAmber.copy(alpha = 0.14f),
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenCalibrate)
            .testTag("calibrate_warning_banner"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.WarningAmber,
              contentDescription = "Compass calibration needed",
              tint = SignalAmber,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "Compass accuracy is low — tap for quick figure-8 calibration",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.weight(1f),
            )
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
      }

      // Dynamic always-on auto-locked guidance headline
      GuidanceHeadline(state = state)

      Spacer(modifier = Modifier.height(8.dp))

      // Signature 360° Precision Radar Dome (auto-tracks the highest 3D voxel automatically!)
      PrecisionRadarDome(
        orientation = state.orientation,
        signal = state.signal,
        sectors = state.sectors,
        target = state.activeTarget,
        isLockedManually = state.autoBestTarget != null,
        isAligned = state.isAlignedLocked,
        toleranceDeg = state.preferences.toleranceDeg,
      )

      Spacer(modifier = Modifier.height(8.dp))

      // 360° planar + 3D voxel coverage indicator strip
      CoverageProgressBar(
        sampledSectors = state.sampledSectorCount,
        coverageFraction = state.scanCoverageFraction,
        voxelCount = state.sampledVoxelCount,
        restoredFromDisk = state.restoredFromDisk,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 420.dp),
      )

      Spacer(modifier = Modifier.height(14.dp))

      // Compact tabular telemetry strip (SINR / RSRQ / QUALITY / Z-AXIS TILT)
      TelemetryMetricsRow(
        state = state,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 520.dp),
      )

      Spacer(modifier = Modifier.height(16.dp))

      if (state.hasLocationPermission && !state.signal.hasLiveMetrics) {
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp),
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = stringResource(R.string.no_signal_title),
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = stringResource(R.string.no_signal_body),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
        Spacer(modifier = Modifier.height(14.dp))
      }

      // Primary action row: Guide to Auto-Best (Find My UI), Save Spot, Reset Scan
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 520.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onGuideToBest,
          shape = CircleShape,
          contentPadding = PaddingValues(vertical = 14.dp, horizontal = 18.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .weight(1.4f)
            .height(52.dp)
            .testTag("guide_to_best_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Navigation,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.action_guide_to_best),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }

        FilledTonalButton(
          onClick = onSaveSpot,
          shape = CircleShape,
          contentPadding = PaddingValues(vertical = 14.dp, horizontal = 14.dp),
          modifier = Modifier
            .weight(0.95f)
            .height(52.dp)
            .testTag("save_spot_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.BookmarkAdd,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Save",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }

        FilledTonalButton(
          onClick = onResetScan,
          shape = CircleShape,
          contentPadding = PaddingValues(0.dp),
          modifier = Modifier
            .size(52.dp)
            .testTag("reset_scan_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.action_clear_scan),
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun TopStatusPill(
  state: SinfigUiState,
  onToggleAudioTick: (Boolean) -> Unit,
  onOpenCalibrate: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val accuracyColor = when (state.orientation.accuracy) {
    SensorAccuracy.HIGH -> if (isDark) SignalEmerald else SignalEmeraldLight
    SensorAccuracy.MEDIUM -> SignalAmber
    else -> SignalCoral
  }

  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
    tonalElevation = 2.dp,
    modifier = Modifier
      .fillMaxWidth()
      .widthIn(max = 520.dp),
  ) {
    Row(
      modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector = Icons.Rounded.SignalCellularAlt,
          contentDescription = "Network status",
          tint = if (state.signal.hasLiveMetrics) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = buildString {
            append(state.signal.networkKind.label)
            if (state.signal.operatorName.isNotBlank()) {
              append(" · ")
              append(state.signal.operatorName)
            }
            if (state.signal.bandLabel.isNotBlank()) {
              append(" · ")
              append(state.signal.bandLabel.substringBefore(" "))
            }
          },
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
          modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onOpenCalibrate)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("compass_accuracy_chip"),
        ) {
          Box(
            modifier = Modifier
              .size(7.dp)
              .clip(CircleShape)
              .background(accuracyColor),
          )
          Icon(
            imageVector = Icons.Rounded.Explore,
            contentDescription = "Compass accuracy",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = state.orientation.accuracy.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        IconButton(
          onClick = { onToggleAudioTick(!state.preferences.audioTickEnabled) },
          modifier = Modifier.testTag("find_audio_toggle"),
        ) {
          Icon(
            imageVector = if (state.preferences.audioTickEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
            contentDescription = "Toggle satellite finder tick sound",
            tint = if (state.preferences.audioTickEnabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun GuidanceHeadline(state: SinfigUiState) {
  val target = state.activeTarget
  val pitchDiff = target?.let { it.pitchDeg - state.orientation.pitchDeg } ?: 0f

  val title: String
  val subtitle: String

  when {
    state.isAlignedLocked && target != null -> {
      title = "On strongest 3D peak"
      subtitle = "Auto-tracking · ${target.azimuthDeg.roundToInt()}° ${SignalMath.cardinalLabel(target.azimuthDeg)} · Tilt ${target.pitchDeg.roundToInt()}°"
    }
    target != null -> {
      val azDiff = SignalMath.shortestAngleDelta(state.orientation.azimuthDeg, target.azimuthDeg)
      val tiltHint = when {
        pitchDiff > 10f -> " · Tilt up ${pitchDiff.roundToInt()}°"
        pitchDiff < -10f -> " · Tilt down ${abs(pitchDiff).roundToInt()}°"
        else -> " · Z-angle matched"
      }
      title = "Best: ${target.azimuthDeg.roundToInt()}° ${SignalMath.cardinalLabel(target.azimuthDeg)} (${target.referenceRsrpDbm ?: "—"} dBm)"
      subtitle = "Auto-recalibrating · Turn ${if (azDiff > 0) "R" else "L"} ${abs(azDiff).roundToInt()}°$tiltHint"
    }
    else -> {
      title = "Sweep 360° & tilt"
      subtitle = "Sinfig auto-locks the highest 3D signal automatically"
    }
  }

  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = title,
      style = MaterialTheme.typography.headlineMedium,
      color = MaterialTheme.colorScheme.onBackground,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun CoverageProgressBar(
  sampledSectors: Int,
  coverageFraction: Float,
  voxelCount: Int,
  restoredFromDisk: Boolean,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = buildString {
          append("360° · ${(coverageFraction * 100).roundToInt()}%")
          if (restoredFromDisk) append(" · SAVED")
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "$sampledSectors/${SignalMath.SECTOR_COUNT} planar · $voxelCount 3D cells",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    LinearProgressIndicator(
      progress = { coverageFraction.coerceIn(0f, 1f) },
      modifier = Modifier
        .fillMaxWidth()
        .height(5.dp)
        .clip(CircleShape),
      trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
  }
}

@Composable
private fun TelemetryMetricsRow(
  state: SinfigUiState,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    MetricTile(
      label = "SINR",
      value = state.signal.sinrDb?.let { if (it > 0) "+$it" else "$it" } ?: "—",
      unit = "dB",
      modifier = Modifier.weight(1f),
    )
    MetricTile(
      label = "RSRQ",
      value = state.signal.rsrqDb?.toString() ?: "—",
      unit = "dB",
      modifier = Modifier.weight(1f),
    )
    MetricTile(
      label = "SCORE",
      value = if (state.signal.hasLiveMetrics) "${state.signal.qualityScore.roundToInt()}" else "—",
      unit = "%",
      accentValue = state.signal.hasLiveMetrics,
      modifier = Modifier.weight(1f),
    )
    MetricTile(
      label = "Z-TILT",
      value = "${state.orientation.pitchDeg.roundToInt()}°",
      unit = SignalMath.elevationLabel(state.orientation.pitchDeg),
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun MetricTile(
  label: String,
  value: String,
  unit: String,
  modifier: Modifier = Modifier,
  accentValue: Boolean = false,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = if (accentValue) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
      )
      Text(
        text = unit,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PermissionBannerCard(
  onGrantClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.MyLocation,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          text = stringResource(R.string.permission_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      Text(
        text = stringResource(R.string.permission_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
      )
      Button(
        onClick = onGrantClick,
        shape = CircleShape,
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("grant_permissions_button"),
      ) {
        Text(stringResource(R.string.action_grant_permissions))
      }
    }
  }
}

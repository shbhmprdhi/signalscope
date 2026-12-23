package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.math.SignalMath
import com.example.core.model.SavedSpot
import com.example.core.model.ThemePreference
import com.example.core.model.TickSoundMode
import com.example.ui.components.MiniCompassBadge
import com.example.ui.viewmodel.SinfigUiState
import kotlin.math.roundToInt

@Composable
fun SpotsScreen(
  state: SinfigUiState,
  onGuideToSpot: (SavedSpot) -> Unit,
  onDeleteSpot: (Long) -> Unit,
  onOpenSaveSpot: () -> Unit,
  onOpenCalibrate: () -> Unit,
  onOpenAppSettings: () -> Unit,
  onToggleHaptics: (Boolean) -> Unit,
  onToggleAudio: (Boolean) -> Unit,
  onTickModeChange: (TickSoundMode) -> Unit,
  onToggleAutoResetTower: (Boolean) -> Unit,
  onSmoothingChange: (Float) -> Unit,
  onToleranceChange: (Float) -> Unit,
  onThemeChange: (ThemePreference) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Saved Spots",
            style = MaterialTheme.typography.headlineLarge,
          )
          Text(
            text = "Stored locally on device · zero cloud tracking",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        FilledTonalButton(
          onClick = onOpenSaveSpot,
          shape = CircleShape,
          modifier = Modifier.testTag("spots_add_button"),
        ) {
          Text("Save")
        }
      }
    }

    if (state.savedSpots.isEmpty()) {
      item {
        Surface(
          shape = RoundedCornerShape(26.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Rounded.BookmarkBorder,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(40.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = stringResource(R.string.empty_spots_title),
              style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.empty_spots_body),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    } else {
      items(state.savedSpots, key = { it.id }) { spot ->
        SavedSpotCard(
          spot = spot,
          onGuide = { onGuideToSpot(spot) },
          onDelete = { onDeleteSpot(spot.id) },
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        )
      }
    }

    // Precision Tuning & Preferences Card
    item {
      Spacer(modifier = Modifier.height(4.dp))
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Precision Settings",
              style = MaterialTheme.typography.titleLarge,
            )
          }

          SwitchRow(
            title = "Lock Haptics",
            subtitle = "Crisp pulse ticks speeding up as you near the 3D peak",
            checked = state.preferences.hapticsEnabled,
            onCheckedChange = onToggleHaptics,
            testTag = "toggle_haptics",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
          SwitchRow(
            title = "Satellite Tick Sound",
            subtitle = "Rising tick-tick pitch & cadence like a dish finder",
            checked = state.preferences.audioTickEnabled,
            onCheckedChange = onToggleAudio,
            testTag = "toggle_audio",
          )
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sound & Haptic Mode", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              TickSoundMode.entries.forEach { mode ->
                FilterChip(
                  selected = state.preferences.tickSoundMode == mode,
                  onClick = { onTickModeChange(mode) },
                  label = { Text(mode.label) },
                  modifier = Modifier.testTag("tick_mode_${mode.name.lowercase()}"),
                )
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
          SwitchRow(
            title = "Auto-Reset on New Tower",
            subtitle = "Automatically clear cached 3D scan when serving cell/TAC changes",
            checked = state.preferences.autoResetOnTowerChange,
            onCheckedChange = onToggleAutoResetTower,
            testTag = "toggle_auto_reset",
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Compass Smoothing", style = MaterialTheme.typography.titleMedium)
              Text(
                text = when {
                  state.preferences.smoothingAlpha <= 0.13f -> "Steady"
                  state.preferences.smoothingAlpha >= 0.25f -> "Snappy"
                  else -> "Balanced"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Slider(
              value = state.preferences.smoothingAlpha,
              onValueChange = onSmoothingChange,
              valueRange = 0.08f..0.36f,
              modifier = Modifier.testTag("smoothing_slider"),
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Lock Cone Tolerance", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(8f to "±8°", 12f to "±12°", 18f to "±18°").forEach { (deg, label) ->
                FilterChip(
                  selected = state.preferences.toleranceDeg.roundToInt() == deg.roundToInt(),
                  onClick = { onToleranceChange(deg) },
                  label = { Text(label) },
                  modifier = Modifier.testTag("tolerance_chip_${deg.toInt()}"),
                )
              }
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              ThemePreference.entries.forEach { pref ->
                FilterChip(
                  selected = state.preferences.themePreference == pref,
                  onClick = { onThemeChange(pref) },
                  label = { Text(pref.label) },
                  modifier = Modifier.testTag("theme_chip_${pref.name.lowercase()}"),
                )
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
              onClick = onOpenCalibrate,
              shape = CircleShape,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("spots_calibrate_button"),
            ) {
              Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Calibrate")
            }
            FilledTonalButton(
              onClick = onOpenAppSettings,
              shape = CircleShape,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("spots_app_settings_button"),
            ) {
              Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Permissions")
            }
          }
        }
      }
    }

    // Attribution / safe open build info
    item {
      Text(
        text = "Sinfig · Local-only precision RF & compass utility\nBuilt with Android TelephonyCallback & Rotation Vector",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(vertical = 8.dp),
      )
    }
  }
}

@Composable
private fun SavedSpotCard(
  spot: SavedSpot,
  onGuide: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        MiniCompassBadge(
          bearingDeg = spot.azimuthDeg,
          qualityScore = spot.qualityScore,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = spot.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${spot.azimuthDeg.roundToInt()}° ${SignalMath.cardinalLabel(spot.azimuthDeg)} · Tilt ${spot.pitchDeg.roundToInt()}°" +
              (spot.bandLabel.takeIf { it.isNotBlank() }?.let { " · ${it.substringBefore(" ")}" } ?: ""),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          if (spot.note.isNotBlank()) {
            Text(
              text = spot.note,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.testTag("delete_spot_${spot.id}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Delete spot ${spot.name}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            text = spot.rsrpDbm?.let { "$it dBm" } ?: "— dBm",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = spot.sinrDb?.let { "SINR ${if (it > 0) "+$it" else it} dB" } ?: "SINR —",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Button(
          onClick = onGuide,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          modifier = Modifier
            .height(48.dp)
            .testTag("guide_spot_${spot.id}"),
        ) {
          Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.action_guide_me))
        }
      }
    }
  }
}

@Composable
private fun SwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, style = MaterialTheme.typography.titleMedium)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

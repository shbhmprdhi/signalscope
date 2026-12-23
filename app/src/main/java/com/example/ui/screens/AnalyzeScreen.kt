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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.math.SignalMath
import com.example.ui.components.Elevation3DHeatmapChart
import com.example.ui.components.PolarSignalChart
import com.example.ui.components.SignalSparklineChart
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCyan
import com.example.ui.viewmodel.SinfigUiState
import kotlin.math.roundToInt

@Composable
fun AnalyzeScreen(
  state: SinfigUiState,
  onSelectSim: (Int) -> Unit,
  onRunSpeedProbe: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Text(
          text = "Signal Spectrum",
          style = MaterialTheme.typography.headlineLarge,
        )
        Text(
          text = "Real 5G NR / LTE radiation lobe & modem diagnostics",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // Dual-SIM Selector (if phone has active subscriptions & READ_PHONE_STATE granted)
    if (state.subscriptions.size >= 2) {
      item {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.SimCard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Active SIM",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              state.subscriptions.forEach { sim ->
                val selected = state.activeSubId == sim.subscriptionId
                FilterChip(
                  selected = selected,
                  onClick = { onSelectSim(sim.subscriptionId) },
                  label = {
                    Text("SIM ${sim.slotIndex + 1} · ${sim.carrierName.ifBlank { sim.displayName }}")
                  },
                  modifier = Modifier.testTag("sim_chip_${sim.slotIndex}"),
                )
              }
            }
          }
        }
      }
    }

    // 360° Polar Signal Radiation Pattern Card
    item {
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "360° Polar Pattern",
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = "${state.sampledSectorCount}/${SignalMath.SECTOR_COUNT} bins",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Spacer(modifier = Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(color = SignalCyan, label = "Heading")
            LegendDot(color = SignalAmber, label = "Peak Target")
            LegendDot(color = MaterialTheme.colorScheme.primary, label = "Signal Lobe")
          }
          Spacer(modifier = Modifier.height(12.dp))
          PolarSignalChart(
            sectors = state.sectors,
            currentAzimuthDeg = state.orientation.azimuthDeg,
            target = state.activeTarget,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp),
          )
        }
      }
    }

    // True 3D Spherical Heatmap (Azimuth × Z-Axis Elevation)
    item {
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text(
                text = "3D Z-Axis Heatmap",
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "Top = upright (+90°) · Mid = flat (0°) · Bottom = down (-90°)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "${state.sampledVoxelCount}/${SignalMath.TOTAL_VOXELS}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Spacer(modifier = Modifier.height(12.dp))
          Elevation3DHeatmapChart(
            voxels = state.voxels,
            currentAzimuthDeg = state.orientation.azimuthDeg,
            currentPitchDeg = state.orientation.pitchDeg,
            target = state.activeTarget,
          )
        }
      }
    }

    // Scrolling RSRP Time-Series Sparkline Card
    item {
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text(
                text = "RSRP Stability",
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "Last ${state.history.size} modem samples (-125 to -60 dBm)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = state.signal.rsrpDbm?.let { "$it dBm" }
                ?: state.signal.dbmFallback?.let { "$it dBm" }
                ?: "—",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Spacer(modifier = Modifier.height(14.dp))
          SignalSparklineChart(history = state.history)
        }
      }
    }

    // Real User-Triggered Speed Check Probe Card
    item {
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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Speed,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Quick Speed Probe",
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "Downloads 512 KB to verify real throughput at this exact angle",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          val probe = state.probeResult
          if (probe.downloadMbps != null || probe.latencyMs != null) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f),
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Text("THROUGHPUT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(
                    text = probe.downloadMbps?.let { "%.1f Mbps".format(it) } ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f),
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Text("TTFB LATENCY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(
                    text = probe.latencyMs?.let { "$it ms" } ?: "—",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                  )
                }
              }
            }
            if (probe.azimuthAtTest != null && probe.pitchAtTest != null) {
              Text(
                text = "Measured at ${probe.azimuthAtTest.roundToInt()}° ${SignalMath.cardinalLabel(probe.azimuthAtTest)} · Tilt ${probe.pitchAtTest.roundToInt()}°" +
                  (probe.rsrpAtTest?.let { " · $it dBm" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else if (probe.errorMessage != null) {
            Text(
              text = "Probe failed: ${probe.errorMessage}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
            )
          }

          Button(
            onClick = onRunSpeedProbe,
            enabled = !probe.isRunning,
            shape = CircleShape,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("run_speed_probe_button"),
          ) {
            if (probe.isRunning) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Measuring…")
            } else {
              Text(stringResource(R.string.action_run_probe))
            }
          }
        }
      }
    }

    // Serving Cell & Sensor Hardware Diagnostics Card
    item {
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CellTower,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Modem & Sensor Diagnostics",
              style = MaterialTheme.typography.titleLarge,
            )
          }
          Spacer(modifier = Modifier.height(12.dp))
          val s = state.signal
          DiagnosticRow("Network Type", s.networkKind.label)
          DiagnosticRow("Carrier", s.operatorName.ifBlank { "Unavailable" })
          DiagnosticRow("Band", s.bandLabel.ifBlank { "Waiting for CellInfo" })
          DiagnosticRow("NRARFCN / EARFCN", s.arfcn?.toString() ?: "—")
          DiagnosticRow("PCI (Physical Cell ID)", s.pci?.toString() ?: "—")
          DiagnosticRow("TAC", s.tac?.toString() ?: "—")
          DiagnosticRow("Cell ID (NCI / CI)", s.cellId?.toString() ?: "—")
          DiagnosticRow("SS-RSRP / RSRP", s.rsrpDbm?.let { "$it dBm" } ?: s.dbmFallback?.let { "$it dBm" } ?: "—")
          DiagnosticRow("CSI-RSRP", s.csiRsrpDbm?.let { "$it dBm" } ?: "—")
          DiagnosticRow("SS-SINR / SNR", s.sinrDb?.let { "$it dB" } ?: "—")
          DiagnosticRow("SS-RSRQ / RSRQ", s.rsrqDb?.let { "$it dB" } ?: "—")
          DiagnosticRow("Modem Update Source", s.sourceTag)
          DiagnosticRow("Sample Age", if (s.timestampMs > 0L) "${(state.lastModemAgeMs / 1000f).format1()}s ago" else "—")
          DiagnosticRow("Compass Sensor", "${state.orientation.sensorSource} (${state.orientation.accuracy.label})")
          DiagnosticRow("Z-Axis Frame", if (state.orientation.usedUprightRemap) "Upright Remap (>56°)" else "Planar Horizontal")
          DiagnosticRow("3D Cells Mapped", "${state.sampledVoxelCount}/${SignalMath.TOTAL_VOXELS}")
          DiagnosticRow("Pitch / Roll", "${state.orientation.pitchDeg.roundToInt()}° / ${state.orientation.rollDeg.roundToInt()}°")
        }
      }
    }
  }
}

@Composable
private fun LegendDot(
  color: androidx.compose.ui.graphics.Color,
  label: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Surface(
      shape = CircleShape,
      color = color,
      modifier = Modifier.size(8.dp),
    ) {}
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun DiagnosticRow(
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onBackground,
    )
  }
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
}

private fun Float.format1(): String = "%.1f".format(this)

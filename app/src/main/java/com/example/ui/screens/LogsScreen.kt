package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.logging.SinfigLogger
import com.example.core.logging.TraceCategory
import com.example.core.logging.TraceEntry
import com.example.core.logging.TraceLevel
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.viewmodel.SinfigUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
  state: SinfigUiState,
  logs: List<TraceEntry>,
  onClearLogs: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var selectedCategory by remember { mutableStateOf<TraceCategory?>(null) }

  val filteredLogs = remember(logs, selectedCategory) {
    val base = if (selectedCategory == null) logs else logs.filter { it.category == selectedCategory }
    base.asReversed()
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    item {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Text(
          text = "Traces & Logs",
          style = MaterialTheme.typography.headlineLarge,
        )
        Text(
          text = "Live modem callbacks, 3D pose remaps, auto-peak upgrades & storage events",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // Compact live summary telemetry strip
    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          LogStat("EVENTS", "${logs.size}")
          LogStat("VOXELS", "${state.sampledVoxelCount}")
          LogStat("Z-MODE", if (state.orientation.usedUprightRemap) "UPRIGHT" else "PLANAR")
          LogStat("ROT", "${state.orientation.displayRotationDeg}°")
        }
      }
    }

    // Export / Copy / Clear controls
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(
          onClick = {
            val text = SinfigLogger.exportText()
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Sinfig Trace Logs", text))
          },
          shape = CircleShape,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("copy_logs_button"),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Copy")
        }
        FilledTonalButton(
          onClick = {
            val intent = Intent(Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(Intent.EXTRA_SUBJECT, "Sinfig Diagnostic Trace Logs")
              putExtra(Intent.EXTRA_TEXT, SinfigLogger.exportText())
            }
            context.startActivity(Intent.createChooser(intent, "Share Trace Logs"))
          },
          shape = CircleShape,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("share_logs_button"),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Share")
        }
        FilledTonalButton(
          onClick = onClearLogs,
          shape = CircleShape,
          modifier = Modifier
            .height(48.dp)
            .testTag("clear_logs_button"),
        ) {
          Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear logs", modifier = Modifier.size(18.dp))
        }
      }
    }

    // Category filter chips
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 600.dp)
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = selectedCategory == null,
          onClick = { selectedCategory = null },
          label = { Text("ALL") },
        )
        TraceCategory.entries.forEach { cat ->
          FilterChip(
            selected = selectedCategory == cat,
            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
            label = { Text(cat.label) },
          )
        }
      }
    }

    if (filteredLogs.isEmpty()) {
      item {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        ) {
          Text(
            text = "No matching trace events yet. Rotate the phone or switch tabs to capture live sensor & modem traces.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp),
          )
        }
      }
    } else {
      items(filteredLogs, key = { it.id }) { entry ->
        TraceEntryCard(
          entry = entry,
          modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        )
      }
    }
  }
}

@Composable
private fun LogStat(label: String, value: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.primary,
    )
  }
}

@Composable
private fun TraceEntryCard(
  entry: TraceEntry,
  modifier: Modifier = Modifier,
) {
  val catColor = when (entry.category) {
    TraceCategory.TELEPHONY -> SignalEmerald
    TraceCategory.SENSOR -> SignalCyan
    TraceCategory.PEAK -> SignalAmber
    TraceCategory.STORAGE -> MaterialTheme.colorScheme.secondary
    TraceCategory.AUDIO -> MaterialTheme.colorScheme.tertiary
    TraceCategory.PROBE -> SignalEmerald
    TraceCategory.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
  }
  val timeStr = remember(entry.timestampMs) {
    SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.timestampMs))
  }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = if (entry.level == TraceLevel.ERROR) {
      SignalCoral.copy(alpha = 0.14f)
    } else {
      MaterialTheme.colorScheme.surfaceContainer
    },
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "${entry.category.label} · ${entry.level.name}",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = if (entry.level == TraceLevel.ERROR) SignalCoral else catColor,
        )
        Text(
          text = timeStr,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = entry.message,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onBackground,
      )
      if (entry.detail.isNotBlank()) {
        Text(
          text = entry.detail,
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

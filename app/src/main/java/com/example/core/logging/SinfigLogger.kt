package com.example.core.logging

import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TraceCategory(val label: String) {
  TELEPHONY("MODEM"),
  SENSOR("SENSOR"),
  PEAK("PEAK"),
  STORAGE("STORAGE"),
  AUDIO("AUDIO"),
  PROBE("SPEED"),
  SYSTEM("SYS"),
}

enum class TraceLevel {
  INFO,
  WARN,
  ERROR,
}

@Immutable
data class TraceEntry(
  val id: Long,
  val timestampMs: Long,
  val category: TraceCategory,
  val level: TraceLevel,
  val message: String,
  val detail: String = "",
) {
  fun formattedLine(): String {
    val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestampMs))
    val extra = if (detail.isNotBlank()) " | $detail" else ""
    return "[$time] [${category.label}] [${level.name}] $message$extra"
  }
}

/**
 * Lightweight in-memory ring-buffer trace logger mirrored to Logcat so users
 * can diagnose Android 16 modem refresh cadence, sensor accuracy drops, 3D pose
 * remapping, and automatic peak recalibrations directly inside the app.
 */
object SinfigLogger {
  private const val TAG = "SinfigTrace"
  private const val MAX_ENTRIES = 250

  private val _entries = MutableStateFlow<List<TraceEntry>>(emptyList())
  val entries: StateFlow<List<TraceEntry>> = _entries.asStateFlow()

  private var nextId = 1L

  fun info(category: TraceCategory, message: String, detail: String = "") {
    append(category, TraceLevel.INFO, message, detail)
  }

  fun warn(category: TraceCategory, message: String, detail: String = "") {
    append(category, TraceLevel.WARN, message, detail)
  }

  fun error(category: TraceCategory, message: String, detail: String = "") {
    append(category, TraceLevel.ERROR, message, detail)
  }

  fun clear() {
    _entries.value = emptyList()
  }

  fun exportText(): String =
    _entries.value.joinToString(separator = "\n") { it.formattedLine() }

  private fun append(
    category: TraceCategory,
    level: TraceLevel,
    message: String,
    detail: String,
  ) {
    val entry = TraceEntry(
      id = synchronized(this) { nextId++ },
      timestampMs = System.currentTimeMillis(),
      category = category,
      level = level,
      message = message,
      detail = detail,
    )
    try {
      val logMsg = if (detail.isNotBlank()) "[${category.label}] $message | $detail" else "[${category.label}] $message"
      when (level) {
        TraceLevel.INFO -> Log.d(TAG, logMsg)
        TraceLevel.WARN -> Log.w(TAG, logMsg)
        TraceLevel.ERROR -> Log.e(TAG, logMsg)
      }
    } catch (_: RuntimeException) {
      // Safe when invoked inside local JVM unit tests without android.util.Log stub
    }
    _entries.update { current ->
      val updated = current + entry
      if (updated.size > MAX_ENTRIES) updated.takeLast(MAX_ENTRIES) else updated
    }
  }
}

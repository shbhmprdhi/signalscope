package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Precision Instrument / Apple Find My inspired OLED Emerald + Obsidian palette
val SignalEmerald = Color(0xFF10E88A)
val SignalEmeraldDeep = Color(0xFF00B86B)
val SignalEmeraldGlow = Color(0xFF053824)
val SignalAmber = Color(0xFFFFB52E)
val SignalAmberDim = Color(0xFF423009)
val SignalCoral = Color(0xFFFF5E6C)
val SignalCoralDim = Color(0xFF3E1418)
val SignalCyan = Color(0xFF32D5FF)
val SignalSlateMuted = Color(0xFF6B7B85)

// OLED Dark Surfaces
val ObsidianBg = Color(0xFF060A0B)
val ObsidianSurface = Color(0xFF0E1518)
val ObsidianSurfaceHigh = Color(0xFF151F24)
val ObsidianSurfaceHighest = Color(0xFF1E2B31)
val ObsidianOutline = Color(0xFF28363D)
val ObsidianTextPrimary = Color(0xFFF3F8F6)
val ObsidianTextSecondary = Color(0xFF9EB0B8)

// Light Mode Surfaces
val FrostBg = Color(0xFFF2F6F4)
val FrostSurface = Color(0xFFFFFFFF)
val FrostSurfaceHigh = Color(0xFFE7EFEC)
val FrostSurfaceHighest = Color(0xFFDCE7E3)
val FrostOutline = Color(0xFFBCCBC5)
val FrostTextPrimary = Color(0xFF0A1613)
val FrostTextSecondary = Color(0xFF485C57)
val SignalEmeraldLight = Color(0xFF008F52)
val SignalAmberLight = Color(0xFFB86F00)
val SignalCoralLight = Color(0xFFD32F44)

/**
 * Semantic color ramp for cellular quality (0..100).
 * Keeps radar heatmap, polar chart, sparklines, and status badges unified.
 */
fun signalQualityColor(score: Float, isDark: Boolean = true): Color {
  return when {
    score >= 76f -> if (isDark) SignalEmerald else SignalEmeraldLight
    score >= 56f -> if (isDark) Color(0xFF5CE1A3) else Color(0xFF16A065)
    score >= 38f -> if (isDark) SignalAmber else SignalAmberLight
    else -> if (isDark) SignalCoral else SignalCoralLight
  }
}

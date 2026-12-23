package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.model.ThemePreference

val LocalIsDarkTheme = staticCompositionLocalOf { true }

private val SinfigDarkColorScheme = darkColorScheme(
  primary = SignalEmerald,
  onPrimary = ObsidianBg,
  primaryContainer = SignalEmeraldGlow,
  onPrimaryContainer = SignalEmerald,
  secondary = SignalCyan,
  onSecondary = ObsidianBg,
  secondaryContainer = ObsidianSurfaceHighest,
  onSecondaryContainer = ObsidianTextPrimary,
  tertiary = SignalAmber,
  onTertiary = ObsidianBg,
  tertiaryContainer = SignalAmberDim,
  onTertiaryContainer = SignalAmber,
  error = SignalCoral,
  onError = ObsidianBg,
  errorContainer = SignalCoralDim,
  onErrorContainer = SignalCoral,
  background = ObsidianBg,
  onBackground = ObsidianTextPrimary,
  surface = ObsidianSurface,
  onSurface = ObsidianTextPrimary,
  surfaceVariant = ObsidianSurfaceHigh,
  onSurfaceVariant = ObsidianTextSecondary,
  surfaceContainerLowest = ObsidianBg,
  surfaceContainerLow = ObsidianSurface,
  surfaceContainer = ObsidianSurfaceHigh,
  surfaceContainerHigh = ObsidianSurfaceHighest,
  outline = ObsidianOutline,
  outlineVariant = ObsidianSurfaceHighest,
)

private val SinfigLightColorScheme = lightColorScheme(
  primary = SignalEmeraldLight,
  onPrimary = FrostSurface,
  primaryContainer = Color(0xFFD2F7E5),
  onPrimaryContainer = Color(0xFF00381E),
  secondary = Color(0xFF006A87),
  onSecondary = FrostSurface,
  secondaryContainer = FrostSurfaceHigh,
  onSecondaryContainer = FrostTextPrimary,
  tertiary = SignalAmberLight,
  onTertiary = FrostSurface,
  tertiaryContainer = Color(0xFFFFECC4),
  onTertiaryContainer = Color(0xFF422600),
  error = SignalCoralLight,
  onError = FrostSurface,
  errorContainer = Color(0xFFFFE1E5),
  onErrorContainer = Color(0xFF560013),
  background = FrostBg,
  onBackground = FrostTextPrimary,
  surface = FrostSurface,
  onSurface = FrostTextPrimary,
  surfaceVariant = FrostSurfaceHigh,
  onSurfaceVariant = FrostTextSecondary,
  surfaceContainerLowest = FrostSurface,
  surfaceContainerLow = FrostBg,
  surfaceContainer = FrostSurfaceHigh,
  surfaceContainerHigh = FrostSurfaceHighest,
  outline = FrostOutline,
  outlineVariant = FrostSurfaceHighest,
)

private val SinfigShapes = Shapes(
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(18.dp),
  large = RoundedCornerShape(26.dp),
  extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun SinfigTheme(
  themePreference: ThemePreference = ThemePreference.OLED_DARK,
  content: @Composable () -> Unit,
) {
  val isDark = when (themePreference) {
    ThemePreference.OLED_DARK -> true
    ThemePreference.LIGHT -> false
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
  }
  val colorScheme = if (isDark) SinfigDarkColorScheme else SinfigLightColorScheme

  CompositionLocalProvider(LocalIsDarkTheme provides isDark) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = SinfigTypography,
      shapes = SinfigShapes,
      content = content,
    )
  }
}

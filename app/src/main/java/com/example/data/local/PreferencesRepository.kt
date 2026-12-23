package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppPreferences
import com.example.core.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sinfigDataStore: DataStore<Preferences> by preferencesDataStore(name = "sinfig_prefs")

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val HAPTICS = booleanPreferencesKey("haptics_enabled")
    val AUDIO_PING = booleanPreferencesKey("audio_ping_enabled")
    val SMOOTHING_ALPHA = floatPreferencesKey("smoothing_alpha")
    val TOLERANCE_DEG = floatPreferencesKey("tolerance_deg")
    val THEME = stringPreferencesKey("theme_preference")
    val PREFERRED_SUB_ID = intPreferencesKey("preferred_sub_id")
  }

  val preferences: Flow<AppPreferences> = context.sinfigDataStore.data.map { prefs ->
    val themeName = prefs[Keys.THEME] ?: ThemePreference.OLED_DARK.name
    val theme = runCatching { ThemePreference.valueOf(themeName) }
      .getOrDefault(ThemePreference.OLED_DARK)

    AppPreferences(
      hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
      audioPingEnabled = prefs[Keys.AUDIO_PING] ?: false,
      smoothingAlpha = (prefs[Keys.SMOOTHING_ALPHA] ?: 0.18f).coerceIn(0.08f, 0.36f),
      toleranceDeg = (prefs[Keys.TOLERANCE_DEG] ?: 12f).coerceIn(6f, 24f),
      themePreference = theme,
      preferredSubId = prefs[Keys.PREFERRED_SUB_ID],
    )
  }

  suspend fun setHaptics(enabled: Boolean) {
    context.sinfigDataStore.edit { it[Keys.HAPTICS] = enabled }
  }

  suspend fun setAudioPing(enabled: Boolean) {
    context.sinfigDataStore.edit { it[Keys.AUDIO_PING] = enabled }
  }

  suspend fun setSmoothingAlpha(alpha: Float) {
    context.sinfigDataStore.edit { it[Keys.SMOOTHING_ALPHA] = alpha.coerceIn(0.08f, 0.36f) }
  }

  suspend fun setToleranceDeg(deg: Float) {
    context.sinfigDataStore.edit { it[Keys.TOLERANCE_DEG] = deg.coerceIn(6f, 24f) }
  }

  suspend fun setTheme(theme: ThemePreference) {
    context.sinfigDataStore.edit { it[Keys.THEME] = theme.name }
  }

  suspend fun setPreferredSubId(subId: Int?) {
    context.sinfigDataStore.edit {
      if (subId == null) it.remove(Keys.PREFERRED_SUB_ID)
      else it[Keys.PREFERRED_SUB_ID] = subId
    }
  }
}

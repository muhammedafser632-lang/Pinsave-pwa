package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.pinSaveDataStore by preferencesDataStore(name = "pinsave_preferences")

class ThemePreferencesRepository(private val context: Context) {
  private val themeModeKey = stringPreferencesKey("theme_mode")

  val themeMode: Flow<ThemeMode> =
      context.pinSaveDataStore.data.map { prefs ->
        when (prefs[themeModeKey]) {
          ThemeMode.LIGHT.name -> ThemeMode.LIGHT
          ThemeMode.DARK.name -> ThemeMode.DARK
          else -> ThemeMode.SYSTEM
        }
      }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.pinSaveDataStore.edit { prefs -> prefs[themeModeKey] = mode.name }
  }
}

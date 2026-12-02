package com.spendwise.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spendwise.app.ui.theme.AppThemeId
import com.spendwise.app.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore: DataStore<Preferences> by preferencesDataStore(name = "spendwise_appearance")

class ThemePreferencesStore(private val context: Context) {
    companion object {
        private val KEY_UI_THEME = stringPreferencesKey("ui_theme")
        private val KEY_UI_MODE = stringPreferencesKey("ui_mode")
    }

    fun observeThemeId(): Flow<AppThemeId> =
        context.themeDataStore.data.map { prefs ->
            AppThemeId.fromWireKey(prefs[KEY_UI_THEME])
        }

    fun observeThemeMode(legacyFallback: String? = null): Flow<AppThemeMode> =
        context.themeDataStore.data.map { prefs ->
            val stored = prefs[KEY_UI_MODE] ?: legacyFallback
            AppThemeMode.fromWireKey(stored)
        }

    suspend fun setThemeId(themeId: AppThemeId) {
        context.themeDataStore.edit { prefs ->
            prefs[KEY_UI_THEME] = themeId.wireKey
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.themeDataStore.edit { prefs ->
            prefs[KEY_UI_MODE] = mode.wireKey
        }
    }
}

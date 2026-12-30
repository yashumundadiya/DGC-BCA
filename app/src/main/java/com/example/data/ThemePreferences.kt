package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dgcDataStore: DataStore<Preferences> by preferencesDataStore(name = "dgc_bca_prefs")

class ThemePreferences(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val dismissedVersionKey = stringPreferencesKey("dismissed_optional_version")
    private val localAlertsEnabledKey = booleanPreferencesKey("local_alerts_enabled")
    private val welcomeShownUidKey = stringPreferencesKey("welcome_shown_uid")

    val themeMode: Flow<ThemeMode> = context.dgcDataStore.data.map { prefs ->
        when (prefs[themeModeKey]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.DARK.name -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
    }

    val dismissedOptionalVersion: Flow<String> = context.dgcDataStore.data.map { prefs ->
        prefs[dismissedVersionKey] ?: ""
    }

    val localAlertsEnabled: Flow<Boolean> = context.dgcDataStore.data.map { prefs ->
        prefs[localAlertsEnabledKey] ?: true
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dgcDataStore.edit { it[themeModeKey] = mode.name }
    }

    suspend fun dismissOptionalVersion(version: String) {
        context.dgcDataStore.edit { it[dismissedVersionKey] = version }
    }

    suspend fun setLocalAlertsEnabled(enabled: Boolean) {
        context.dgcDataStore.edit { it[localAlertsEnabledKey] = enabled }
    }
}

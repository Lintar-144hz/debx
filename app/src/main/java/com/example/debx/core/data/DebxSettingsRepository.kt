package com.example.debx.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.debx.core.model.DebxUserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.debxDataStore: DataStore<Preferences> by preferencesDataStore(name = "debx_settings")

class DebxSettingsRepository(private val context: Context) {

    private object Keys {
        val TERMINAL_FONT_SIZE = intPreferencesKey("terminal_font_size")
        val CUSTOM_REPO_URL = stringPreferencesKey("custom_repo_url")
        val DEFAULT_SHELL = stringPreferencesKey("default_shell")
        val DISPLAY_WIDTH = intPreferencesKey("display_width")
        val DISPLAY_HEIGHT = intPreferencesKey("display_height")
        val DISPLAY_DPI = intPreferencesKey("display_dpi")
    }

    val settingsFlow: Flow<DebxUserSettings> = context.debxDataStore.data.map { prefs ->
        DebxUserSettings(
            terminalFontSizeSp = prefs[Keys.TERMINAL_FONT_SIZE] ?: 13,
            customRepoUrl = prefs[Keys.CUSTOM_REPO_URL] ?: "https://debx-repo.invalid/packages/arm64",
            defaultShell = prefs[Keys.DEFAULT_SHELL] ?: "/system/bin/sh",
            defaultDisplayWidth = prefs[Keys.DISPLAY_WIDTH] ?: 1280,
            defaultDisplayHeight = prefs[Keys.DISPLAY_HEIGHT] ?: 720,
            defaultDisplayDpi = prefs[Keys.DISPLAY_DPI] ?: 160
        )
    }

    suspend fun setTerminalFontSize(sizeSp: Int) {
        context.debxDataStore.edit { it[Keys.TERMINAL_FONT_SIZE] = sizeSp.coerceIn(10, 22) }
    }

    suspend fun setCustomRepoUrl(url: String) {
        context.debxDataStore.edit { it[Keys.CUSTOM_REPO_URL] = url.trim() }
    }

    suspend fun setDefaultShell(shellPath: String) {
        context.debxDataStore.edit { it[Keys.DEFAULT_SHELL] = shellPath.trim() }
    }

    suspend fun setDisplayDimensions(width: Int, height: Int, dpi: Int) {
        context.debxDataStore.edit {
            it[Keys.DISPLAY_WIDTH] = width
            it[Keys.DISPLAY_HEIGHT] = height
            it[Keys.DISPLAY_DPI] = dpi
        }
    }
}

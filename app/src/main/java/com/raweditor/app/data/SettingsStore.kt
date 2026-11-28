package com.raweditor.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 主题模式 */
enum class ThemeMode(val label: String) {
    System("跟随系统"),
    Light("浅色"),
    Dark("深色"),
}

/** 应用设置 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val exportFormat: ExportFormat = ExportFormat.Jpeg,
    val exportQuality: Int = 95,
)

private val Context.settingsDataStore by preferencesDataStore(name = "app_settings")

/** 应用设置持久化（DataStore） */
class SettingsStore(private val context: Context) {

    private val themeKey = stringPreferencesKey("theme_mode")
    private val formatKey = stringPreferencesKey("export_format")
    private val qualityKey = intPreferencesKey("export_quality")

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[themeKey] ?: ThemeMode.System.name)
            }.getOrDefault(ThemeMode.System),
            exportFormat = runCatching {
                ExportFormat.valueOf(prefs[formatKey] ?: ExportFormat.Jpeg.name)
            }.getOrDefault(ExportFormat.Jpeg),
            exportQuality = (prefs[qualityKey] ?: 95).coerceIn(60, 100),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[themeKey] = mode.name }
    }

    suspend fun setExportFormat(format: ExportFormat) {
        context.settingsDataStore.edit { it[formatKey] = format.name }
    }

    suspend fun setExportQuality(quality: Int) {
        context.settingsDataStore.edit { it[qualityKey] = quality.coerceIn(60, 100) }
    }
}

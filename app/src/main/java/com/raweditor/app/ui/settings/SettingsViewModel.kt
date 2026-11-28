package com.raweditor.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.raweditor.app.data.AppSettings
import com.raweditor.app.data.ExportFormat
import com.raweditor.app.data.SettingsStore
import com.raweditor.app.data.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)

    val settings = store.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings(),
    )

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { store.setThemeMode(mode) }

    fun setExportFormat(format: ExportFormat) = viewModelScope.launch { store.setExportFormat(format) }

    fun setExportQuality(quality: Int) = viewModelScope.launch { store.setExportQuality(quality) }
}

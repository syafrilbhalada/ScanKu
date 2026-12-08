package com.scanku.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "scanku_settings")

class SettingsStore(private val context: Context) {

    private object K {
        val filter = stringPreferencesKey("filter")
        val pageSize = stringPreferencesKey("page_size")
        val pdfQuality = intPreferencesKey("pdf_quality")
        val pdfMargin = intPreferencesKey("pdf_margin")
        val ocrLang = stringPreferencesKey("ocr_lang")
        val autoOcr = booleanPreferencesKey("auto_ocr")
        val autoCrop = booleanPreferencesKey("auto_crop")
        val showGrid = booleanPreferencesKey("show_grid")
        val theme = stringPreferencesKey("theme")
        val appLock = booleanPreferencesKey("app_lock")
        val docPrefix = stringPreferencesKey("doc_prefix")
        val searchablePdf = booleanPreferencesKey("searchable_pdf")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun update(block: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val next = block(prefs.toSettings())
            prefs[K.filter] = next.defaultFilter.name
            prefs[K.pageSize] = next.pageSize.name
            prefs[K.pdfQuality] = next.pdfQuality.coerceIn(30, 100)
            prefs[K.pdfMargin] = next.pdfMargin.coerceIn(0, 72)
            prefs[K.ocrLang] = next.ocrLang.name
            prefs[K.autoOcr] = next.autoOcr
            prefs[K.autoCrop] = next.autoCrop
            prefs[K.showGrid] = next.showGrid
            prefs[K.theme] = next.theme.name
            prefs[K.appLock] = next.appLock
            prefs[K.docPrefix] = next.docPrefix.ifBlank { "Scan" }
            prefs[K.searchablePdf] = next.searchableMinPdf
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            defaultFilter = enumOr(this[K.filter], d.defaultFilter),
            pageSize = enumOr(this[K.pageSize], d.pageSize),
            pdfQuality = this[K.pdfQuality] ?: d.pdfQuality,
            pdfMargin = this[K.pdfMargin] ?: d.pdfMargin,
            ocrLang = enumOr(this[K.ocrLang], d.ocrLang),
            autoOcr = this[K.autoOcr] ?: d.autoOcr,
            autoCrop = this[K.autoCrop] ?: d.autoCrop,
            showGrid = this[K.showGrid] ?: d.showGrid,
            theme = enumOr(this[K.theme], d.theme),
            appLock = this[K.appLock] ?: d.appLock,
            docPrefix = this[K.docPrefix] ?: d.docPrefix,
            searchableMinPdf = this[K.searchablePdf] ?: d.searchableMinPdf
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        runCatching { enumValueOf<T>(name ?: "") }.getOrDefault(default)
}

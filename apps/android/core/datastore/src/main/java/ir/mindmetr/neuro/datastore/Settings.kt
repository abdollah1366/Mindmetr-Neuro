package ir.mindmetr.neuro.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.settings by preferencesDataStore("neuro_settings")

class Settings(private val context: Context) {
    private val languageKey = stringPreferencesKey("language")
    private val themeKey = stringPreferencesKey("theme")
    val language = context.settings.data.map { it[languageKey] ?: "fa-IR" }
    val theme = context.settings.data.map { it[themeKey] ?: "system" }

    suspend fun language(tag: String) {
        require(tag in setOf("fa-IR", "en"))
        context.settings.edit { it[languageKey] = tag }
    }

    suspend fun theme(theme: String) {
        require(theme in setOf("system", "light", "dark"))
        context.settings.edit { it[themeKey] = theme }
    }
}

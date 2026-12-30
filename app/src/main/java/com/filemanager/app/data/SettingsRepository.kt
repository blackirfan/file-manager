package com.filemanager.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.filemanager.app.domain.SortField
import com.filemanager.app.domain.SortOrder
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val showHidden: Boolean = false,
    val gridView: Boolean = false,
    val sort: SortOrder = SortOrder(),
)

class SettingsRepository(context: Context) {
    private val store = context.dataStore

    val settings: Flow<Settings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            Settings(
                theme = enumOrDefault(prefs[THEME], ThemeMode.SYSTEM),
                dynamicColor = prefs[DYNAMIC_COLOR] ?: false,
                showHidden = prefs[SHOW_HIDDEN] ?: false,
                gridView = prefs[GRID_VIEW] ?: false,
                sort = SortOrder(enumOrDefault(prefs[SORT_FIELD], SortField.NAME), prefs[SORT_ASCENDING] ?: true),
            )
        }
        .distinctUntilChanged()

    suspend fun setTheme(value: ThemeMode) = store.edit { it[THEME] = value.name }
    suspend fun setDynamicColor(value: Boolean) = store.edit { it[DYNAMIC_COLOR] = value }
    suspend fun setShowHidden(value: Boolean) = store.edit { it[SHOW_HIDDEN] = value }
    suspend fun setGridView(value: Boolean) = store.edit { it[GRID_VIEW] = value }
    suspend fun setSort(value: SortOrder) = store.edit {
        it[SORT_FIELD] = value.field.name
        it[SORT_ASCENDING] = value.ascending
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val GRID_VIEW = booleanPreferencesKey("grid_view")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ASCENDING = booleanPreferencesKey("sort_ascending")
    }
}

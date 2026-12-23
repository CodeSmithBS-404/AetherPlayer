package com.aether.player.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aether.player.core.model.LibrarySort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aetherDataStore by preferencesDataStore(name = "aether_preferences")

class UserPreferences(private val context: Context) {

    val librarySort: Flow<LibrarySort> = context.aetherDataStore.data.map { prefs ->
        val raw = prefs[KEY_LIBRARY_SORT]
        LibrarySort.entries.firstOrNull { it.name == raw } ?: LibrarySort.DATE_DESC
    }

    suspend fun setLibrarySort(sort: LibrarySort) {
        context.aetherDataStore.edit { prefs ->
            prefs[KEY_LIBRARY_SORT] = sort.name
        }
    }

    private companion object {
        val KEY_LIBRARY_SORT = stringPreferencesKey("library_sort")
    }
}

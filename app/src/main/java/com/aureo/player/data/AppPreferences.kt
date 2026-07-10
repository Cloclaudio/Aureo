package com.aureo.player.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aureo_prefs")

/** The chosen browsing root and whether it is a direct-file (vs SAF tree) root. */
data class RootConfig(val uri: Uri, val direct: Boolean)

/** Persists the root folder selection across launches. */
class AppPreferences(private val context: Context) {

    private val keyRootUri = stringPreferencesKey("root_uri")
    private val keyRootDirect = booleanPreferencesKey("root_direct")

    val root: Flow<RootConfig?> = context.dataStore.data.map { prefs ->
        val uri = prefs[keyRootUri]?.let(Uri::parse) ?: return@map null
        RootConfig(uri, prefs[keyRootDirect] ?: false)
    }

    suspend fun setRoot(uri: Uri, direct: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[keyRootUri] = uri.toString()
            prefs[keyRootDirect] = direct
        }
    }

    suspend fun clearRoot() {
        context.dataStore.edit { prefs ->
            prefs.remove(keyRootUri)
            prefs.remove(keyRootDirect)
        }
    }
}

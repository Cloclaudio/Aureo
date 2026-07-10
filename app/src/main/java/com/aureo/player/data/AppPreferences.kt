package com.aureo.player.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aureo.player.playback.OutputRoute
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aureo_prefs")

/** The chosen browsing root and whether it is a direct-file (vs SAF tree) root. */
data class RootConfig(val uri: Uri, val direct: Boolean)

/** The narrow preference surface the browser needs — lets tests substitute a fake. */
interface SortPreferences {
    val sortOrder: Flow<SortOrder>
    suspend fun setSortOrder(order: SortOrder)
}

/**
 * Persists user settings across launches. A single instance is exposed by
 * [com.aureo.player.AureoApplication] — inject it rather than constructing new ones.
 */
class AppPreferences(private val context: Context) : SortPreferences {

    private val keyRootUri = stringPreferencesKey("root_uri")
    private val keyRootDirect = booleanPreferencesKey("root_direct")
    private val keyOutputRoute = stringPreferencesKey("output_route")
    private val keySortOrder = stringPreferencesKey("sort_order")
    private val keyEqEnabled = booleanPreferencesKey("eq_enabled")
    private val keyEqLevels = stringPreferencesKey("eq_levels")
    private val keyEqPreset = intPreferencesKey("eq_preset")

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

    val outputRoute: Flow<OutputRoute> = context.dataStore.data.map { prefs ->
        when (prefs[keyOutputRoute]) {
            OutputRoute.USB_NATIVE.name -> OutputRoute.USB_NATIVE
            else -> OutputRoute.AUTO
        }
    }

    suspend fun setOutputRoute(route: OutputRoute) {
        context.dataStore.edit { prefs -> prefs[keyOutputRoute] = route.name }
    }

    override val sortOrder: Flow<SortOrder> = context.dataStore.data.map { prefs ->
        prefs[keySortOrder]?.let { name -> runCatching { SortOrder.valueOf(name) }.getOrNull() }
            ?: SortOrder.NAME_ASC
    }

    override suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { prefs -> prefs[keySortOrder] = order.name }
    }

    // --- Equalizer ---

    val eqEnabled: Flow<Boolean> = context.dataStore.data.map { it[keyEqEnabled] ?: false }

    /** Per-band levels in millibels, encoded as a comma-separated list. */
    val eqLevels: Flow<List<Int>> = context.dataStore.data.map { prefs ->
        prefs[keyEqLevels]?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
    }

    /** Selected preset index, or -1 for a custom (manual) setting. */
    val eqPreset: Flow<Int> = context.dataStore.data.map { it[keyEqPreset] ?: -1 }

    suspend fun setEqEnabled(enabled: Boolean) {
        context.dataStore.edit { it[keyEqEnabled] = enabled }
    }

    suspend fun setEqLevels(levels: List<Int>) {
        context.dataStore.edit { it[keyEqLevels] = levels.joinToString(",") }
    }

    suspend fun setEqPreset(preset: Int) {
        context.dataStore.edit { it[keyEqPreset] = preset }
    }
}

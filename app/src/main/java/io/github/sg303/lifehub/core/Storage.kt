package io.github.sg303.lifehub.core

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.sg303.lifehub.widget.Snapshot
import io.github.sg303.lifehub.widget.WidgetConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

// One DataStore per file and process; the delegates guarantee that.
private val Context.settingsStore by preferencesDataStore(name = "settings")

// Kept in its own file so Android backup can exclude it (see data_extraction_rules.xml).
private val Context.cacheStore by preferencesDataStore(name = "widget_cache")

private val StorageJson = Json { ignoreUnknownKeys = true }

/** Device-local configuration. life-hub stays the source of truth for user data. */
class Settings(context: Context) {
    private val store = context.applicationContext.settingsStore

    val origin: Flow<ServerOrigin?> = store.data.map { ServerOrigin.fromStored(it[SERVER]) }
    val refreshMinutes: Flow<Int> = store.data.map { prefs ->
        prefs[REFRESH_MINUTES]?.takeIf { it in REFRESH_CHOICES } ?: DEFAULT_REFRESH_MINUTES
    }

    suspend fun origin(): ServerOrigin? = origin.first()

    suspend fun setOrigin(origin: ServerOrigin) {
        store.edit { it[SERVER] = origin.value }
    }

    suspend fun refreshMinutes(): Int = refreshMinutes.first()

    suspend fun setRefreshMinutes(minutes: Int) {
        require(minutes in REFRESH_CHOICES)
        store.edit { it[REFRESH_MINUTES] = minutes }
    }

    /** When the last widget mutation finished; the app reloads the WebView if it is newer. */
    suspend fun lastMutationAt(): Long = store.data.first()[LAST_MUTATION] ?: 0L

    suspend fun markMutation(at: Long) {
        store.edit { it[LAST_MUTATION] = at }
    }

    fun widgetConfig(appWidgetId: Int): Flow<WidgetConfig?> =
        store.data.map { prefs -> prefs[widgetKey(appWidgetId)]?.let(::decodeConfig) }

    suspend fun widgetConfigs(appWidgetIds: List<Int>): Map<Int, WidgetConfig> {
        val prefs = store.data.first()
        return appWidgetIds.associateWith { id -> prefs[widgetKey(id)]?.let(::decodeConfig) ?: WidgetConfig() }
    }

    suspend fun setWidgetConfig(appWidgetId: Int, config: WidgetConfig) {
        store.edit { it[widgetKey(appWidgetId)] = StorageJson.encodeToString(config) }
    }

    suspend fun removeWidgetConfigs(appWidgetIds: IntArray) {
        store.edit { prefs -> appWidgetIds.forEach { prefs.remove(widgetKey(it)) } }
    }

    private fun decodeConfig(json: String): WidgetConfig? =
        runCatching { StorageJson.decodeFromString<WidgetConfig>(json) }.getOrNull()

    companion object {
        val REFRESH_CHOICES = listOf(15, 30, 60)
        const val DEFAULT_REFRESH_MINUTES = 30

        private val SERVER = stringPreferencesKey("server_origin")
        private val REFRESH_MINUTES = intPreferencesKey("refresh_minutes")
        private val LAST_MUTATION = longPreferencesKey("last_native_mutation_at")
        private fun widgetKey(appWidgetId: Int) = stringPreferencesKey("widget.$appWidgetId")
    }
}

/** The widget display cache. Unreadable data (e.g. after a schema change) counts as empty. */
class WidgetCache(context: Context) {
    private val store = context.applicationContext.cacheStore

    val snapshot: Flow<Snapshot?> = store.data.map { prefs -> prefs[SNAPSHOT]?.let(::decode) }

    suspend fun read(): Snapshot? = snapshot.first()

    suspend fun update(transform: (Snapshot?) -> Snapshot?) {
        store.edit { prefs ->
            val next = transform(prefs[SNAPSHOT]?.let(::decode))
            if (next == null) prefs.remove(SNAPSHOT) else prefs[SNAPSHOT] = StorageJson.encodeToString(next)
        }
    }

    suspend fun clear() = update { null }

    private fun decode(json: String): Snapshot? =
        runCatching { StorageJson.decodeFromString<Snapshot>(json) }.getOrNull()?.takeIf { it.schema == Snapshot.SCHEMA }

    private companion object {
        val SNAPSHOT = stringPreferencesKey("snapshot")
    }
}

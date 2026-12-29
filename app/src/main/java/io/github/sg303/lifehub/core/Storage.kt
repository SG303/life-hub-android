package io.github.sg303.lifehub.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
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
import java.time.LocalDate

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

    /** Agent chats already notified: thread id to the `updatedAt` the notification was for. */
    suspend fun notifiedChats(): Map<Long, String> = store.data.first()[NOTIFIED_CHATS]
        ?.let { runCatching { StorageJson.decodeFromString<Map<Long, String>>(it) }.getOrNull() }
        ?: emptyMap()

    suspend fun setNotifiedChats(notified: Map<Long, String>) {
        store.edit { it[NOTIFIED_CHATS] = StorageJson.encodeToString(notified) }
    }

    /** The day the due-task check last reached the server. */
    suspend fun tasksNotifiedOn(): LocalDate? = store.data.first()[TASKS_NOTIFIED_ON]
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    suspend fun setTasksNotifiedOn(date: LocalDate) {
        store.edit { it[TASKS_NOTIFIED_ON] = date.toString() }
    }

    /** Android shows its permission dialog once from the settings; later taps open Android's settings. */
    suspend fun notificationPermissionAsked(): Boolean = store.data.first()[NOTIFICATION_PERMISSION_ASKED] ?: false

    suspend fun markNotificationPermissionAsked() {
        store.edit { it[NOTIFICATION_PERMISSION_ASKED] = true }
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
        private val NOTIFIED_CHATS = stringPreferencesKey("notified_chats")
        private val TASKS_NOTIFIED_ON = stringPreferencesKey("tasks_notified_on")
        private val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
        private fun widgetKey(appWidgetId: Int) = stringPreferencesKey("widget.$appWidgetId")
    }
}

/** The widget display cache, plus what is only true on this device. Unreadable data (e.g. after a schema change) counts as empty. */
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

    /** "Bitte neu anmelden" was notified; once is enough until a request works again. */
    suspend fun signInNotified(): Boolean = store.data.first()[SIGN_IN_NOTIFIED] ?: false

    suspend fun setSignInNotified(notified: Boolean) {
        store.edit { it[SIGN_IN_NOTIFIED] = notified }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }

    private fun decode(json: String): Snapshot? =
        runCatching { StorageJson.decodeFromString<Snapshot>(json) }.getOrNull()?.takeIf { it.schema == Snapshot.SCHEMA }

    private companion object {
        val SNAPSHOT = stringPreferencesKey("snapshot")
        val SIGN_IN_NOTIFIED = booleanPreferencesKey("sign_in_notified")
    }
}

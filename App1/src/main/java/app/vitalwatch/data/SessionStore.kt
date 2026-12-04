package app.vitalwatch.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.vitalwatch.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("vitalwatch")

data class Session(val accessToken: String, val refreshToken: String, val user: User)

data class Settings(
    val serverUrl: String = BuildConfig.DEFAULT_SERVER_URL,
    val ntfyUrl: String = BuildConfig.DEFAULT_NTFY_URL,
)

/**
 * Sessao e configuracao em DataStore, com copia em memoria: o cliente HTTP le o
 * token a cada requisicao sem tocar no disco.
 */
class SessionStore(private val context: Context, private val json: Json) {
    private object Keys {
        val access = stringPreferencesKey("access")
        val refresh = stringPreferencesKey("refresh")
        val user = stringPreferencesKey("user")
        val server = stringPreferencesKey("server")
        val ntfy = stringPreferencesKey("ntfy")
        val topics = stringPreferencesKey("topics")
        val ntfySince = stringPreferencesKey("ntfy_since")
    }

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    suspend fun load() {
        val p = context.dataStore.data.first()
        _settings.value = Settings(
            serverUrl = p[Keys.server] ?: BuildConfig.DEFAULT_SERVER_URL,
            ntfyUrl = p[Keys.ntfy] ?: BuildConfig.DEFAULT_NTFY_URL,
        )
        val access = p[Keys.access]
        val refresh = p[Keys.refresh]
        val user = p[Keys.user]?.let { runCatching { json.decodeFromString<User>(it) }.getOrNull() }
        _session.value = if (access != null && refresh != null && user != null) Session(access, refresh, user) else null
    }

    suspend fun saveSession(s: Session) {
        _session.value = s
        context.dataStore.edit {
            it[Keys.access] = s.accessToken
            it[Keys.refresh] = s.refreshToken
            it[Keys.user] = json.encodeToString(s.user)
        }
    }

    suspend fun updateTokens(t: TokenPair) {
        val current = _session.value ?: return
        saveSession(current.copy(accessToken = t.accessToken, refreshToken = t.refreshToken))
    }

    suspend fun updateUser(u: User) {
        val current = _session.value ?: return
        saveSession(current.copy(user = u))
    }

    suspend fun clearSession() {
        _session.value = null
        context.dataStore.edit {
            it.remove(Keys.access)
            it.remove(Keys.refresh)
            it.remove(Keys.user)
            it.remove(Keys.topics)
            it.remove(Keys.ntfySince)
        }
    }

    suspend fun saveSettings(s: Settings) {
        _settings.value = s
        context.dataStore.edit {
            it[Keys.server] = s.serverUrl
            it[Keys.ntfy] = s.ntfyUrl
        }
    }

    suspend fun alertTopics(): List<String> = read(Keys.topics)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    suspend fun saveAlertTopics(topics: List<String>) {
        context.dataStore.edit { it[Keys.topics] = topics.sorted().joinToString(",") }
    }

    suspend fun ntfySince(): String? = read(Keys.ntfySince)

    suspend fun saveNtfySince(id: String) {
        context.dataStore.edit { it[Keys.ntfySince] = id }
    }

    private suspend fun read(key: Preferences.Key<String>): String? = context.dataStore.data.first()[key]
}

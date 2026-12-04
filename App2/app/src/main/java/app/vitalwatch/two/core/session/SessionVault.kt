package app.vitalwatch.two.core.session

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.vitalwatch.two.domain.Me
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json

data class Session(val accessToken: String, val refreshToken: String, val me: Me)

/** Tudo que o app guarda entre aberturas. `ready` fica falso so ate a primeira leitura. */
data class Vault(
    val ready: Boolean = false,
    val session: Session? = null,
    val serverUrl: String = "",
    val watchTopics: List<String> = emptyList(),
)

private val Context.store by preferencesDataStore("vitalwatch2")

interface TokenKeeper {
    val current: Session?
    val serverUrl: String
    suspend fun saveTokens(access: String, refresh: String)
    suspend fun signOut()
}

class SessionVault(private val context: Context, private val json: Json, private val defaultUrl: String) : TokenKeeper {
    private val access = stringPreferencesKey("access")
    private val refresh = stringPreferencesKey("refresh")
    private val me = stringPreferencesKey("me")
    private val server = stringPreferencesKey("server")
    private val topics = stringPreferencesKey("topics")

    private val _state = MutableStateFlow(Vault(serverUrl = defaultUrl))
    val state: StateFlow<Vault> = _state.asStateFlow()

    override val current get() = _state.value.session
    override val serverUrl get() = _state.value.serverUrl.ifBlank { defaultUrl }

    suspend fun load() {
        val p = context.store.data.first()
        val user = p[me]?.let { runCatching { json.decodeFromString(Me.serializer(), it) }.getOrNull() }
        val a = p[access]
        val r = p[refresh]
        _state.value = Vault(
            ready = true,
            session = if (a != null && r != null && user != null) Session(a, r, user) else null,
            serverUrl = p[server] ?: defaultUrl,
            watchTopics = p[topics]?.split('\n')?.filter(String::isNotBlank).orEmpty(),
        )
    }

    suspend fun signIn(accessToken: String, refreshToken: String, user: Me) {
        write {
            it[access] = accessToken
            it[refresh] = refreshToken
            it[me] = json.encodeToString(Me.serializer(), user)
        }
        _state.update { it.copy(session = Session(accessToken, refreshToken, user)) }
    }

    override suspend fun saveTokens(access: String, refresh: String) {
        val s = current ?: return
        write {
            it[this.access] = access
            it[this.refresh] = refresh
        }
        _state.update { it.copy(session = s.copy(accessToken = access, refreshToken = refresh)) }
    }

    suspend fun saveMe(user: Me) {
        val s = current ?: return
        write { it[me] = json.encodeToString(Me.serializer(), user) }
        _state.update { it.copy(session = s.copy(me = user)) }
    }

    override suspend fun signOut() {
        write {
            it.remove(access)
            it.remove(refresh)
            it.remove(me)
            it.remove(topics)
        }
        _state.update { it.copy(session = null, watchTopics = emptyList()) }
    }

    suspend fun saveServerUrl(url: String) {
        val clean = url.trim().trimEnd('/').ifBlank { defaultUrl }
        write { it[server] = clean }
        _state.update { it.copy(serverUrl = clean) }
    }

    suspend fun saveTopics(list: List<String>) {
        if (list == _state.value.watchTopics) return
        write { it[topics] = list.joinToString("\n") }
        _state.update { it.copy(watchTopics = list) }
    }

    private suspend fun write(block: (MutablePreferences) -> Unit) {
        context.store.edit { block(it) }
    }
}

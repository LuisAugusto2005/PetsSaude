package app.vitalwatch

import android.app.Application
import android.content.Context
import app.vitalwatch.data.ApiClient
import app.vitalwatch.data.Repository
import app.vitalwatch.data.SessionStore
import app.vitalwatch.data.TokenPair
import app.vitalwatch.data.TokenSource
import app.vitalwatch.notifications.AlertListenerService
import app.vitalwatch.notifications.Notifier
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

class VitalWatchApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Pequeno e local: a primeira tela precisa saber se ha sessao antes de desenhar.
        runBlocking { container.store.load() }
        Notifier.createChannels(this)
    }
}

class AppContainer(private val context: Context) {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }
    val store = SessionStore(context, json)

    private val tokens = object : TokenSource {
        override fun baseUrl() = store.settings.value.serverUrl
        override fun accessToken() = store.session.value?.accessToken
        override fun refreshToken() = store.session.value?.refreshToken
        override suspend fun onTokensRefreshed(tokens: TokenPair) = store.updateTokens(tokens)
        override suspend fun onSessionExpired() {
            store.clearSession()
            AlertListenerService.sync(context, emptyList())
        }
    }

    val api = ApiClient(tokens, json)
    val repository = Repository(api, store)
}

val Context.container: AppContainer get() = (applicationContext as VitalWatchApp).container

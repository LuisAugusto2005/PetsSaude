package app.vitalwatch.two

import android.app.Application
import app.vitalwatch.two.core.net.Http
import app.vitalwatch.two.core.session.SessionVault
import app.vitalwatch.two.data.Api
import app.vitalwatch.two.data.Board
import app.vitalwatch.two.feature.watch.Notices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** Container manual: cada peca criada uma vez, sem framework de injecao. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob())
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }
    lateinit var vault: SessionVault
        private set
    lateinit var http: Http
        private set
    lateinit var api: Api
        private set
    lateinit var board: Board
        private set

    override fun onCreate() {
        super.onCreate()
        vault = SessionVault(this, json, BuildConfig.DEFAULT_SERVER_URL)
        http = Http(vault, json)
        api = Api(http, vault)
        board = Board(api, vault)
        Notices.createChannels(this)
        scope.launch { vault.load() }
    }
}

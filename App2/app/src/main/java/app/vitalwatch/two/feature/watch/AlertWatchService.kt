package app.vitalwatch.two.feature.watch

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.vitalwatch.two.App
import app.vitalwatch.two.BuildConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Escuta, por stream do ntfy, os canais de alerta das pessoas acompanhadas. Fica em
 * primeiro plano para o Android nao matar a conexao com o app fechado.
 */
class AlertWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS) // o ntfy manda keepalive a cada ~45 s
        .build()
    private val seen = ArrayDeque<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as App
        ServiceCompat.startForeground(
            this, 7, Notices.listening(this, app.vault.state.value.watchTopics.size),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0,
        )
        scope.launch {
            app.vault.state.map { (it.session != null) to it.watchTopics }.distinctUntilChanged().collectLatest { (signedIn, topics) ->
                if (!signedIn || topics.isEmpty()) {
                    stopSelf()
                    return@collectLatest
                }
                listen(topics)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun listen(topics: List<String>) {
        val json = (application as App).json
        var since: String? = null
        var wait = 2_000L
        while (scope.isActive) {
            val url = BuildConfig.NTFY_URL.trimEnd('/') + "/" + topics.joinToString(",") + "/json" + (since?.let { "?since=$it" } ?: "")
            try {
                runInterruptible {
                    client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                        if (!res.isSuccessful) throw java.io.IOException("ntfy ${res.code}")
                        wait = 2_000L
                        val source = res.body!!.source()
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            val msg = runCatching { json.decodeFromString(NtfyMessage.serializer(), line) }.getOrNull() ?: continue
                            since = msg.id ?: since
                            if (msg.event != "message" || msg.id == null || !remember(msg.id)) continue
                            Notices.alarm(
                                this, msg.id.hashCode(),
                                msg.title ?: "Alerta VitalWatch",
                                msg.message ?: "Alguém que você acompanha precisa de atenção",
                                urgent = (msg.priority ?: 3) >= 4,
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
            if (since == null) since = (System.currentTimeMillis() / 1000).toString()
            delay(wait)
            wait = (wait * 2).coerceAtMost(60_000L)
        }
    }

    /** Evita notificar duas vezes a mesma mensagem ao reconectar. */
    private fun remember(id: String): Boolean {
        if (id in seen) return false
        seen.addLast(id)
        if (seen.size > 200) seen.removeFirst()
        return true
    }

    @Serializable
    private data class NtfyMessage(
        val id: String? = null,
        val event: String? = null,
        val title: String? = null,
        val message: String? = null,
        val priority: Int? = null,
    )

    companion object {
        fun sync(ctx: Context, on: Boolean) {
            val intent = Intent(ctx, AlertWatchService::class.java)
            if (on) runCatching { ContextCompat.startForegroundService(ctx, intent) } else ctx.stopService(intent)
        }
    }
}

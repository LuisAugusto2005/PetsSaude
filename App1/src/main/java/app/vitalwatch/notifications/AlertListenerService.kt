package app.vitalwatch.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.vitalwatch.R
import app.vitalwatch.container
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Escuta os topicos ntfy dos pacientes (o gateway publica la cada alerta) e vira
 * cada mensagem numa notificacao do app. Servico em primeiro plano porque o Android
 * mata conexao aberta de app em segundo plano.
 */
class AlertListenerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var call: Call? = null

    // O ntfy manda keepalive a cada ~45 s; sem nada em 90 s a conexao morreu.
    private val http = OkHttpClient.Builder()
        .readTimeout(90, TimeUnit.SECONDS)
        .connectTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationCompat.Builder(this, Notifier.CHANNEL_LISTENER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Ouvindo alertas")
            .setContentText("Você será avisado se algum paciente precisar de atenção.")
            .setOngoing(true)
            .setContentIntent(Notifier.openAlertsIntent(this, 0))
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0
        ServiceCompat.startForeground(this, FOREGROUND_ID, notification, type)
        job?.cancel()
        call?.cancel()
        job = scope.launch { listenLoop() }
        return START_STICKY
    }

    private suspend fun listenLoop() {
        val store = container.store
        val json = container.json
        var backoffMs = 2_000L
        while (scope.isActive) {
            val topics = store.alertTopics()
            if (topics.isEmpty() || store.session.value == null) {
                stopSelf()
                return
            }
            val since = store.ntfySince() ?: "10m"
            val url = "${store.settings.value.ntfyUrl.trimEnd('/')}/${topics.joinToString(",")}/json?since=$since"
            try {
                val c = http.newCall(Request.Builder().url(url).build()).also { call = it }
                c.execute().use { res ->
                    if (!res.isSuccessful) error("ntfy respondeu ${res.code}")
                    backoffMs = 2_000L
                    val source = res.body!!.source()
                    while (scope.isActive) {
                        val line = source.readUtf8Line() ?: break
                        val msg = runCatching { json.decodeFromString(NtfyMessage.serializer(), line) }.getOrNull() ?: continue
                        if (msg.event != "message") continue
                        store.saveNtfySince(msg.id)
                        Notifier.showAlert(
                            this,
                            msg.id.hashCode(),
                            msg.title ?: "Alerta VitalWatch",
                            msg.message ?: "",
                            critical = (msg.priority ?: 3) >= 4,
                        )
                    }
                }
            } catch (_: Exception) {
                // Sem rede ou ntfy fora: tenta de novo com espera crescente.
            }
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(60_000L)
        }
    }

    override fun onDestroy() {
        call?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    @Serializable
    private data class NtfyMessage(
        val id: String = "",
        val event: String = "",
        val title: String? = null,
        val message: String? = null,
        val priority: Int? = null,
    )

    companion object {
        private const val FOREGROUND_ID = 1

        /** Liga o servico se houver topicos e permissao de notificar; senao desliga. */
        fun sync(context: Context, topics: List<String>) {
            val intent = Intent(context, AlertListenerService::class.java)
            if (topics.isEmpty() || !Notifier.canNotify(context)) {
                context.stopService(intent)
                return
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}

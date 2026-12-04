package app.vitalwatch.two

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.vitalwatch.two.feature.watch.Notices
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** Tocar numa notificacao de alerta pede para abrir a aba Alertas. */
    private val openAlerts = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consume(intent)
        setContent { Root(openAlerts) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consume(intent)
    }

    private fun consume(intent: Intent?) {
        if (intent?.getBooleanExtra(Notices.OPEN_ALERTS, false) == true) {
            openAlerts.value = true
            intent.removeExtra(Notices.OPEN_ALERTS)
        }
    }
}

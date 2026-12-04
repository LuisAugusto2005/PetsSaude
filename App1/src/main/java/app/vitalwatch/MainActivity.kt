package app.vitalwatch

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import app.vitalwatch.notifications.Notifier
import app.vitalwatch.ui.nav.AppNav
import app.vitalwatch.ui.nav.OpenRequest
import app.vitalwatch.ui.theme.VitalWatchTheme

class MainActivity : ComponentActivity() {
    private val openRequest = OpenRequest()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            VitalWatchTheme {
                Surface(color = MaterialTheme.colorScheme.background) { AppNav(openRequest) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.getStringExtra(Notifier.EXTRA_OPEN) == Notifier.OPEN_ALERTS) openRequest.alerts++
    }
}

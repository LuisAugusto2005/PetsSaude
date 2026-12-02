package app.vitalwatch.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.vitalwatch.MainActivity
import app.vitalwatch.R

object Notifier {
    const val CHANNEL_CRITICAL = "alerts_critical"
    const val CHANNEL_WARN = "alerts_warn"
    const val CHANNEL_LISTENER = "listener"
    const val EXTRA_OPEN = "open"
    const val OPEN_ALERTS = "alerts"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_CRITICAL, "Alertas críticos", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Queda e botão de pânico"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
                },
                NotificationChannel(CHANNEL_WARN, "Avisos", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Tremor e movimento atípico"
                },
                NotificationChannel(CHANNEL_LISTENER, "Escuta de alertas", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Mantém o app ouvindo os alertas em segundo plano"
                    setShowBadge(false)
                },
            ),
        )
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openAlertsIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN, OPEN_ALERTS)
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun showAlert(context: Context, id: Int, title: String, message: String, critical: Boolean) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, if (critical) CHANNEL_CRITICAL else CHANNEL_WARN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAlertsIntent(context, id))
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(id, n)
    }
}

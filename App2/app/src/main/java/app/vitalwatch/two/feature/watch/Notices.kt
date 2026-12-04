package app.vitalwatch.two.feature.watch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.vitalwatch.two.MainActivity
import app.vitalwatch.two.R

object Notices {
    const val ALERTS = "alertas"
    const val LISTENING = "escutando"
    const val OPEN_ALERTS = "open_alerts"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val alarm = NotificationChannel(ALERTS, "Alertas de queda e pânico", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Toca quando alguém que você acompanha precisa de ajuda"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 800)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
        }
        val quiet = NotificationChannel(LISTENING, "Escutando alertas", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Aviso fixo enquanto o app escuta os alertas"
            setShowBadge(false)
        }
        nm.createNotificationChannels(listOf(alarm, quiet))
    }

    fun openAlerts(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 1,
        Intent(ctx, MainActivity::class.java).putExtra(OPEN_ALERTS, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun listening(ctx: Context, count: Int) = NotificationCompat.Builder(ctx, LISTENING)
        .setSmallIcon(R.drawable.ic_notice)
        .setContentTitle("Escutando alertas")
        .setContentText(if (count == 1) "1 pessoa acompanhada" else "$count pessoas acompanhadas")
        .setContentIntent(openAlerts(ctx))
        .setOngoing(true)
        .setSilent(true)
        .build()

    fun alarm(ctx: Context, id: Int, title: String, body: String, urgent: Boolean) {
        val n = NotificationCompat.Builder(ctx, ALERTS)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setColor(0xFFD6453D.toInt())
            .setAutoCancel(true)
            .setContentIntent(openAlerts(ctx))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) } // sem permissao: some em silencio
    }
}

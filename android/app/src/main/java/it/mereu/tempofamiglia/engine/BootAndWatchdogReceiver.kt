package it.mereu.tempofamiglia.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import it.mereu.tempofamiglia.MainActivity

/**
 * Riavvia il servizio di controllo dopo il boot, l'aggiornamento dell'app o il watchdog.
 * Su Android 14/15/16 gestisce in modo sicuro eventuali ForegroundServiceStartNotAllowedException.
 */
class BootAndWatchdogReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == MonitorForegroundService.ACTION_WATCHDOG
        ) {
            val started = MonitorForegroundService.startSafely(context)
            MonitorForegroundService.scheduleWatchdog(
                context,
                if (started) MonitorForegroundService.WATCHDOG_INTERVAL_MS else 120_000L
            )
            if (!started && action == Intent.ACTION_BOOT_COMPLETED) {
                showRestartHintNotification(context)
            }
        }
    }

    private fun showRestartHintNotification(context: Context) {
        if (!PermissionHelper.hasNotifications(context)) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "tempo_famiglia_warnings"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "Avvisi", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                101,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Riattiva Tempo Famiglia")
                .setContentText("Tocca per riprendere il monitoraggio delle categorie dopo il riavvio.")
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(1002, n)
        }
    }
}

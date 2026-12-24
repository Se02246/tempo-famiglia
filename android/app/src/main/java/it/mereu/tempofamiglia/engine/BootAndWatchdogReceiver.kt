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
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.DeviceRolePolicy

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
            val snap = AppRepository.get(context.applicationContext).state.value
            if (!DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)) {
                MonitorForegroundService.cancelWatchdog(context)
                return
            }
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
                    NotificationChannel(
                        channelId,
                        context.getString(R.string.notif_channel_restart),
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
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
                .setContentTitle(context.getString(R.string.notif_restart_title))
                .setContentText(context.getString(R.string.notif_restart_text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(1002, n)
        }
    }
}

package it.mereu.tempofamiglia.engine

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import it.mereu.tempofamiglia.MainActivity
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MonitorForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var syncJob: Job? = null
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val controller = MonitorController.get(applicationContext)
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> controller.onScreenStateChanged(false)
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> controller.onScreenStateChanged(true)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val snap = AppRepository.get(applicationContext).state.value
        if (!DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)) {
            cancelWatchdog(applicationContext)
            isRunning = false
            stopSelf()
            return
        }
        isRunning = true
        ensureChannel()
        if (!startForegroundSafe()) return
        registerScreenReceiver()
        scheduleWatchdog(applicationContext, WATCHDOG_INTERVAL_MS)
        startLoops()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val snap = AppRepository.get(applicationContext).state.value
        if (!DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)) {
            cancelWatchdog(applicationContext)
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!startForegroundSafe()) return START_NOT_STICKY
        if (monitorJob?.isActive != true || syncJob?.isActive != true) {
            startLoops()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        val snap = AppRepository.get(applicationContext).state.value
        if (DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)) {
            scheduleWatchdog(applicationContext, 15_000L)
        } else {
            cancelWatchdog(applicationContext)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        val snap = AppRepository.get(applicationContext).state.value
        val shouldMonitor = DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)
        if (shouldMonitor) {
            runCatching { MonitorController.get(applicationContext).flushPending() }
        }
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        scope.cancel()
        if (shouldMonitor) {
            scheduleWatchdog(applicationContext, 60_000L)
        } else {
            cancelWatchdog(applicationContext)
        }
        super.onDestroy()
    }

    private fun startForegroundSafe(): Boolean {
        val notification = buildNotification()
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse {
            isRunning = false
            stopSelf()
            false
        }
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        }
    }

    private fun startLoops() {
        val controller = MonitorController.get(applicationContext)
        val repo = AppRepository.get(applicationContext)

        monitorJob?.cancel()
        monitorJob = scope.launch {
            var lastWatchdogRefresh = SystemClock.elapsedRealtime()
            while (isActive) {
                runCatching { controller.onTick() }
                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastWatchdogRefresh >= WATCHDOG_REFRESH_MS) {
                    lastWatchdogRefresh = nowElapsed
                    scheduleWatchdog(applicationContext, WATCHDOG_INTERVAL_MS)
                }
                delay(TICK_INTERVAL_MS)
            }
        }

        syncJob?.cancel()
        syncJob = scope.launch(Dispatchers.IO) {
            delay(3_000L)
            while (isActive) {
                if (repo.state.value.isPaired) {
                    runCatching {
                        controller.flushPending()
                        repo.syncNowBlocking()
                        controller.evaluateCurrentForeground()
                    }
                }
                val waitMs = if (controller.isCategorizedForeground) {
                    SYNC_FAST_MS
                } else {
                    SYNC_IDLE_MS
                }
                delay(waitMs)
            }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_monitor),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_monitor_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.notif_monitor_title))
            .setContentText(getString(R.string.notif_monitor_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "tempo_famiglia_monitor"
        private const val NOTIFICATION_ID = 1001
        private const val TICK_INTERVAL_MS = 2_000L
        private const val SYNC_FAST_MS = 15_000L
        private const val SYNC_IDLE_MS = 60_000L
        const val WATCHDOG_INTERVAL_MS = 15 * 60 * 1000L
        private const val WATCHDOG_REFRESH_MS = 5 * 60 * 1000L
        private const val START_COOLDOWN_MS = 5_000L

        const val ACTION_WATCHDOG = "it.mereu.tempofamiglia.ACTION_WATCHDOG"

        @Volatile
        private var isRunning: Boolean = false

        @Volatile
        private var lastStartAttemptElapsedMs: Long = 0L

        fun startSafely(context: Context): Boolean {
            val snap = AppRepository.get(context.applicationContext).state.value
            if (!DeviceRolePolicy.shouldRunMonitoringService(snap.deviceRole, snap.isFirstRunCompleted)) {
                cancelWatchdog(context)
                return false
            }
            if (isRunning) return true
            val nowElapsed = SystemClock.elapsedRealtime()
            if (lastStartAttemptElapsedMs > 0L && nowElapsed - lastStartAttemptElapsedMs < START_COOLDOWN_MS) {
                return false
            }
            lastStartAttemptElapsedMs = nowElapsed
            val intent = Intent(context, MonitorForegroundService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun stopSafely(context: Context) {
            cancelWatchdog(context)
            isRunning = false
            runCatching {
                context.stopService(Intent(context, MonitorForegroundService::class.java))
            }
        }

        fun cancelWatchdog(context: Context) {
            runCatching {
                val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, BootAndWatchdogReceiver::class.java).apply {
                    action = ACTION_WATCHDOG
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    42,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarm.cancel(pi)
            }
        }

        fun scheduleWatchdog(context: Context, delayMs: Long = WATCHDOG_INTERVAL_MS) {
            runCatching {
                val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, BootAndWatchdogReceiver::class.java).apply {
                    action = ACTION_WATCHDOG
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    42,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarm.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + delayMs,
                    pi
                )
            }
        }
    }
}

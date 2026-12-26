package it.mereu.tempofamiglia.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.domain.BlockDecision
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.ForegroundEventResolver
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.OverlayAction
import it.mereu.tempofamiglia.domain.OverlayStateMachine
import it.mereu.tempofamiglia.domain.SimpleUsageEvent
import it.mereu.tempofamiglia.domain.UsageAccumulator
import it.mereu.tempofamiglia.domain.UsageDelta
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.domain.UsageStatSnapshot
import it.mereu.tempofamiglia.widget.TempoWidgetProvider

/**
 * Motore di conteggio monotono e applicazione dei limiti basato solo su UsageStatsManager (~2s)
 * per piena compatibilità con Google Play Protect (niente AccessibilityService né Device Admin).
 * - Usa UsageAccumulator (elapsedRealtime) con attribuzione esatta a (packageName, dayKey).
 * - Usa OverlayStateMachine: quando un'app è bloccata l'overlay resta visibile finché
 *   l'utente tocca "Torna alla Home", un genitore sblocca col PIN/tempo extra, o l'app torna consentita.
 */
class MonitorController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val repo = AppRepository.get(appContext)
    private val store = repo.store
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val usageStatsManager = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    private val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val overlayStateMachine = OverlayStateMachine()
    private val accumulator = UsageAccumulator(SystemClock.elapsedRealtime())

    private val overlayManager = BlockOverlayManager(
        context = appContext,
        verifyPin = { pin -> store.verifyPin(pin) },
        getLockoutRemainingSeconds = { store.getPinLockoutRemainingSeconds() },
        hasPin = { store.hasPin() },
        isSelfMode = { store.state.value.usageMode == UsageMode.SELF },
        currentDeviceId = { store.state.value.deviceId },
        onGrantExtra = { target, mins ->
            repo.grantExtraTime(target, mins)
            evaluateCurrentForeground(forceAllowRefresh = true)
        },
        onGoHome = {
            synchronized(lock) {
                overlayStateMachine.onUserDismissToHome()
            }
            overlayManagerDismissAndGoHome()
        }
    )

    private val lock = Any()
    private var currentPackage: String? = null
    private var lastFlushElapsedMs: Long = SystemClock.elapsedRealtime()
    private var screenInteractive: Boolean = true
    private var lastObservedDayKey: String = LocalStore.currentRomeDayKey()
    private var cachedLauncherPackages: Set<String> = emptySet()
    private var lastLauncherQueryElapsedMs: Long = 0L
    private var lastWidgetRefreshElapsedMs: Long = 0L

    @Volatile
    var isCategorizedForeground: Boolean = false
        private set

    init {
        ensureWarningChannel()
        screenInteractive = runCatching { powerManager.isInteractive }.getOrDefault(true)
    }

    private fun currentLauncherPackages(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Set<String> {
        if (lastLauncherQueryElapsedMs == 0L || nowElapsedMs - lastLauncherQueryElapsedMs >= LAUNCHER_CACHE_TTL_MS) {
            cachedLauncherPackages = store.queryLauncherPackageNames()
            lastLauncherQueryElapsedMs = nowElapsedMs
        }
        return cachedLauncherPackages
    }

    private fun overlayManagerDismissAndGoHome() {
        overlayManager.dismiss()
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(home)
        }
    }

    private fun isTrackedPackage(
        packageName: String?,
        launchers: Set<String> = currentLauncherPackages()
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        return LimitEngine.isUsageTrackedPackage(packageName, appContext.packageName, launchers)
    }

    fun onScreenStateChanged(interactive: Boolean) {
        if (!DeviceRolePolicy.shouldRecordUsage(store.state.value.deviceRole)) return
        val action: OverlayAction
        synchronized(lock) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val today = LocalStore.currentRomeDayKey(nowWall)
            val launchers = currentLauncherPackages(nowElapsed)
            if (!interactive) {
                val flushed = accumulator.switchContext(
                    nowElapsedMs = nowElapsed,
                    nextPackage = null,
                    nextDayKey = today,
                    prevManaged = screenInteractive && isTrackedPackage(accumulator.accPackage ?: currentPackage, launchers),
                    nowWallMs = nowWall,
                    nextCategoryId = null
                )
                if (flushed != null) {
                    store.appendDelta(flushed, nextPendingDelta = null)
                    lastWidgetRefreshElapsedMs = nowElapsed
                    TempoWidgetProvider.refreshAll(appContext)
                }
                accumulator.resetTracking(nowElapsed)
                store.setPendingDelta(null)
                currentPackage = null
                screenInteractive = false
                isCategorizedForeground = false
                action = overlayStateMachine.onScreenOff()
            } else {
                screenInteractive = true
                accumulator.resetTracking(nowElapsed)
                lastObservedDayKey = today
                store.refreshDayKey()
                action = OverlayAction.Keep
            }
        }
        applyOverlayAction(action)
    }

    fun onTick() {
        if (!DeviceRolePolicy.shouldRecordUsage(store.state.value.deviceRole)) return
        var decision: BlockDecision? = null
        var action: OverlayAction = OverlayAction.Keep
        synchronized(lock) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val launchers = currentLauncherPackages(nowElapsed)
            screenInteractive = runCatching { powerManager.isInteractive }.getOrDefault(screenInteractive)
            val today = LocalStore.currentRomeDayKey(nowWall)

            // Cambio giorno (mezzanotte Europe/Rome): accredita e flush sul VECCHIO dayKey prima di passare al nuovo
            if (today != lastObservedDayKey || (accumulator.accDayKey != null && accumulator.accDayKey != today)) {
                val flushed = accumulator.switchContext(
                    nowElapsedMs = nowElapsed,
                    nextPackage = currentPackage,
                    nextDayKey = today,
                    prevManaged = screenInteractive && isTrackedPackage(accumulator.accPackage ?: currentPackage, launchers),
                    nowWallMs = nowWall,
                    nextCategoryId = currentPackage?.let {
                        LimitEngine.findCategoryForPackage(store.state.value.config, it, appContext.packageName, launchers)?.id
                    }
                )
                if (flushed != null) {
                    store.appendDelta(flushed, nextPendingDelta = accumulator.pendingDeltaPreview(nowWall))
                    lastWidgetRefreshElapsedMs = nowElapsed
                    TempoWidgetProvider.refreshAll(appContext)
                }
                lastObservedDayKey = today
                lastFlushElapsedMs = nowElapsed
                store.refreshDayKey()
            }

            // Polling UsageStatsManager allineato al tick (~2s) con gestione ACTIVITY_RESUMED / PAUSED / STOPPED
            if (screenInteractive) {
                val resolved = pollForegroundFromUsageStats(nowWall)
                if (resolved != currentPackage) {
                    val flushed = accumulator.switchContext(
                        nowElapsedMs = nowElapsed,
                        nextPackage = resolved,
                        nextDayKey = today,
                        prevManaged = isTrackedPackage(accumulator.accPackage ?: currentPackage, launchers),
                        nowWallMs = nowWall,
                        nextCategoryId = resolved?.let {
                            LimitEngine.findCategoryForPackage(store.state.value.config, it, appContext.packageName, launchers)?.id
                        }
                    )
                    if (flushed != null) {
                        store.appendDelta(flushed, nextPendingDelta = accumulator.pendingDeltaPreview(nowWall))
                        lastWidgetRefreshElapsedMs = nowElapsed
                        TempoWidgetProvider.refreshAll(appContext)
                    }
                    currentPackage = resolved
                    lastFlushElapsedMs = nowElapsed
                }
            }

            if (screenInteractive) {
                val activeCatId = currentPackage?.let {
                    LimitEngine.findCategoryForPackage(store.state.value.config, it, appContext.packageName, launchers)?.id
                }
                accumulator.account(
                    nowElapsed,
                    currentPackage,
                    today,
                    isTrackedPackage(currentPackage, launchers),
                    activeCatId
                )
            }
            if (nowElapsed - lastFlushElapsedMs >= FLUSH_INTERVAL_MS) {
                val flushed = accumulator.flushIfReady(minWholeSeconds = 5, nowWallMs = nowWall, force = false)
                if (flushed != null) {
                    store.appendDelta(flushed, nextPendingDelta = accumulator.pendingDeltaPreview(nowWall))
                    lastWidgetRefreshElapsedMs = nowElapsed
                    TempoWidgetProvider.refreshAll(appContext)
                    lastFlushElapsedMs = nowElapsed
                }
            }

            val livePreview = if (screenInteractive) accumulator.pendingDeltaPreview(nowWall) else null
            store.setPendingDelta(livePreview)
            if (livePreview != null && nowElapsed - lastWidgetRefreshElapsedMs >= WIDGET_LIVE_REFRESH_MS) {
                lastWidgetRefreshElapsedMs = nowElapsed
                TempoWidgetProvider.refreshAll(appContext)
            }

            if (screenInteractive) {
                val overlayVisible = overlayManager.isShowing
                val pkg = currentPackage
                if (!pkg.isNullOrBlank()) {
                    val eval = evaluateLocked(pkg, today, nowWall)
                    decision = eval
                    action = overlayStateMachine.onForegroundEvaluation(pkg, eval, isOverlayVisible = overlayVisible)
                } else {
                    isCategorizedForeground = false
                    store.setActiveForeground(null, null)
                    if (!overlayVisible) {
                        overlayStateMachine.onOverlayNotVisible()
                    }
                }

                // Se l'overlay è visibile per un altro package ancora bloccato, ricontrolla anche quello
                // (es. se nel frattempo sono stati concessi minuti extra o fatto un reset dal tablet)
                val activeBlocked = overlayStateMachine.activeBlockedPackage
                if (activeBlocked != null && activeBlocked != pkg) {
                    if (overlayVisible) {
                        val activeEval = evaluateLocked(activeBlocked, today, nowWall)
                        action = overlayStateMachine.onReevaluateActive(activeEval, isOverlayVisible = true)
                    } else {
                        overlayStateMachine.onOverlayNotVisible()
                    }
                }
            }
        }
        if (decision != null) {
            applyDecision(decision!!, action)
        } else {
            applyOverlayAction(action)
        }
    }

    fun evaluateCurrentForeground(forceAllowRefresh: Boolean = false) {
        var decision: BlockDecision? = null
        var action: OverlayAction = OverlayAction.Keep
        synchronized(lock) {
            val nowWall = System.currentTimeMillis()
            val today = LocalStore.currentRomeDayKey(nowWall)
            val overlayVisible = overlayManager.isShowing
            val activeBlocked = overlayStateMachine.activeBlockedPackage
            if (activeBlocked != null && overlayVisible) {
                val activeEval = evaluateLocked(activeBlocked, today, nowWall)
                action = overlayStateMachine.onReevaluateActive(activeEval, isOverlayVisible = true)
                decision = activeEval
            } else {
                if (activeBlocked != null && !overlayVisible) {
                    overlayStateMachine.onOverlayNotVisible()
                }
                val pkg = currentPackage ?: return@synchronized
                val eval = evaluateLocked(pkg, today, nowWall)
                decision = eval
                action = overlayStateMachine.onForegroundEvaluation(pkg, eval, isOverlayVisible = overlayVisible)
            }
        }
        if (decision != null) {
            applyDecision(decision!!, action)
        } else if (forceAllowRefresh) {
            applyOverlayAction(action)
        }
    }

    fun flushPending() {
        synchronized(lock) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val today = LocalStore.currentRomeDayKey(nowWall)
            val launchers = currentLauncherPackages(nowElapsed)
            if (today != lastObservedDayKey || (accumulator.accDayKey != null && accumulator.accDayKey != today)) {
                val flushedRollover = accumulator.switchContext(
                    nowElapsedMs = nowElapsed,
                    nextPackage = currentPackage,
                    nextDayKey = today,
                    prevManaged = screenInteractive && isTrackedPackage(accumulator.accPackage ?: currentPackage, launchers),
                    nowWallMs = nowWall,
                    nextCategoryId = currentPackage?.let {
                        LimitEngine.findCategoryForPackage(store.state.value.config, it, appContext.packageName, launchers)?.id
                    }
                )
                if (flushedRollover != null) {
                    store.appendDelta(flushedRollover, nextPendingDelta = accumulator.pendingDeltaPreview(nowWall))
                    lastWidgetRefreshElapsedMs = nowElapsed
                    TempoWidgetProvider.refreshAll(appContext)
                }
                lastObservedDayKey = today
                lastFlushElapsedMs = nowElapsed
                store.refreshDayKey()
            }
            if (screenInteractive) {
                val activeCatId = currentPackage?.let {
                    LimitEngine.findCategoryForPackage(store.state.value.config, it, appContext.packageName, launchers)?.id
                }
                accumulator.account(
                    nowElapsed,
                    currentPackage,
                    today,
                    isTrackedPackage(currentPackage, launchers),
                    activeCatId
                )
            }
            val flushed = accumulator.flushIfReady(minWholeSeconds = 1, nowWallMs = nowWall, force = true)
            val nextPreview = accumulator.pendingDeltaPreview(nowWall)
            if (flushed != null) {
                store.appendDelta(flushed, nextPendingDelta = nextPreview)
                lastFlushElapsedMs = nowElapsed
                lastWidgetRefreshElapsedMs = nowElapsed
                TempoWidgetProvider.refreshAll(appContext)
            } else {
                store.setPendingDelta(nextPreview)
            }
        }
    }

    private fun evaluateLocked(packageName: String, dayKey: String, nowWallMs: Long): BlockDecision {
        val snap = store.state.value
        val config = snap.config
        val launchers = currentLauncherPackages()
        val category = LimitEngine.findCategoryForPackage(config, packageName, appContext.packageName, launchers)
        val tracked = isTrackedPackage(packageName, launchers)
        if (packageName == currentPackage) {
            isCategorizedForeground = tracked
            store.setActiveForeground(
                packageName = if (tracked) packageName else null,
                categoryName = if (tracked) category?.name else null
            )
        }

        val dayOfWeek = LocalStore.currentRomeDayOfWeek(nowWallMs)
        val minuteOfDay = LocalStore.currentRomeMinuteOfDay(nowWallMs)

        val preview = accumulator.pendingDeltaPreview(nowWallMs)
        val unsynced: List<UsageDelta> = snap.deltas.filter { !it.synced }.let { list ->
            if (preview != null) list + preview else list
        }

        val summary = LimitEngine.computeEffectiveTotals(
            config = config,
            dayKey = dayKey,
            dayOfWeek = dayOfWeek,
            remoteTotals = snap.remoteTotals,
            unsyncedLocalDeltas = unsynced,
            localDeviceId = snap.deviceId,
            selfPackageName = appContext.packageName,
            launcherPackages = launchers
        )

        val decision = LimitEngine.evaluatePackage(
            packageName = packageName,
            config = config,
            summary = summary,
            dayOfWeek = dayOfWeek,
            minuteOfDay = minuteOfDay,
            selfPackageName = appContext.packageName,
            launcherPackages = launchers
        )
        if (decision.blocked && preview != null) {
            val flushed = accumulator.flushIfReady(minWholeSeconds = 1, nowWallMs = nowWallMs, force = true)
            if (flushed != null) {
                store.appendDelta(flushed, nextPendingDelta = accumulator.pendingDeltaPreview(nowWallMs))
            }
        }
        return decision
    }

    private fun applyDecision(decision: BlockDecision, action: OverlayAction) {
        applyOverlayAction(action)
        if (!decision.blocked && decision.warning && decision.remainingSeconds != null) {
            val dayKey = LocalStore.currentRomeDayKey()
            val warnKey = decision.categoryId ?: "__total__"
            if (store.shouldSendWarning(dayKey, warnKey)) {
                store.markWarningSent(dayKey, warnKey)
                sendWarningNotification(
                    decision.categoryName ?: appContext.getString(R.string.widget_section_total),
                    decision.remainingSeconds
                )
            }
        }
    }

    private fun applyOverlayAction(action: OverlayAction) {
        when (action) {
            is OverlayAction.Show -> {
                overlayManager.show(action.decision)
                TempoWidgetProvider.refreshAll(appContext)
            }
            is OverlayAction.Dismiss -> {
                overlayManager.dismiss()
                TempoWidgetProvider.refreshAll(appContext)
            }
            is OverlayAction.Keep -> { /* nessuna azione */ }
        }
    }

    private fun pollForegroundFromUsageStats(nowWallMs: Long): String? {
        if (!PermissionHelper.hasUsageStats(appContext)) return currentPackage
        return runCatching {
            val startMs = nowWallMs - WINDOW_LOOKBACK_MS
            val usageEvents = usageStatsManager.queryEvents(startMs, nowWallMs)
            val rawEvent = UsageEvents.Event()
            val collected = mutableListOf<SimpleUsageEvent>()

            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(rawEvent)
                val ts = rawEvent.timeStamp
                val eventType = rawEvent.eventType
                if (eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE) {
                    collected.add(
                        SimpleUsageEvent(
                            packageName = "",
                            timestampMs = ts,
                            isResumed = false,
                            isPausedOrStopped = false,
                            isScreenOff = true
                        )
                    )
                    continue
                }
                val pkg = rawEvent.packageName ?: continue
                if (pkg.isBlank()) continue

                val isResumed = eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    @Suppress("DEPRECATION") (eventType == UsageEvents.Event.MOVE_TO_FOREGROUND)
                val isStopped = eventType == UsageEvents.Event.ACTIVITY_STOPPED
                val isPaused = eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                    @Suppress("DEPRECATION") (eventType == UsageEvents.Event.MOVE_TO_BACKGROUND)

                if (isResumed || isPaused || isStopped) {
                    collected.add(
                        SimpleUsageEvent(
                            packageName = pkg,
                            timestampMs = ts,
                            isResumed = isResumed,
                            isPausedOrStopped = isPaused || isStopped,
                            className = rawEvent.className,
                            isStopped = isStopped
                        )
                    )
                }
            }

            val statSnapshots = runCatching {
                val stats = usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_BEST,
                    startMs,
                    nowWallMs
                ).orEmpty()
                val byPkg = HashMap<String, Long>()
                for (stat in stats) {
                    val pkg = stat.packageName ?: continue
                    val usedMs = stat.lastTimeUsed
                    if (pkg.isBlank() || usedMs <= 0L) continue
                    val prev = byPkg[pkg]
                    if (prev == null || usedMs > prev) {
                        byPkg[pkg] = usedMs
                    }
                }
                byPkg.entries.map { (pkg, ts) -> UsageStatSnapshot(pkg, ts) }
            }.getOrDefault(emptyList())

            ForegroundEventResolver.resolveForeground(
                previousPackage = currentPackage,
                events = collected,
                recentUsageStats = statSnapshots,
                nowWallMs = nowWallMs
            )
        }.getOrElse { currentPackage }
    }

    private fun ensureWarningChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                WARNING_CHANNEL_ID,
                appContext.getString(R.string.notif_channel_warnings),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = appContext.getString(R.string.notif_channel_warnings_desc)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun sendWarningNotification(categoryName: String, remainingSeconds: Int) {
        if (!PermissionHelper.hasNotifications(appContext)) return
        val formatted = LimitEngine.formatDuration(remainingSeconds)
        val notification = NotificationCompat.Builder(appContext, WARNING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(appContext.getString(R.string.notif_warning_title, categoryName))
            .setContentText(appContext.getString(R.string.notif_warning_text, formatted))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        runCatching {
            notificationManager.notify(categoryName.hashCode() + 2000, notification)
        }
    }

    companion object {
        private const val WARNING_CHANNEL_ID = "tempo_famiglia_warnings"
        private const val FLUSH_INTERVAL_MS = 15_000L
        private const val WIDGET_LIVE_REFRESH_MS = 5_000L
        private const val WINDOW_LOOKBACK_MS = 5 * 60 * 1000L
        private const val LAUNCHER_CACHE_TTL_MS = 60_000L

        @Volatile
        private var instance: MonitorController? = null

        fun get(context: Context): MonitorController =
            instance ?: synchronized(this) {
                instance ?: MonitorController(context).also { instance = it }
            }

        fun flushPendingIfInitialized() {
            instance?.flushPending()
        }

        fun dismissOverlayIfInitialized() {
            instance?.overlayManager?.dismiss()
        }
    }
}

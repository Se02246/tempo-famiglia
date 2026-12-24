package it.mereu.tempofamiglia.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.ConfigMutations
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceLimitMode
import it.mereu.tempofamiglia.domain.DowntimeRule
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsReport
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.widget.TempoWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val installed: Boolean = true
)

class AppRepository private constructor(context: Context) {

    val appContext: Context = context.applicationContext
    val store: LocalStore = LocalStore(appContext)
    val syncClient: SyncClient = SyncClient()
    val state: StateFlow<StoreSnapshot> = store.state

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val iconCache = LruCache<String, Bitmap>(64)
    @Volatile
    private var lastStatsFetchMs: Long = 0L

    fun currentSummary(snapshot: StoreSnapshot = store.state.value): DailySummary {
        val dayKey = LocalStore.currentRomeDayKey()
        val dayOfWeek = LocalStore.currentRomeDayOfWeek()
        return LimitEngine.computeEffectiveTotals(
            config = snapshot.config,
            dayKey = dayKey,
            dayOfWeek = dayOfWeek,
            remoteTotals = snapshot.remoteTotals,
            unsyncedLocalDeltas = snapshot.deltas.filter { !it.synced },
            localDeviceId = snapshot.deviceId
        )
    }

    fun mutateConfig(transform: (FamilyConfig, Long, String) -> FamilyConfig) {
        val now = System.currentTimeMillis()
        val devId = store.state.value.deviceId
        val updated = transform(store.state.value.config, now, devId)
        store.saveConfig(updated)
        TempoWidgetProvider.refreshAll(appContext)
        if (store.state.value.isPaired) {
            ioScope.launch { syncNow() }
        }
    }

    fun upsertCategory(category: CategoryRule) = mutateConfig { cfg, now, dev ->
        ConfigMutations.upsertCategory(cfg, category, now, dev)
    }

    fun deleteCategory(categoryId: String) = mutateConfig { cfg, now, dev ->
        ConfigMutations.deleteCategory(cfg, categoryId, now, dev)
    }

    fun toggleCategory(categoryId: String, enabled: Boolean) = mutateConfig { cfg, now, dev ->
        ConfigMutations.toggleCategory(cfg, categoryId, enabled, now, dev)
    }

    fun assignAppToCategory(packageName: String, categoryId: String?) = mutateConfig { cfg, now, dev ->
        ConfigMutations.assignAppToCategory(cfg, packageName, categoryId, now, dev)
    }

    fun setDefaultCategory(categoryId: String?) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setDefaultCategory(cfg, categoryId, now, dev)
    }

    fun setAppAssignment(packageName: String, mode: AppAssignmentMode) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setAppAssignment(cfg, packageName, mode, now, dev)
    }

    fun setAppOverride(packageName: String, limitMinutes: Int?) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setAppOverride(cfg, packageName, limitMinutes, now, dev)
    }

    fun grantExtraTime(categoryId: String?, minutes: Int) = mutateConfig { cfg, now, dev ->
        ConfigMutations.grantExtraTime(cfg, LocalStore.currentRomeDayKey(), categoryId, minutes, now, dev)
    }

    fun grantExtraTime(target: ExtraTimeTarget, minutes: Int) = mutateConfig { cfg, now, dev ->
        val dayKey = LocalStore.currentRomeDayKey()
        when (target) {
            is ExtraTimeTarget.Global -> ConfigMutations.grantExtraTime(cfg, dayKey, null, minutes, now, dev)
            is ExtraTimeTarget.Category -> ConfigMutations.grantExtraTime(cfg, dayKey, target.categoryId, minutes, now, dev)
            is ExtraTimeTarget.Device -> ConfigMutations.grantDeviceExtraTime(cfg, dayKey, target.deviceId, minutes, now, dev)
        }
    }

    fun updateGlobalLimit(limitMinutes: Int?) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateGlobalLimit(cfg, limitMinutes, now, dev)
    }

    fun updateDeviceDefaultLimit(limitMinutes: Int?, perDayLimits: Map<Int, Int?>) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateDeviceDefaultLimit(cfg, limitMinutes, perDayLimits, now, dev)
    }

    fun setDeviceLimitOverride(targetDeviceId: String, mode: DeviceLimitMode) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setDeviceLimitOverride(cfg, targetDeviceId, mode, now, dev)
    }

    fun updateDowntime(downtime: DowntimeRule) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateDowntime(cfg, downtime, now, dev)
    }

    fun updateProfile(childName: String, avatarColorHex: String, warningThresholdMinutes: Int) =
        mutateConfig { cfg, now, dev ->
            ConfigMutations.updateProfile(cfg, childName, avatarColorHex, warningThresholdMinutes, now, dev)
        }

    suspend fun resetTodayUsage(): String? = withContext(Dispatchers.IO) {
        val today = LocalStore.currentRomeDayKey()
        store.resetTodayLocal(today)
        mutateConfig { cfg, now, dev ->
            ConfigMutations.clearTodayAdjustments(cfg, today, now, dev)
        }
        val snap = store.state.value
        val token = store.getDeviceToken()
        if (snap.isPaired && token.isNotBlank()) {
            when (val r = syncClient.resetToday(snap.serverUrl, token)) {
                is ApiResult.Ok -> {
                    store.saveRemoteTotals(r.data)
                    null
                }
                is ApiResult.Err -> "Azzerato localmente; server non raggiungibile (${r.message})"
            }
        } else {
            null
        }
    }

    fun effectiveServerUrl(): String =
        UrlPolicy.normalizeServerUrl(store.state.value.serverUrl)

    suspend fun checkServerHealth(rawServerUrl: String): ApiResult<ServerHealthInfo> =
        withContext(Dispatchers.IO) {
            val normalized = UrlPolicy.normalizeServerUrl(rawServerUrl)
            val err = UrlPolicy.validateServerUrl(normalized)
            if (err != null) {
                return@withContext ApiResult.Err(0, err)
            }
            syncClient.health(normalized)
        }

    fun getSavedFamilyCode(): String = store.getFamilyCode()

    suspend fun createFamily(serverUrl: String, deviceName: String): ApiResult<PairingResponse> = withContext(Dispatchers.IO) {
        val normalized = UrlPolicy.normalizeServerUrl(serverUrl)
        val validationError = UrlPolicy.validateServerUrl(normalized)
        if (validationError != null) {
            return@withContext ApiResult.Err(0, validationError)
        }
        val snap = store.state.value
        val cleanName = deviceName.trim().ifEmpty { snap.deviceName }
        store.setDeviceName(cleanName)
        val perms = PermissionHelper.snapshot(appContext)
        val res = syncClient.createFamily(
            baseUrl = normalized,
            deviceId = snap.deviceId,
            deviceName = cleanName,
            config = snap.config,
            permissions = perms,
            appVersion = APP_VERSION
        )
        if (res is ApiResult.Ok) {
            val formattedCode = AuthValidation.formatFamilyCode(res.data.familyCode) ?: res.data.familyCode
            store.savePairing(
                serverUrl = normalized,
                familyId = res.data.familyId,
                deviceId = res.data.deviceId,
                deviceToken = res.data.deviceToken,
                familyCode = formattedCode
            )
            store.saveConfig(res.data.config)
            store.setLastConfigPushedAtMs(res.data.config.updatedAtMs)
            res.data.totals?.let { store.saveRemoteTotals(it) }
            syncNow()
        }
        res
    }

    suspend fun joinFamily(serverUrl: String, rawFamilyCode: String, deviceName: String): ApiResult<PairingResponse> =
        withContext(Dispatchers.IO) {
            val normalized = UrlPolicy.normalizeServerUrl(serverUrl)
            val validationError = UrlPolicy.validateServerUrl(normalized)
            if (validationError != null) {
                return@withContext ApiResult.Err(0, validationError)
            }
            val formatted = AuthValidation.formatFamilyCode(rawFamilyCode)
                ?: return@withContext ApiResult.Err(400, "Formato codice famiglia non valido (es. TF-XXXX-XXXX-XXXX).")
            val snap = store.state.value
            val cleanName = deviceName.trim().ifEmpty { snap.deviceName }
            store.setDeviceName(cleanName)
            val perms = PermissionHelper.snapshot(appContext)
            val res = syncClient.joinFamily(
                baseUrl = normalized,
                familyCode = formatted,
                deviceId = snap.deviceId,
                deviceName = cleanName,
                permissions = perms,
                appVersion = APP_VERSION
            )
            if (res is ApiResult.Ok) {
                store.savePairing(
                    serverUrl = normalized,
                    familyId = res.data.familyId,
                    deviceId = res.data.deviceId,
                    deviceToken = res.data.deviceToken,
                    familyCode = formatted
                )
                store.saveConfig(res.data.config)
                store.setLastConfigPushedAtMs(res.data.config.updatedAtMs)
                res.data.totals?.let { store.saveRemoteTotals(it) }
                syncNow()
            }
            res
        }

    suspend fun regenerateFamilyCode(): ApiResult<String> = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        val url = effectiveServerUrl()
        if (!snap.isPaired || token.isBlank()) {
            return@withContext ApiResult.Err(0, "Collega prima questo dispositivo a una famiglia.")
        }
        if (url.isBlank()) {
            return@withContext ApiResult.Err(0, "Server non configurato.")
        }
        when (val r = syncClient.regenerateFamilyCode(url, token)) {
            is ApiResult.Ok -> {
                val formatted = AuthValidation.formatFamilyCode(r.data) ?: r.data
                store.saveFamilyCode(formatted)
                ApiResult.Ok(formatted)
            }
            is ApiResult.Err -> r
        }
    }

    suspend fun verifyFamilyCodeAndSetNewPin(rawFamilyCode: String, newPin: String): ApiResult<Unit> =
        withContext(Dispatchers.IO) {
            if (!PinCrypto.isValidPinFormat(newPin)) {
                return@withContext ApiResult.Err(400, "Il nuovo PIN deve avere tra 4 e 6 cifre.")
            }
            val formatted = AuthValidation.formatFamilyCode(rawFamilyCode)
                ?: return@withContext ApiResult.Err(400, "Formato codice famiglia non valido (es. TF-XXXX-XXXX-XXXX).")
            val snap = store.state.value
            val token = store.getDeviceToken()
            val url = effectiveServerUrl()
            if (!snap.isPaired || token.isBlank()) {
                return@withContext ApiResult.Err(0, "Recupero PIN disponibile solo con una famiglia collegata.")
            }
            if (url.isBlank()) {
                return@withContext ApiResult.Err(0, "Server non configurato.")
            }
            when (val r = syncClient.verifyFamilyCode(url, token, formatted)) {
                is ApiResult.Ok -> {
                    if (r.data) {
                        store.setPin(newPin)
                        ApiResult.Ok(Unit)
                    } else {
                        ApiResult.Err(401, "Codice famiglia non valido.")
                    }
                }
                is ApiResult.Err -> r
            }
        }

    fun currentStatsReport(days: Int = 30, snapshot: StoreSnapshot = store.state.value): StatsReport {
        val today = LocalStore.currentRomeDayKey()
        val cached = snapshot.cachedStatsReport
        if (snapshot.isPaired && cached != null && cached.daysList.isNotEmpty()) {
            return StatsEngine.sliceReport(cached, days)
        }
        return StatsEngine.buildLocalStatsReport(
            records = snapshot.localRecords,
            unsyncedDeltas = snapshot.deltas,
            config = snapshot.config,
            deviceId = snapshot.deviceId,
            deviceName = snapshot.deviceName,
            todayKey = today,
            days = days
        )
    }

    suspend fun refreshStats(days: Int = 30) = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        if (!snap.isPaired || token.isBlank()) return@withContext
        when (val r = syncClient.fetchStats(snap.serverUrl, token, days.coerceIn(7, 90))) {
            is ApiResult.Ok -> {
                lastStatsFetchMs = System.currentTimeMillis()
                store.saveCachedStats(r.data)
            }
            is ApiResult.Err -> { /* mantiene ultimi dati noti */ }
        }
    }

    suspend fun signOutCurrentDevice() = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        if (snap.isPaired && token.isNotBlank()) {
            // Revoca lato server se raggiungibile (best-effort)
            runCatching {
                syncClient.removeDevice(snap.serverUrl, token, snap.deviceId)
            }
        }
        store.clearPairing()
    }

    suspend fun renameRemoteDevice(deviceId: String, newName: String): ApiResult<Unit> =
        withContext(Dispatchers.IO) {
            val snap = store.state.value
            val cleaned = newName.trim()
            if (cleaned.isEmpty()) return@withContext ApiResult.Err(0, "Nome non valido.")
            if (deviceId == snap.deviceId) {
                store.setDeviceName(cleaned)
            }
            val token = store.getDeviceToken()
            if (!snap.isPaired || token.isBlank()) return@withContext ApiResult.Ok(Unit)
            when (val r = syncClient.renameDevice(snap.serverUrl, token, deviceId, cleaned)) {
                is ApiResult.Ok -> {
                    store.setDevices(r.data)
                    ApiResult.Ok(Unit)
                }
                is ApiResult.Err -> r
            }
        }

    suspend fun removeRemoteDevice(deviceId: String): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        if (!snap.isPaired || token.isBlank()) {
            return@withContext ApiResult.Err(0, "Non connesso al server.")
        }
        when (val r = syncClient.removeDevice(snap.serverUrl, token, deviceId)) {
            is ApiResult.Ok -> {
                if (deviceId == snap.deviceId) {
                    store.clearPairing()
                } else {
                    store.setDevices(r.data)
                }
                ApiResult.Ok(Unit)
            }
            is ApiResult.Err -> r
        }
    }

    @Synchronized
    fun syncNowBlocking(): Boolean {
        val snap = store.state.value
        val token = store.getDeviceToken()
        if (!snap.isPaired || token.isBlank() || snap.serverUrl.isBlank()) {
            store.setSyncStatus(syncing = false, error = null)
            return false
        }
        store.setSyncStatus(syncing = true, error = null)
        var lastError: String? = null

        // 1. Push unsynced deltas (idempotent by UUID)
        val unsynced = snap.deltas.filter { !it.synced }
        if (unsynced.isNotEmpty()) {
            val batch = unsynced.take(250)
            when (val r = syncClient.pushDeltas(snap.serverUrl, token, batch)) {
                is ApiResult.Ok -> {
                    store.markDeltasSynced(batch.map { it.eventId }.toSet())
                    store.saveRemoteTotals(r.data.totals)
                }
                is ApiResult.Err -> {
                    if (r.code == 401) {
                        store.setSyncStatus(syncing = false, error = "Dispositivo scollegato o token non valido.")
                        return false
                    }
                    lastError = r.message
                }
            }
        }

        // 2. Sync config (LWW)
        val currentCfg = store.state.value.config
        if (currentCfg.updatedAtMs > store.getLastConfigPushedAtMs()) {
            when (val r = syncClient.pushConfig(snap.serverUrl, token, currentCfg)) {
                is ApiResult.Ok -> {
                    store.saveConfig(r.data.config)
                    store.setLastConfigPushedAtMs(r.data.config.updatedAtMs)
                }
                is ApiResult.Err -> {
                    lastError = lastError ?: r.message
                }
            }
        } else {
            when (val r = syncClient.fetchConfig(snap.serverUrl, token)) {
                is ApiResult.Ok -> {
                    val winner = LimitEngine.resolveConfigConflict(currentCfg, r.data)
                    if (winner != currentCfg) {
                        store.saveConfig(winner)
                    }
                    store.setLastConfigPushedAtMs(winner.updatedAtMs)
                }
                is ApiResult.Err -> {
                    lastError = lastError ?: r.message
                }
            }
        }

        // 3. Fetch today's shared totals + 7-day history
        when (val r = syncClient.fetchToday(snap.serverUrl, token)) {
            is ApiResult.Ok -> {
                store.saveRemoteTotals(r.data.totals)
                if (r.data.history7Days.isNotEmpty()) {
                    store.saveHistory(r.data.history7Days)
                }
            }
            is ApiResult.Err -> {
                lastError = lastError ?: r.message
            }
        }

        // 4. Heartbeat with live permission status
        val perms = PermissionHelper.snapshot(appContext)
        when (val r = syncClient.sendHeartbeat(snap.serverUrl, token, store.state.value.deviceName, perms, APP_VERSION)) {
            is ApiResult.Ok -> {
                store.setDevices(r.data)
            }
            is ApiResult.Err -> {
                lastError = lastError ?: r.message
            }
        }

        return if (lastError == null) {
            // Aggiorna report statistiche esteso (30g) ogni ~2 min
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastStatsFetchMs >= 120_000L) {
                when (val sr = syncClient.fetchStats(snap.serverUrl, token, 30)) {
                    is ApiResult.Ok -> {
                        lastStatsFetchMs = nowMs
                        store.saveCachedStats(sr.data)
                    }
                    is ApiResult.Err -> { /* mantiene ultimi dati */ }
                }
            }
            store.setSyncStatus(syncing = false, lastSyncAtMs = nowMs, error = null)
            TempoWidgetProvider.refreshAll(appContext)
            true
        } else {
            store.setSyncStatus(syncing = false, error = lastError)
            TempoWidgetProvider.refreshAll(appContext)
            false
        }
    }

    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        syncNowBlocking()
    }

    suspend fun loadLaunchableApps(): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        runCatching {
            val pm = appContext.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            val seen = mutableSetOf<String>()
            val items = mutableListOf<InstalledAppItem>()
            for (ri in resolveInfos) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == appContext.packageName || !seen.add(pkg)) continue
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                items.add(InstalledAppItem(packageName = pkg, label = label, installed = true))
            }
            items.sortedBy { it.label.lowercase() }
        }.getOrElse { emptyList() }
    }

    fun getAppLabel(packageName: String): String = runCatching {
        val pm = appContext.packageManager
        val info = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(info).toString()
    }.getOrElse {
        KNOWN_APP_LABELS[packageName]
            ?: packageName.substringAfterLast('.').replaceFirstChar { c -> c.uppercaseChar() }
    }

    fun getAppIconBitmap(packageName: String, sizePx: Int = 96): Bitmap? {
        iconCache.get(packageName)?.let { return it }
        return runCatching {
            val drawable = appContext.packageManager.getApplicationIcon(packageName)
            val bitmap = drawableToBitmap(drawable, sizePx)
            iconCache.put(packageName, bitmap)
            bitmap
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        const val APP_VERSION = "1.13"

        private val KNOWN_APP_LABELS = mapOf(
            "com.epicgames.fortnite" to "Fortnite",
            "com.mojang.minecraftpe" to "Minecraft",
            "com.roblox.client" to "Roblox",
            "com.netflix.mediaclient" to "Netflix",
            "com.amazon.avod.thirdpartyclient" to "Prime Video"
        )

        @Volatile
        private var instance: AppRepository? = null

        fun get(context: Context): AppRepository =
            instance ?: synchronized(this) {
                instance ?: AppRepository(context).also { instance = it }
            }
    }
}

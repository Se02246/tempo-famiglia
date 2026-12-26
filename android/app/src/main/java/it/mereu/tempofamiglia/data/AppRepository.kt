package it.mereu.tempofamiglia.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.ConfigMutations
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceLimitMode
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.DowntimeRule
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.LimitExemptions
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsPeriod
import it.mereu.tempofamiglia.domain.StatsReport
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.engine.MonitorController
import it.mereu.tempofamiglia.engine.MonitorForegroundService
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.UiStrings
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
    @Volatile
    private var cachedLauncherPackages: Set<String> = emptySet()
    @Volatile
    private var lastLauncherQueryMs: Long = 0L

    private fun getLauncherPackages(): Set<String> {
        val now = System.currentTimeMillis()
        if (lastLauncherQueryMs == 0L || now - lastLauncherQueryMs >= 60_000L) {
            cachedLauncherPackages = store.queryLauncherPackageNames()
            lastLauncherQueryMs = now
        }
        return cachedLauncherPackages
    }

    private fun unsyncedDeltasWithPending(snapshot: StoreSnapshot): List<it.mereu.tempofamiglia.domain.UsageDelta> =
        buildList {
            snapshot.deltas.forEach { if (!it.synced) add(it) }
            val pending = snapshot.pendingDelta
            if (pending != null && !pending.synced && pending.seconds > 0) {
                add(pending)
            }
        }

    fun currentSummary(snapshot: StoreSnapshot = store.state.value): DailySummary {
        val dayKey = LocalStore.currentRomeDayKey()
        val dayOfWeek = LocalStore.currentRomeDayOfWeek()
        val unsynced = unsyncedDeltasWithPending(snapshot)
        return LimitEngine.computeEffectiveTotals(
            config = snapshot.config,
            dayKey = dayKey,
            dayOfWeek = dayOfWeek,
            remoteTotals = snapshot.remoteTotals,
            unsyncedLocalDeltas = unsynced,
            localDeviceId = snapshot.deviceId,
            selfPackageName = appContext.packageName,
            launcherPackages = getLauncherPackages()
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

    fun upsertCategory(
        category: CategoryRule,
        exemptFromGlobal: Boolean? = null,
        exemptFromDevice: Boolean? = null
    ) = mutateConfig { cfg, now, dev ->
        ConfigMutations.upsertCategory(
            config = cfg,
            category = category,
            nowMs = now,
            deviceId = dev,
            exemptFromGlobal = exemptFromGlobal,
            exemptFromDevice = exemptFromDevice
        )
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

    fun setAppAssignment(packageName: String, mode: AppAssignmentMode) {
        if (mode is AppAssignmentMode.Default || mode is AppAssignmentMode.Exempt) {
            store.dismissSeedSuggestion(packageName)
        }
        mutateConfig { cfg, now, dev ->
            ConfigMutations.setAppAssignment(cfg, packageName, mode, now, dev)
        }
    }

    fun removeAppAssignment(packageName: String, clearOverride: Boolean = true) {
        store.dismissSeedSuggestion(packageName)
        mutateConfig { cfg, now, dev ->
            ConfigMutations.removeAppAssignment(cfg, packageName, clearOverride, now, dev)
        }
    }

    fun dismissSeedSuggestion(packageName: String) {
        store.dismissSeedSuggestion(packageName)
    }

    fun setAppOverride(packageName: String, limitMinutes: Int?) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setAppOverride(cfg, packageName, limitMinutes, now, dev)
    }

    fun setAppDowntimeExempt(packageName: String, exempt: Boolean) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setAppDowntimeExempt(cfg, packageName, exempt, now, dev)
    }

    fun updateAppSettings(
        packageName: String,
        mode: AppAssignmentMode,
        overrideMinutes: Int?,
        exemptFromDowntime: Boolean,
        exemptFromGlobal: Boolean? = null,
        exemptFromDevice: Boolean? = null,
        exemptFromCategory: Boolean? = null
    ) {
        if (mode is AppAssignmentMode.Default || mode is AppAssignmentMode.Exempt) {
            store.dismissSeedSuggestion(packageName)
        }
        mutateConfig { cfg, now, dev ->
            val withAssign = ConfigMutations.setAppAssignment(cfg, packageName, mode, now, dev)
            val withOverride = ConfigMutations.setAppOverride(withAssign, packageName, overrideMinutes, now, dev)
            val withDowntime = ConfigMutations.setAppDowntimeExempt(withOverride, packageName, exemptFromDowntime, now, dev)
            ConfigMutations.setAppExemptions(
                config = withDowntime,
                packageName = packageName,
                exemptFromGlobal = exemptFromGlobal,
                exemptFromDevice = exemptFromDevice,
                exemptFromCategory = exemptFromCategory,
                nowMs = now,
                deviceId = dev
            )
        }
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

    fun updateGlobalExemptions(categoryIds: Set<String>, packages: Set<String>) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateGlobalExemptions(cfg, categoryIds, packages, now, dev)
    }

    fun updateDeviceDefaultLimit(limitMinutes: Int?, perDayLimits: Map<Int, Int?>) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateDeviceDefaultLimit(cfg, limitMinutes, perDayLimits, now, dev)
    }

    fun updateDeviceDefaultExemptions(categoryIds: Set<String>, packages: Set<String>) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateDeviceDefaultExemptions(cfg, categoryIds, packages, now, dev)
    }

    fun setDeviceLimitOverride(targetDeviceId: String, mode: DeviceLimitMode) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setDeviceLimitOverride(cfg, targetDeviceId, mode, now, dev)
    }

    fun setDeviceExemptionsOverride(targetDeviceId: String, exemptions: LimitExemptions?) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setDeviceExemptionsOverride(cfg, targetDeviceId, exemptions, now, dev)
    }

    fun setDeviceOverride(
        targetDeviceId: String,
        mode: DeviceLimitMode,
        exemptions: LimitExemptions?,
        exemptFromGlobal: Boolean? = null
    ) = mutateConfig { cfg, now, dev ->
        ConfigMutations.setDeviceOverride(cfg, targetDeviceId, mode, exemptions, now, dev, exemptFromGlobal = exemptFromGlobal)
    }

    fun updateDowntime(downtime: DowntimeRule) = mutateConfig { cfg, now, dev ->
        ConfigMutations.updateDowntime(cfg, downtime, now, dev)
    }

    fun updateProfile(childName: String, avatarColorHex: String, warningThresholdMinutes: Int) =
        mutateConfig { cfg, now, dev ->
            val fallback = if (store.state.value.usageMode == UsageMode.SELF) {
                appContext.getString(R.string.common_profile_default_self)
            } else {
                appContext.getString(R.string.common_profile_default_minor)
            }
            ConfigMutations.updateProfile(cfg, childName, avatarColorHex, warningThresholdMinutes, now, dev, fallback)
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
                is ApiResult.Err -> appContext.getString(R.string.repo_err_reset_offline, r.message)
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
            val err = UiStrings.urlValidationError(appContext, normalized)
            if (err != null) {
                return@withContext ApiResult.Err(0, err)
            }
            syncClient.health(normalized)
        }

    fun setDeviceRole(role: DeviceRole, applyServiceState: Boolean = true) {
        store.setDeviceRole(role)
        if (applyServiceState) {
            if (DeviceRolePolicy.shouldRunMonitoringService(role, store.state.value.isFirstRunCompleted)) {
                MonitorForegroundService.startSafely(appContext)
            } else {
                MonitorForegroundService.stopSafely(appContext)
                MonitorController.dismissOverlayIfInitialized()
            }
        }
        TempoWidgetProvider.refreshAll(appContext)
        if (store.state.value.isPaired) {
            ioScope.launch { syncNow() }
        }
    }

    fun setUsageModeAndRole(mode: UsageMode, role: DeviceRole, applyServiceState: Boolean = true) {
        store.setUsageMode(mode)
        setDeviceRole(role, applyServiceState = applyServiceState)
    }

    fun getSavedFamilyCode(): String = store.getFamilyCode()

    suspend fun createFamily(
        serverUrl: String,
        deviceName: String,
        groupLabel: String = "",
        useFreshConfig: Boolean = false
    ): ApiResult<PairingResponse> = withContext(Dispatchers.IO) {
        val normalized = UrlPolicy.normalizeServerUrl(serverUrl)
        val validationError = UiStrings.urlValidationError(appContext, normalized)
        if (validationError != null) {
            return@withContext ApiResult.Err(0, validationError)
        }
        val snap = store.state.value
        val cleanName = deviceName.trim().ifEmpty { snap.deviceName }
        store.setDeviceName(cleanName)
        val perms = if (DeviceRolePolicy.showsPermissionsUi(snap.deviceRole)) {
            PermissionHelper.snapshot(appContext)
        } else {
            PermissionSnapshot()
        }
        val installedForSeed = if (snap.deviceRole == DeviceRole.PARENT) emptySet() else store.queryLaunchablePackageNames()
        val initialConfig = when {
            useFreshConfig -> SeedDefaults.defaultConfig(
                nowMs = System.currentTimeMillis(),
                deviceId = snap.deviceId,
                useEnglishNames = UiStrings.isEnglish(appContext),
                installedPackages = installedForSeed
            ).let { cfg ->
                if (groupLabel.isNotBlank()) cfg.copy(childName = groupLabel.trim().take(48)) else cfg
            }
            snap.deviceRole == DeviceRole.PARENT && !snap.isFirstRunCompleted -> SeedDefaults.defaultConfig(
                nowMs = System.currentTimeMillis(),
                deviceId = snap.deviceId,
                useEnglishNames = UiStrings.isEnglish(appContext),
                installedPackages = emptySet()
            ).copy(
                childName = snap.config.childName,
                avatarColorHex = snap.config.avatarColorHex,
                warningThresholdMinutes = snap.config.warningThresholdMinutes
            )
            else -> snap.config
        }
        val res = syncClient.createFamily(
            baseUrl = normalized,
            deviceId = snap.deviceId,
            deviceName = cleanName,
            config = initialConfig,
            permissions = perms,
            appVersion = APP_VERSION,
            role = snap.deviceRole
        )
        if (res is ApiResult.Ok) {
            val formattedCode = AuthValidation.formatFamilyCode(res.data.familyCode) ?: res.data.familyCode
            store.savePairing(
                serverUrl = normalized,
                familyId = res.data.familyId,
                deviceId = res.data.deviceId,
                deviceToken = res.data.deviceToken,
                familyCode = formattedCode,
                groupLabel = groupLabel.ifBlank { res.data.config.childName },
                addAsNewGroup = useFreshConfig
            )
            store.saveConfig(res.data.config)
            store.setLastConfigPushedAtMs(res.data.config.updatedAtMs)
            res.data.totals?.let { store.saveRemoteTotals(it) }
            syncNow()
        }
        res
    }

    suspend fun joinFamily(
        serverUrl: String,
        rawFamilyCode: String,
        deviceName: String,
        groupLabel: String = "",
        addAsNewGroup: Boolean = false
    ): ApiResult<PairingResponse> =
        withContext(Dispatchers.IO) {
            val normalized = UrlPolicy.normalizeServerUrl(serverUrl)
            val validationError = UiStrings.urlValidationError(appContext, normalized)
            if (validationError != null) {
                return@withContext ApiResult.Err(0, validationError)
            }
            val formatted = AuthValidation.formatFamilyCode(rawFamilyCode)
                ?: return@withContext ApiResult.Err(400, appContext.getString(R.string.repo_err_invalid_group_code))
            val snap = store.state.value
            val cleanName = deviceName.trim().ifEmpty { snap.deviceName }
            store.setDeviceName(cleanName)
            val perms = if (DeviceRolePolicy.showsPermissionsUi(snap.deviceRole)) {
                PermissionHelper.snapshot(appContext)
            } else {
                PermissionSnapshot()
            }
            val res = syncClient.joinFamily(
                baseUrl = normalized,
                familyCode = formatted,
                deviceId = snap.deviceId,
                deviceName = cleanName,
                permissions = perms,
                appVersion = APP_VERSION,
                role = snap.deviceRole
            )
            if (res is ApiResult.Ok) {
                store.savePairing(
                    serverUrl = normalized,
                    familyId = res.data.familyId,
                    deviceId = res.data.deviceId,
                    deviceToken = res.data.deviceToken,
                    familyCode = formatted,
                    groupLabel = groupLabel.ifBlank { res.data.config.childName },
                    addAsNewGroup = addAsNewGroup
                )
                store.saveConfig(res.data.config)
                store.setLastConfigPushedAtMs(res.data.config.updatedAtMs)
                res.data.totals?.let { store.saveRemoteTotals(it) }
                syncNow()
            }
            res
        }

    suspend fun switchGroup(groupId: String): Boolean {
        val ok = store.switchActiveGroup(groupId)
        if (ok) {
            TempoWidgetProvider.refreshAll(appContext)
            if (store.state.value.isPaired) {
                ioScope.launch { syncNow() }
            }
        }
        return ok
    }

    fun renameGroup(groupId: String, newLabel: String) {
        store.renameManagedGroup(groupId, newLabel)
    }

    suspend fun removeGroup(groupId: String) = withContext(Dispatchers.IO) {
        val group = store.getManagedGroup(groupId)
        val token = store.getGroupToken(groupId)
        if (group != null && token.isNotBlank() && group.serverUrl.isNotBlank()) {
            runCatching {
                syncClient.removeDevice(group.serverUrl, token, group.deviceId)
            }
        }
        store.removeManagedGroup(groupId)
        TempoWidgetProvider.refreshAll(appContext)
    }

    suspend fun regenerateFamilyCode(): ApiResult<String> = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        val url = effectiveServerUrl()
        if (!snap.isPaired || token.isBlank()) {
            return@withContext ApiResult.Err(0, appContext.getString(R.string.repo_err_pair_first))
        }
        if (url.isBlank()) {
            return@withContext ApiResult.Err(0, appContext.getString(R.string.repo_err_server_not_configured))
        }
        when (val r = syncClient.regenerateFamilyCode(url, token)) {
            is ApiResult.Ok -> {
                val formatted = AuthValidation.formatFamilyCode(r.data) ?: r.data
                store.saveFamilyCode(formatted)
                ApiResult.Ok(formatted)
            }
            is ApiResult.Err -> if (r.code == -2) ApiResult.Err(-2, appContext.getString(R.string.repo_err_missing_code)) else r
        }
    }

    suspend fun verifyFamilyCodeAndSetNewPin(rawFamilyCode: String, newPin: String): ApiResult<Unit> =
        withContext(Dispatchers.IO) {
            if (!PinCrypto.isValidPinFormat(newPin)) {
                return@withContext ApiResult.Err(400, appContext.getString(R.string.repo_err_pin_format))
            }
            val formatted = AuthValidation.formatFamilyCode(rawFamilyCode)
                ?: return@withContext ApiResult.Err(400, appContext.getString(R.string.repo_err_invalid_group_code))
            val snap = store.state.value
            val token = store.getDeviceToken()
            val url = effectiveServerUrl()
            if (!snap.isPaired || token.isBlank()) {
                return@withContext ApiResult.Err(0, appContext.getString(R.string.repo_err_pin_recovery_requires_group))
            }
            if (url.isBlank()) {
                return@withContext ApiResult.Err(0, appContext.getString(R.string.repo_err_server_not_configured))
            }
            when (val r = syncClient.verifyFamilyCode(url, token, formatted)) {
                is ApiResult.Ok -> {
                    if (r.data) {
                        store.setPin(newPin)
                        ApiResult.Ok(Unit)
                    } else {
                        ApiResult.Err(401, appContext.getString(R.string.auth_err_401))
                    }
                }
                is ApiResult.Err -> r
            }
        }

    private fun localRecordsWithPending(snapshot: StoreSnapshot, today: String): List<it.mereu.tempofamiglia.domain.DailyUsageRecord> {
        val pd = snapshot.pendingDelta ?: return snapshot.localRecords
        val resolvedCat = pd.categoryId ?: LimitEngine.findCategoryForPackage(snapshot.config, pd.packageName)?.id
        return StatsEngine.foldDeltaIntoRecords(snapshot.localRecords, pd, snapshot.deviceId, resolvedCat, today)
    }

    private fun mergedCachedStats(
        cached: StatsReport,
        snapshot: StoreSnapshot,
        today: String
    ): StatsReport = StatsEngine.mergeCachedReportWithLiveUsage(
        cached = cached,
        todayKey = today,
        unsyncedLocalDeltas = unsyncedDeltasWithPending(snapshot),
        config = snapshot.config,
        localDeviceId = snapshot.deviceId,
        localDeviceName = snapshot.deviceName,
        remoteTotals = snapshot.remoteTotals,
        deviceNames = snapshot.devices.associate { it.deviceId to it.deviceName },
        uncategorizedLabel = appContext.getString(R.string.stats_uncategorized)
    )

    fun currentStatsReport(days: Int = 30, snapshot: StoreSnapshot = store.state.value): StatsReport {
        val today = LocalStore.currentRomeDayKey()
        val cached = snapshot.cachedStatsReport
        if (snapshot.isPaired && cached != null && cached.daysList.isNotEmpty()) {
            return StatsEngine.sliceReport(mergedCachedStats(cached, snapshot, today), days)
        }
        return StatsEngine.buildLocalStatsReport(
            records = localRecordsWithPending(snapshot, today),
            unsyncedDeltas = unsyncedDeltasWithPending(snapshot),
            config = snapshot.config,
            deviceId = snapshot.deviceId,
            deviceName = snapshot.deviceName,
            todayKey = today,
            days = days
        )
    }

    fun currentStatsReport(period: StatsPeriod, snapshot: StoreSnapshot = store.state.value): StatsReport {
        val today = LocalStore.currentRomeDayKey()
        val cached = snapshot.cachedStatsReport
        if (snapshot.isPaired && cached != null && cached.daysList.isNotEmpty()) {
            return StatsEngine.sliceReport(mergedCachedStats(cached, snapshot, today), period)
        }
        return StatsEngine.buildLocalStatsReport(
            records = localRecordsWithPending(snapshot, today),
            unsyncedDeltas = unsyncedDeltasWithPending(snapshot),
            config = snapshot.config,
            deviceId = snapshot.deviceId,
            deviceName = snapshot.deviceName,
            todayKey = today,
            period = period
        )
    }

    fun currentStatsReportForRange(
        fromKey: String,
        toKey: String,
        snapshot: StoreSnapshot = store.state.value
    ): StatsReport {
        val today = LocalStore.currentRomeDayKey()
        val cached = snapshot.cachedStatsReport
        if (snapshot.isPaired && cached != null && cached.daysList.isNotEmpty()) {
            return StatsEngine.sliceReportByDateRange(mergedCachedStats(cached, snapshot, today), fromKey, toKey)
        }
        return StatsEngine.buildLocalStatsReportForRange(
            records = localRecordsWithPending(snapshot, today),
            unsyncedDeltas = unsyncedDeltasWithPending(snapshot),
            config = snapshot.config,
            deviceId = snapshot.deviceId,
            deviceName = snapshot.deviceName,
            todayKey = today,
            fromKey = fromKey,
            toKey = toKey
        )
    }

    suspend fun refreshStats(
        days: Int? = null,
        from: String? = null,
        to: String? = null,
        all: Boolean = true
    ): StatsReport? = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        if (!snap.isPaired || token.isBlank()) return@withContext null
        when (val r = syncClient.fetchStats(snap.serverUrl, token, days = days, from = from, to = to, all = all)) {
            is ApiResult.Ok -> {
                if (all) {
                    lastStatsFetchMs = System.currentTimeMillis()
                    store.saveCachedStats(r.data)
                }
                r.data
            }
            is ApiResult.Err -> null
        }
    }

    suspend fun exportHistory(
        format: String,
        fromKey: String? = null,
        toKey: String? = null,
        categoryIdFilter: String? = null,
        deviceIdFilter: String? = null
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        val isUnfiltered = categoryIdFilter == null && deviceIdFilter == null
        val isAll = fromKey.isNullOrBlank() || toKey.isNullOrBlank()

        if (snap.isPaired && token.isNotBlank() && isUnfiltered) {
            val remote = syncClient.exportStats(
                baseUrl = snap.serverUrl,
                token = token,
                format = format,
                from = fromKey,
                to = toKey,
                all = isAll
            )
            if (remote is ApiResult.Ok) {
                return@withContext remote.data to true
            }
        }

        val baseReport = if (isAll) {
            currentStatsReport(StatsPeriod.ALL, snap)
        } else {
            currentStatsReportForRange(fromKey!!, toKey!!, snap)
        }
        val filtered = StatsEngine.filterReport(baseReport, categoryIdFilter, deviceIdFilter)
        val uncategorizedLabel = appContext.getString(R.string.stats_uncategorized)
        val catResolver: (String) -> String = { catId ->
            if (catId == StatsEngine.UNCATEGORIZED_CATEGORY_ID) {
                uncategorizedLabel
            } else {
                snap.config.categories.firstOrNull { it.id == catId }?.name
                    ?: filtered.byCategory[catId]?.name
                    ?: catId
            }
        }
        val devResolver: (String) -> String = { devId ->
            filtered.byDevice[devId]?.deviceName
                ?: snap.devices.firstOrNull { it.deviceId == devId }?.deviceName
                ?: if (devId == snap.deviceId) snap.deviceName else devId
        }
        val appResolver: (String) -> String = { pkg -> getAppLabel(pkg) }
        val payload = if (format.equals("csv", ignoreCase = true)) {
            StatsEngine.exportToCsv(filtered, catResolver, devResolver, appResolver, uncategorizedLabel)
        } else {
            StatsEngine.exportToJson(filtered, System.currentTimeMillis(), catResolver, devResolver, appResolver, uncategorizedLabel)
        }
        payload to false
    }

    suspend fun deleteHistory(fromKey: String? = null, toKey: String? = null): String? = withContext(Dispatchers.IO) {
        val snap = store.state.value
        val token = store.getDeviceToken()
        store.clearHistoryLocal(fromKey, toKey)
        if (fromKey.isNullOrBlank() || toKey.isNullOrBlank() || LocalStore.currentRomeDayKey() in fromKey..toKey) {
            mutateConfig { cfg, now, dev ->
                ConfigMutations.clearTodayAdjustments(cfg, LocalStore.currentRomeDayKey(), now, dev)
            }
        }
        TempoWidgetProvider.refreshAll(appContext)
        if (snap.isPaired && token.isNotBlank()) {
            when (val r = syncClient.deleteStatsHistory(snap.serverUrl, token, fromKey, toKey)) {
                is ApiResult.Ok -> {
                    r.data.totals?.let { store.saveRemoteTotals(it) }
                    lastStatsFetchMs = 0L
                    refreshStats(all = true)
                    null
                }
                is ApiResult.Err -> appContext.getString(R.string.history_delete_err_offline, r.message)
            }
        } else {
            null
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
            if (cleaned.isEmpty()) return@withContext ApiResult.Err(0, appContext.getString(R.string.repo_err_invalid_name))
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
            return@withContext ApiResult.Err(0, appContext.getString(R.string.repo_err_not_connected))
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
        val targetGroupId = snap.activeGroupId
        val targetFamilyId = snap.familyId
        val token = store.getDeviceToken()
        if (!snap.isPaired || token.isBlank() || snap.serverUrl.isBlank()) {
            store.setSyncStatus(syncing = false, error = null)
            return false
        }
        fun stillSameGroup(): Boolean {
            val cur = store.state.value
            return cur.activeGroupId == targetGroupId && cur.familyId == targetFamilyId
        }
        store.setSyncStatus(syncing = true, error = null)
        var lastError: String? = null
        var pushedDeltas = false

        // 1. Push unsynced deltas (solo in modalità dispositivo controllato)
        if (DeviceRolePolicy.shouldPushUsageDeltas(snap.deviceRole)) {
            val unsynced = snap.deltas.filter { !it.synced }
            if (unsynced.isNotEmpty()) {
                val batch = unsynced.take(250)
                when (val r = syncClient.pushDeltas(snap.serverUrl, token, batch)) {
                    is ApiResult.Ok -> {
                        if (!stillSameGroup()) return false
                        store.markDeltasSynced(batch.map { it.eventId }.toSet())
                        store.saveRemoteTotals(r.data.totals)
                        pushedDeltas = true
                    }
                    is ApiResult.Err -> {
                        if (!stillSameGroup()) return false
                        if (r.code == 401) {
                            store.setSyncStatus(syncing = false, error = appContext.getString(R.string.repo_err_token_invalid))
                            return false
                        }
                        lastError = r.message
                    }
                }
            }
        }

        if (!stillSameGroup()) return false

        // 2. Sync config (LWW)
        val currentCfg = store.state.value.config
        if (currentCfg.updatedAtMs > store.getLastConfigPushedAtMs()) {
            when (val r = syncClient.pushConfig(snap.serverUrl, token, currentCfg)) {
                is ApiResult.Ok -> {
                    if (!stillSameGroup()) return false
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
                    if (!stillSameGroup()) return false
                    val winner = LimitEngine.resolveConfigConflict(currentCfg, r.data)
                    if (winner != currentCfg) {
                        store.saveConfig(winner)
                    }
                    store.setLastConfigPushedAtMs(winner.updatedAtMs)
                }
                is ApiResult.Err -> {
                    lastError = lastError ?: if (r.code == -2) appContext.getString(R.string.repo_err_missing_config) else r.message
                }
            }
        }

        if (!stillSameGroup()) return false

        // 3. Fetch today's shared totals + 7-day history
        when (val r = syncClient.fetchToday(snap.serverUrl, token)) {
            is ApiResult.Ok -> {
                if (!stillSameGroup()) return false
                store.saveRemoteTotals(r.data.totals)
                if (r.data.history7Days.isNotEmpty()) {
                    store.saveHistory(r.data.history7Days)
                }
            }
            is ApiResult.Err -> {
                lastError = lastError ?: r.message
            }
        }

        if (!stillSameGroup()) return false

        // 4. Heartbeat with role and live permission status (solo per dispositivo controllato)
        val currentRole = store.state.value.deviceRole
        val perms = if (DeviceRolePolicy.showsPermissionsUi(currentRole)) {
            PermissionHelper.snapshot(appContext)
        } else {
            PermissionSnapshot()
        }
        when (val r = syncClient.sendHeartbeat(snap.serverUrl, token, store.state.value.deviceName, perms, APP_VERSION, currentRole)) {
            is ApiResult.Ok -> {
                if (!stillSameGroup()) return false
                store.setDevices(r.data)
            }
            is ApiResult.Err -> {
                lastError = lastError ?: r.message
            }
        }

        if (!stillSameGroup()) return false

        return if (lastError == null) {
            // Aggiorna report statistiche completo permanente quando ci sono nuovi delta,
            // cambio giorno o cache scaduta (> ~2 min)
            val nowMs = System.currentTimeMillis()
            val cachedReport = store.state.value.cachedStatsReport
            val shouldFetchStats = pushedDeltas ||
                cachedReport == null ||
                cachedReport.todayKey != LocalStore.currentRomeDayKey() ||
                nowMs - lastStatsFetchMs >= 120_000L
            if (shouldFetchStats) {
                when (val sr = syncClient.fetchStats(snap.serverUrl, token, all = true)) {
                    is ApiResult.Ok -> {
                        if (!stillSameGroup()) return false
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
        UiStrings.knownAppFallbackLabel(appContext, packageName)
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
        const val APP_VERSION = "1.27"

        @Volatile
        private var instance: AppRepository? = null

        fun get(context: Context): AppRepository =
            instance ?: synchronized(this) {
                instance ?: AppRepository(context).also { instance = it }
            }
    }
}

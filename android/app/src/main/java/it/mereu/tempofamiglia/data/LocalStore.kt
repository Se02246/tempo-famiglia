package it.mereu.tempofamiglia.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import it.mereu.tempofamiglia.domain.DailyUsageRecord
import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.GroupRegistry
import it.mereu.tempofamiglia.domain.GroupRegistryState
import it.mereu.tempofamiglia.domain.HistoryDay
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.LimitSliderPolicy
import it.mereu.tempofamiglia.domain.ManagedGroup
import it.mereu.tempofamiglia.domain.ManagedGroupSummary
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.PinLockoutPolicy
import it.mereu.tempofamiglia.domain.PinLockoutState
import it.mereu.tempofamiglia.domain.PinVerifyResult
import it.mereu.tempofamiglia.domain.RemoteTotals
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsReport
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageAccumulator
import it.mereu.tempofamiglia.domain.UsageDelta
import it.mereu.tempofamiglia.domain.UsageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

data class SyncStatus(
    val configured: Boolean = false,
    val lastSyncAtMs: Long = 0L,
    val syncing: Boolean = false,
    val lastError: String? = null
)

data class StoreSnapshot(
    val config: FamilyConfig,
    val deltas: List<UsageDelta>,
    val remoteTotals: RemoteTotals?,
    val history7Days: List<HistoryDay>,
    val localRecords: List<DailyUsageRecord> = emptyList(),
    val cachedStatsReport: StatsReport? = null,
    val devices: List<DeviceInfo>,
    val deviceId: String,
    val deviceName: String,
    val deviceRole: DeviceRole = DeviceRole.CHILD,
    val usageMode: UsageMode = UsageMode.MINOR,
    val hasPin: Boolean = false,
    val serverUrl: String,
    val familyId: String,
    val hasFamilyCode: Boolean = false,
    val isPaired: Boolean,
    val isFirstRunCompleted: Boolean,
    val syncStatus: SyncStatus,
    val todayDayKey: String,
    val activeCategoryName: String? = null,
    val activePackageName: String? = null,
    val managedGroups: List<ManagedGroupSummary> = emptyList(),
    val activeGroupId: String? = null,
    val dismissedSeedPackages: Set<String> = emptySet(),
    val pendingDelta: UsageDelta? = null
)

class LocalStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val filesDir = appContext.filesDir
    private val groupsRootDir = File(filesDir, "groups")
    private val lock = Any()

    private val configFile = File(filesDir, "config.json")
    private val ledgerFile = File(filesDir, "ledger.json")
    private val remoteFile = File(filesDir, "remote_cache.json")
    private val historyFile = File(filesDir, "history.json")
    private val statsAggFile = File(filesDir, "stats_agg.json")
    private val statsCacheFile = File(filesDir, "stats_cache.json")
    private val groupsFile = File(filesDir, "groups.json")

    private var groupRegistry: GroupRegistryState = GroupRegistryState()

    private val _state: MutableStateFlow<StoreSnapshot>
    val state: StateFlow<StoreSnapshot>

    init {
        val deviceId = ensureDeviceId()
        val deviceName = ensureDeviceName()
        val deviceRole = DeviceRole.fromStorageKey(prefs.getString(KEY_DEVICE_ROLE, null))
        val usageMode = UsageMode.fromStorageKey(prefs.getString(KEY_USAGE_MODE, null))
        val rawStoredUrl = prefs.getString(KEY_SERVER_URL, "") ?: ""
        val legacyServerUrl = UrlPolicy.normalizeServerUrl(rawStoredUrl)
        if (legacyServerUrl.isNotBlank() && legacyServerUrl != rawStoredUrl) {
            prefs.edit().putString(KEY_SERVER_URL, legacyServerUrl).apply()
        }
        val legacyFamilyId = prefs.getString(KEY_FAMILY_ID, "") ?: ""
        val legacyTokenEnc = prefs.getString(KEY_DEVICE_TOKEN, "") ?: ""
        val legacyCodeEnc = prefs.getString(KEY_FAMILY_CODE, "") ?: ""
        val legacyTokenPlain = readAndMigrateToken()
        val legacyCodePlain = readAndMigrateFamilyCode()
        val legacyLastSync = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        val legacyLastPush = prefs.getLong(KEY_LAST_CONFIG_PUSH_MS, 0L)

        val installedPackages = if (deviceRole == DeviceRole.PARENT) emptySet() else queryLaunchablePackageNames()
        val rootConfigExisted = configFile.exists()
        val rootConfig = loadConfigFromFile(configFile, deviceId, installedPackages)
        val rootRemote = loadRemoteTotalsFromFile(remoteFile)
        val rootHistory = loadHistoryFromFile(historyFile)
        val rootCachedStats = loadCachedStatsFromFile(statsCacheFile)

        // Carica registro multi-gruppo (con migrazione trasparente da installazione singola)
        groupRegistry = loadGroupRegistry()
        if (groupRegistry.groups.isEmpty() && legacyServerUrl.isNotBlank() && legacyTokenPlain.isNotBlank()) {
            val famId = legacyFamilyId.ifBlank { "default" }
            val gid = GroupRegistry.buildGroupId(legacyServerUrl, famId)
            val tokEnc = TokenCrypto.encrypt(legacyTokenPlain).ifBlank { legacyTokenEnc }
            val codeEnc = if (legacyCodePlain.isNotBlank()) TokenCrypto.encrypt(legacyCodePlain).ifBlank { legacyCodeEnc } else ""
            val migrated = ManagedGroup(
                id = gid,
                label = rootConfig.childName.ifBlank { "Gruppo" },
                serverUrl = legacyServerUrl,
                familyId = famId,
                deviceId = deviceId,
                encryptedToken = tokEnc,
                encryptedFamilyCode = codeEnc,
                lastSyncAtMs = legacyLastSync,
                lastConfigPushedAtMs = legacyLastPush
            )
            groupRegistry = GroupRegistry.addOrUpdateGroup(groupRegistry, migrated, setActive = true)
            saveGroupRegistry()
            val dir = groupDir(gid)
            dir.mkdirs()
            writeAtomic(File(dir, "config.json"), JsonCodec.configToJson(rootConfig).toString())
            if (rootRemote != null) {
                writeAtomic(File(dir, "remote_cache.json"), JsonCodec.remoteTotalsToJson(rootRemote).toString())
            }
            if (rootHistory.isNotEmpty()) {
                writeAtomic(File(dir, "history.json"), JsonCodec.historyToJson(rootHistory).toString())
            }
            if (rootCachedStats != null) {
                writeAtomic(File(dir, "stats_cache.json"), JsonCodec.statsReportToJson(rootCachedStats).toString())
            }
        }

        val activeGroup = groupRegistry.activeGroup
        val activeConfigFile = if (activeGroup != null) groupFile(activeGroup.id, "config.json") else configFile
        val activeConfigExisted = activeConfigFile.exists() || rootConfigExisted
        var config = if (activeGroup != null) {
            loadConfigFromFile(groupFile(activeGroup.id, "config.json"), deviceId, installedPackages)
        } else {
            rootConfig
        }
        val deltas = pruneOldDeltas(loadDeltas())
        val remote = if (activeGroup != null) loadRemoteTotalsFromFile(groupFile(activeGroup.id, "remote_cache.json")) ?: rootRemote else rootRemote
        val history = if (activeGroup != null) loadHistoryFromFile(groupFile(activeGroup.id, "history.json")).ifEmpty { rootHistory } else rootHistory
        val today = currentRomeDayKey()
        var localRecords = StatsEngine.normalizeRecords(loadLocalRecords())
        val cachedStats = if (activeGroup != null) loadCachedStatsFromFile(groupFile(activeGroup.id, "stats_cache.json")) ?: rootCachedStats else rootCachedStats
        val devices = if (activeGroup != null) loadDevicesFromFile(groupFile(activeGroup.id, "devices_cache.json")) else emptyList()

        // Migrazione una-tantum storico permanente: incorpora eventuali delta legacy negli aggregati locali
        if (!prefs.getBoolean(KEY_PERMANENT_HISTORY_MIGRATION_V1_DONE, false)) {
            val effDevId = activeGroup?.deviceId?.ifBlank { deviceId } ?: deviceId
            val migratedRecords = StatsEngine.migrateLegacyDataToRecords(
                existingRecords = localRecords,
                legacyDeltas = deltas,
                config = config,
                deviceId = effDevId
            )
            if (migratedRecords != localRecords) {
                localRecords = migratedRecords
                writeAtomic(statsAggFile, JsonCodec.dailyRecordsToJson(localRecords).toString())
            }
            prefs.edit().putBoolean(KEY_PERMANENT_HISTORY_MIGRATION_V1_DONE, true).apply()
        }

        // Migrazione una-tantum voci seed fantasma per installazioni esistenti
        if (deviceRole != DeviceRole.PARENT &&
            !prefs.getBoolean(KEY_GHOST_SEED_MIGRATION_V1_DONE, false) &&
            installedPackages.isNotEmpty()
        ) {
            if (activeConfigExisted) {
                val knownUsed = buildSet {
                    deltas.forEach { add(it.packageName) }
                    localRecords.forEach { add(it.packageName) }
                    remote?.byPackageSeconds?.keys?.let { addAll(it) }
                    cachedStats?.byPackage?.keys?.let { addAll(it) }
                }
                val effDevId = activeGroup?.deviceId?.ifBlank { deviceId } ?: deviceId
                val cleaned = SeedDefaults.cleanupGhostSeedPackages(
                    config = config,
                    installedPackages = installedPackages,
                    knownUsedPackages = knownUsed,
                    nowMs = System.currentTimeMillis(),
                    deviceId = effDevId
                )
                if (cleaned != config) {
                    config = cleaned
                    val serialized = JsonCodec.configToJson(cleaned).toString()
                    writeAtomic(configFile, serialized)
                    if (activeGroup != null) {
                        writeAtomic(groupFile(activeGroup.id, "config.json"), serialized)
                    }
                }
            }
            prefs.edit().putBoolean(KEY_GHOST_SEED_MIGRATION_V1_DONE, true).apply()
        }

        val dismissedSeedPackages = prefs.getStringSet(KEY_DISMISSED_SEED_PACKAGES, emptySet())?.toSet() ?: emptySet()

        val effServerUrl = activeGroup?.serverUrl ?: legacyServerUrl
        val effFamilyId = activeGroup?.familyId ?: legacyFamilyId
        val effToken = if (activeGroup != null) decryptStored(activeGroup.encryptedToken) else legacyTokenPlain
        val effHasCode = if (activeGroup != null) decryptStored(activeGroup.encryptedFamilyCode).isNotBlank() else legacyCodePlain.isNotBlank()
        val effLastSync = activeGroup?.lastSyncAtMs ?: legacyLastSync
        val isPaired = effServerUrl.isNotBlank() && effToken.isNotBlank()

        _state = MutableStateFlow(
            StoreSnapshot(
                config = config,
                deltas = deltas,
                remoteTotals = remote,
                history7Days = history,
                localRecords = localRecords,
                cachedStatsReport = cachedStats,
                devices = devices,
                deviceId = activeGroup?.deviceId?.ifBlank { deviceId } ?: deviceId,
                deviceName = deviceName,
                deviceRole = deviceRole,
                usageMode = usageMode,
                hasPin = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank(),
                serverUrl = effServerUrl,
                familyId = effFamilyId,
                hasFamilyCode = effHasCode,
                isPaired = isPaired,
                isFirstRunCompleted = prefs.getBoolean(KEY_FIRST_RUN_DONE, false),
                syncStatus = SyncStatus(
                    configured = isPaired,
                    lastSyncAtMs = effLastSync
                ),
                todayDayKey = today,
                managedGroups = groupSummaries(),
                activeGroupId = activeGroup?.id,
                dismissedSeedPackages = dismissedSeedPackages
            )
        )
        state = _state.asStateFlow()
    }

    private fun isEnglishLocale(): Boolean =
        appContext.resources.configuration.locales.get(0)?.language?.equals("en", ignoreCase = true) == true

    private fun groupDir(groupId: String): File =
        File(groupsRootDir, GroupRegistry.safeGroupId(groupId))

    private fun groupFile(groupId: String, name: String): File =
        File(groupDir(groupId), name)

    private fun decryptStored(raw: String): String =
        TokenCrypto.decrypt(raw).first

    private fun groupSummaries(): List<ManagedGroupSummary> =
        groupRegistry.groups.map {
            ManagedGroupSummary(
                id = it.id,
                label = it.label,
                serverUrl = it.serverUrl,
                familyId = it.familyId,
                lastSyncAtMs = it.lastSyncAtMs
            )
        }

    private fun saveGroupRegistry() {
        writeAtomic(
            groupsFile,
            JsonCodec.managedGroupsToJson(groupRegistry.activeGroupId, groupRegistry.groups).toString()
        )
    }

    private fun loadGroupRegistry(): GroupRegistryState = runCatching {
        if (!groupsFile.exists()) return@runCatching GroupRegistryState()
        val (activeId, list) = JsonCodec.managedGroupsFromJson(JSONObject(groupsFile.readText()))
        val resolvedActive = when {
            activeId != null && list.any { it.id == activeId } -> activeId
            else -> list.firstOrNull()?.id
        }
        GroupRegistryState(groups = list, activeGroupId = resolvedActive)
    }.getOrElse { GroupRegistryState() }

    private fun ensureDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "dev_" + UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    private fun ensureDeviceName(): String {
        val existing = prefs.getString(KEY_DEVICE_NAME, null)
        if (!existing.isNullOrBlank()) return existing
        val model = Build.MODEL?.trim().takeUnless { it.isNullOrBlank() } ?: "Dispositivo Android"
        prefs.edit().putString(KEY_DEVICE_NAME, model).apply()
        return model
    }

    private fun readAndMigrateToken(): String {
        val raw = prefs.getString(KEY_DEVICE_TOKEN, "") ?: ""
        val (plain, needsMigration) = TokenCrypto.decrypt(raw)
        if (needsMigration && plain.isNotBlank()) {
            val encrypted = TokenCrypto.encrypt(plain)
            if (encrypted.isNotBlank()) {
                prefs.edit().putString(KEY_DEVICE_TOKEN, encrypted).apply()
            }
        }
        return plain
    }

    fun getDeviceToken(): String = synchronized(lock) {
        val active = groupRegistry.activeGroup
        if (active != null) {
            val dec = decryptStored(active.encryptedToken)
            if (dec.isNotBlank()) return dec
        }
        readAndMigrateToken()
    }

    fun getGroupToken(groupId: String): String = synchronized(lock) {
        val g = groupRegistry.groups.firstOrNull { it.id == groupId } ?: return ""
        decryptStored(g.encryptedToken)
    }

    private fun readAndMigrateFamilyCode(): String {
        val raw = prefs.getString(KEY_FAMILY_CODE, "") ?: ""
        val (plain, needsMigration) = TokenCrypto.decrypt(raw)
        if (needsMigration && plain.isNotBlank()) {
            val encrypted = TokenCrypto.encrypt(plain)
            if (encrypted.isNotBlank()) {
                prefs.edit().putString(KEY_FAMILY_CODE, encrypted).apply()
            }
        }
        return plain
    }

    fun getFamilyCode(): String = synchronized(lock) {
        val active = groupRegistry.activeGroup
        if (active != null) {
            val dec = decryptStored(active.encryptedFamilyCode)
            if (dec.isNotBlank()) return dec
        }
        readAndMigrateFamilyCode()
    }

    fun getGroupFamilyCode(groupId: String): String = synchronized(lock) {
        val g = groupRegistry.groups.firstOrNull { it.id == groupId } ?: return ""
        decryptStored(g.encryptedFamilyCode)
    }

    fun saveFamilyCode(code: String) {
        synchronized(lock) {
            val encrypted = if (code.isNotBlank()) TokenCrypto.encrypt(code) else ""
            if (encrypted.isNotBlank()) {
                prefs.edit().putString(KEY_FAMILY_CODE, encrypted).apply()
            } else {
                prefs.edit().remove(KEY_FAMILY_CODE).apply()
            }
            val activeId = groupRegistry.activeGroupId
            if (activeId != null) {
                val updated = groupRegistry.groups.map {
                    if (it.id == activeId) it.copy(encryptedFamilyCode = encrypted) else it
                }
                groupRegistry = groupRegistry.copy(groups = updated)
                saveGroupRegistry()
            }
            _state.value = _state.value.copy(
                hasFamilyCode = encrypted.isNotBlank(),
                managedGroups = groupSummaries()
            )
        }
    }

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String) {
        require(PinCrypto.isValidPinFormat(pin)) { "PIN must be 4-6 digits." }
        val hash = PinCrypto.hashPin(pin)
        synchronized(lock) {
            prefs.edit()
                .putString(KEY_PIN_HASH, hash)
                .putInt(KEY_PIN_FAILED_ATTEMPTS, 0)
                .putLong(KEY_PIN_LOCKED_UNTIL_MS, 0L)
                .apply()
            _state.value = _state.value.copy(hasPin = true)
        }
    }

    fun clearPin() {
        synchronized(lock) {
            prefs.edit()
                .remove(KEY_PIN_HASH)
                .putInt(KEY_PIN_FAILED_ATTEMPTS, 0)
                .putLong(KEY_PIN_LOCKED_UNTIL_MS, 0L)
                .apply()
            _state.value = _state.value.copy(hasPin = false)
        }
    }

    fun getPinLockoutRemainingSeconds(): Int = synchronized(lock) {
        val state = PinLockoutState(
            failedAttempts = prefs.getInt(KEY_PIN_FAILED_ATTEMPTS, 0),
            lockedUntilMs = prefs.getLong(KEY_PIN_LOCKED_UNTIL_MS, 0L)
        )
        PinLockoutPolicy.remainingLockoutSeconds(state, System.currentTimeMillis())
    }

    fun verifyPin(pin: String): PinVerifyResult = synchronized(lock) {
        val nowMs = System.currentTimeMillis()
        val state = PinLockoutState(
            failedAttempts = prefs.getInt(KEY_PIN_FAILED_ATTEMPTS, 0),
            lockedUntilMs = prefs.getLong(KEY_PIN_LOCKED_UNTIL_MS, 0L)
        )
        val matches = if (PinLockoutPolicy.remainingLockoutSeconds(state, nowMs) > 0) {
            false
        } else {
            PinCrypto.verifyPin(pin, prefs.getString(KEY_PIN_HASH, null))
        }
        val (nextState, result) = PinLockoutPolicy.evaluateAttempt(state, matches, nowMs)
        prefs.edit()
            .putInt(KEY_PIN_FAILED_ATTEMPTS, nextState.failedAttempts)
            .putLong(KEY_PIN_LOCKED_UNTIL_MS, nextState.lockedUntilMs)
            .apply()
        result
    }

    fun setFirstRunCompleted(completed: Boolean) {
        synchronized(lock) {
            prefs.edit().putBoolean(KEY_FIRST_RUN_DONE, completed).apply()
            _state.value = _state.value.copy(isFirstRunCompleted = completed)
        }
    }

    fun setDeviceName(name: String) {
        val cleaned = name.trim().ifEmpty { "Dispositivo" }.take(60)
        synchronized(lock) {
            prefs.edit().putString(KEY_DEVICE_NAME, cleaned).apply()
            _state.value = _state.value.copy(deviceName = cleaned)
        }
    }

    fun setUsageMode(mode: UsageMode) {
        synchronized(lock) {
            prefs.edit().putString(KEY_USAGE_MODE, mode.storageKey).apply()
            _state.value = _state.value.copy(usageMode = mode)
        }
    }

    fun setDeviceRole(role: DeviceRole) {
        synchronized(lock) {
            prefs.edit().putString(KEY_DEVICE_ROLE, role.storageKey).apply()
            val prevGroups = groupRegistry
            val enforced = GroupRegistry.enforceSingleGroupForControlled(prevGroups, role)
            if (enforced != prevGroups) {
                val removedIds = prevGroups.groups.map { it.id }.toSet() - enforced.groups.map { it.id }.toSet()
                removedIds.forEach { runCatching { groupDir(it).deleteRecursively() } }
                groupRegistry = enforced
                saveGroupRegistry()
            }
            _state.value = _state.value.copy(
                deviceRole = role,
                managedGroups = groupSummaries(),
                activeGroupId = groupRegistry.activeGroupId
            )
        }
    }

    fun setServerUrl(url: String) {
        val cleaned = UrlPolicy.normalizeServerUrl(url)
        synchronized(lock) {
            val editor = prefs.edit()
            if (cleaned.isNotBlank()) {
                editor.putString(KEY_SERVER_URL, cleaned)
            } else {
                editor.remove(KEY_SERVER_URL)
            }
            editor.apply()
            val cur = _state.value
            val paired = cleaned.isNotBlank() && getDeviceToken().isNotBlank()
            _state.value = cur.copy(
                serverUrl = cleaned,
                isPaired = paired,
                syncStatus = cur.syncStatus.copy(configured = paired)
            )
        }
    }

    fun savePairing(
        serverUrl: String,
        familyId: String,
        deviceId: String,
        deviceToken: String,
        familyCode: String = "",
        groupLabel: String = "",
        addAsNewGroup: Boolean = false
    ) {
        val cleanedUrl = UrlPolicy.normalizeServerUrl(serverUrl)
        require(cleanedUrl.isNotBlank()) { "Server URL missing." }
        synchronized(lock) {
            val cur = _state.value
            val encryptedToken = TokenCrypto.encrypt(deviceToken)
            val encryptedCode = if (familyCode.isNotBlank()) TokenCrypto.encrypt(familyCode) else ""
            val resolvedGroupId = GroupRegistry.buildGroupId(cleanedUrl, familyId.ifBlank { "default" })
            val resolvedLabel = groupLabel.trim()
                .ifEmpty { cur.config.childName.takeIf { !addAsNewGroup && it.isNotBlank() } ?: "" }
                .ifEmpty { familyId.take(24).ifEmpty { "Group" } }
                .take(48)

            val newGroup = ManagedGroup(
                id = resolvedGroupId,
                label = resolvedLabel,
                serverUrl = cleanedUrl,
                familyId = familyId,
                deviceId = deviceId,
                encryptedToken = encryptedToken,
                encryptedFamilyCode = encryptedCode,
                lastSyncAtMs = 0L,
                lastConfigPushedAtMs = 0L
            )

            groupRegistry = if (DeviceRolePolicy.canManageMultipleGroups(cur.deviceRole)) {
                GroupRegistry.addOrUpdateGroup(groupRegistry, newGroup, setActive = true)
            } else {
                // Dispositivo controllato appartiene a un solo gruppo
                val oldIds = groupRegistry.groups.map { it.id }.filter { it != resolvedGroupId }
                oldIds.forEach { runCatching { groupDir(it).deleteRecursively() } }
                GroupRegistryState(groups = listOf(newGroup), activeGroupId = resolvedGroupId)
            }
            saveGroupRegistry()
            groupDir(resolvedGroupId).mkdirs()

            val editor = prefs.edit()
                .putString(KEY_SERVER_URL, cleanedUrl)
                .putString(KEY_FAMILY_ID, familyId)
                .putString(KEY_DEVICE_ID, deviceId)
                .putString(KEY_DEVICE_TOKEN, encryptedToken)
                .remove(KEY_ACCOUNT_EMAIL)
            if (encryptedCode.isNotBlank()) {
                editor.putString(KEY_FAMILY_CODE, encryptedCode)
            } else {
                editor.remove(KEY_FAMILY_CODE)
            }
            editor.apply()

            val hasCode = decryptStored(groupRegistry.activeGroup?.encryptedFamilyCode.orEmpty()).isNotBlank()
            val nextRemote = if (addAsNewGroup) null else cur.remoteTotals
            val nextHistory = if (addAsNewGroup) emptyList() else cur.history7Days
            val nextStats = if (addAsNewGroup) null else cur.cachedStatsReport
            val nextDevices = if (addAsNewGroup) emptyList() else cur.devices
            _state.value = cur.copy(
                remoteTotals = nextRemote,
                history7Days = nextHistory,
                cachedStatsReport = nextStats,
                devices = nextDevices,
                serverUrl = cleanedUrl,
                familyId = familyId,
                deviceId = deviceId,
                hasFamilyCode = hasCode,
                isPaired = cleanedUrl.isNotBlank() && encryptedToken.isNotBlank(),
                syncStatus = cur.syncStatus.copy(configured = true, lastSyncAtMs = 0L, lastError = null),
                managedGroups = groupSummaries(),
                activeGroupId = groupRegistry.activeGroupId
            )
        }
    }

    fun switchActiveGroup(groupId: String): Boolean = synchronized(lock) {
        val prevActiveId = groupRegistry.activeGroupId
        if (prevActiveId == groupId) return true
        val target = groupRegistry.groups.firstOrNull { it.id == groupId } ?: return false

        // Salva lo stato corrente nella cartella del gruppo precedente
        if (prevActiveId != null) {
            val prevDir = groupDir(prevActiveId)
            prevDir.mkdirs()
            val cur = _state.value
            writeAtomic(File(prevDir, "config.json"), JsonCodec.configToJson(cur.config).toString())
            cur.remoteTotals?.let {
                writeAtomic(File(prevDir, "remote_cache.json"), JsonCodec.remoteTotalsToJson(it).toString())
            }
            writeAtomic(File(prevDir, "history.json"), JsonCodec.historyToJson(cur.history7Days).toString())
            cur.cachedStatsReport?.let {
                writeAtomic(File(prevDir, "stats_cache.json"), JsonCodec.statsReportToJson(it).toString())
            }
            writeAtomic(File(prevDir, "devices_cache.json"), JsonCodec.devicesToJson(cur.devices).toString())
        }

        groupRegistry = GroupRegistry.switchActiveGroup(groupRegistry, groupId)
        saveGroupRegistry()

        val installedForSeed = if (_state.value.deviceRole == DeviceRole.PARENT) emptySet() else queryLaunchablePackageNames()
        val cfg = loadConfigFromFile(groupFile(target.id, "config.json"), target.deviceId, installedForSeed)
        val remote = loadRemoteTotalsFromFile(groupFile(target.id, "remote_cache.json"))
        val history = loadHistoryFromFile(groupFile(target.id, "history.json"))
        val cachedStats = loadCachedStatsFromFile(groupFile(target.id, "stats_cache.json"))
        val devices = loadDevicesFromFile(groupFile(target.id, "devices_cache.json"))
        val token = decryptStored(target.encryptedToken)
        val hasCode = decryptStored(target.encryptedFamilyCode).isNotBlank()
        val paired = target.serverUrl.isNotBlank() && token.isNotBlank()

        // Sincronizza legacy prefs con il gruppo attivo
        val editor = prefs.edit()
            .putString(KEY_SERVER_URL, target.serverUrl)
            .putString(KEY_FAMILY_ID, target.familyId)
            .putString(KEY_DEVICE_ID, target.deviceId)
            .putString(KEY_DEVICE_TOKEN, target.encryptedToken)
            .putLong(KEY_LAST_SYNC_MS, target.lastSyncAtMs)
            .putLong(KEY_LAST_CONFIG_PUSH_MS, target.lastConfigPushedAtMs)
        if (target.encryptedFamilyCode.isNotBlank()) {
            editor.putString(KEY_FAMILY_CODE, target.encryptedFamilyCode)
        } else {
            editor.remove(KEY_FAMILY_CODE)
        }
        editor.apply()

        _state.value = _state.value.copy(
            config = cfg,
            remoteTotals = remote,
            history7Days = history,
            cachedStatsReport = cachedStats,
            devices = devices,
            deviceId = target.deviceId.ifBlank { _state.value.deviceId },
            serverUrl = target.serverUrl,
            familyId = target.familyId,
            hasFamilyCode = hasCode,
            isPaired = paired,
            syncStatus = SyncStatus(
                configured = paired,
                lastSyncAtMs = target.lastSyncAtMs
            ),
            todayDayKey = currentRomeDayKey(),
            managedGroups = groupSummaries(),
            activeGroupId = target.id,
            pendingDelta = null
        )
        true
    }

    fun renameManagedGroup(groupId: String, newLabel: String) {
        synchronized(lock) {
            groupRegistry = GroupRegistry.renameGroup(groupRegistry, groupId, newLabel)
            saveGroupRegistry()
            _state.value = _state.value.copy(managedGroups = groupSummaries())
        }
    }

    fun getManagedGroup(groupId: String): ManagedGroup? = synchronized(lock) {
        groupRegistry.groups.firstOrNull { it.id == groupId }
    }

    fun removeManagedGroup(groupId: String) {
        synchronized(lock) {
            val wasActive = groupRegistry.activeGroupId == groupId
            groupRegistry = GroupRegistry.removeGroup(groupRegistry, groupId)
            saveGroupRegistry()
            runCatching { groupDir(groupId).deleteRecursively() }

            val nextActive = groupRegistry.activeGroup
            if (nextActive == null) {
                prefs.edit()
                    .remove(KEY_FAMILY_ID)
                    .remove(KEY_DEVICE_TOKEN)
                    .remove(KEY_FAMILY_CODE)
                    .remove(KEY_ACCOUNT_EMAIL)
                    .putLong(KEY_LAST_SYNC_MS, 0L)
                    .putLong(KEY_LAST_CONFIG_PUSH_MS, 0L)
                    .apply()
                _state.value = _state.value.copy(
                    familyId = "",
                    hasFamilyCode = false,
                    isPaired = false,
                    devices = emptyList(),
                    remoteTotals = null,
                    cachedStatsReport = null,
                    history7Days = emptyList(),
                    syncStatus = SyncStatus(configured = false),
                    managedGroups = emptyList(),
                    activeGroupId = null,
                    pendingDelta = null
                )
            } else if (wasActive) {
                // Carica il prossimo gruppo rimasto senza sovrascrivere il gruppo eliminato
                val installedForSeed = if (_state.value.deviceRole == DeviceRole.PARENT) emptySet() else queryLaunchablePackageNames()
                val cfg = loadConfigFromFile(groupFile(nextActive.id, "config.json"), nextActive.deviceId, installedForSeed)
                val remote = loadRemoteTotalsFromFile(groupFile(nextActive.id, "remote_cache.json"))
                val history = loadHistoryFromFile(groupFile(nextActive.id, "history.json"))
                val cachedStats = loadCachedStatsFromFile(groupFile(nextActive.id, "stats_cache.json"))
                val devices = loadDevicesFromFile(groupFile(nextActive.id, "devices_cache.json"))
                val paired = nextActive.serverUrl.isNotBlank() && decryptStored(nextActive.encryptedToken).isNotBlank()
                val hasCode = decryptStored(nextActive.encryptedFamilyCode).isNotBlank()

                val editor = prefs.edit()
                    .putString(KEY_SERVER_URL, nextActive.serverUrl)
                    .putString(KEY_FAMILY_ID, nextActive.familyId)
                    .putString(KEY_DEVICE_ID, nextActive.deviceId)
                    .putString(KEY_DEVICE_TOKEN, nextActive.encryptedToken)
                    .putLong(KEY_LAST_SYNC_MS, nextActive.lastSyncAtMs)
                    .putLong(KEY_LAST_CONFIG_PUSH_MS, nextActive.lastConfigPushedAtMs)
                if (nextActive.encryptedFamilyCode.isNotBlank()) editor.putString(KEY_FAMILY_CODE, nextActive.encryptedFamilyCode)
                else editor.remove(KEY_FAMILY_CODE)
                editor.apply()

                _state.value = _state.value.copy(
                    config = cfg,
                    remoteTotals = remote,
                    history7Days = history,
                    cachedStatsReport = cachedStats,
                    devices = devices,
                    deviceId = nextActive.deviceId.ifBlank { _state.value.deviceId },
                    serverUrl = nextActive.serverUrl,
                    familyId = nextActive.familyId,
                    hasFamilyCode = hasCode,
                    isPaired = paired,
                    syncStatus = SyncStatus(configured = paired, lastSyncAtMs = nextActive.lastSyncAtMs),
                    managedGroups = groupSummaries(),
                    activeGroupId = nextActive.id,
                    pendingDelta = null
                )
            } else {
                _state.value = _state.value.copy(
                    managedGroups = groupSummaries(),
                    activeGroupId = groupRegistry.activeGroupId
                )
            }
        }
    }

    fun clearPairing() {
        synchronized(lock) {
            val activeId = groupRegistry.activeGroupId
            if (activeId != null) {
                removeManagedGroup(activeId)
            } else {
                prefs.edit()
                    .remove(KEY_FAMILY_ID)
                    .remove(KEY_DEVICE_TOKEN)
                    .remove(KEY_FAMILY_CODE)
                    .remove(KEY_ACCOUNT_EMAIL)
                    .putLong(KEY_LAST_SYNC_MS, 0L)
                    .apply()
                _state.value = _state.value.copy(
                    familyId = "",
                    hasFamilyCode = false,
                    isPaired = false,
                    devices = emptyList(),
                    syncStatus = SyncStatus(configured = false)
                )
            }
        }
    }

    fun saveConfig(config: FamilyConfig) {
        synchronized(lock) {
            val serialized = JsonCodec.configToJson(config).toString()
            writeAtomic(configFile, serialized)
            val activeId = groupRegistry.activeGroupId
            if (activeId != null) {
                writeAtomic(groupFile(activeId, "config.json"), serialized)
            }
            _state.value = _state.value.copy(config = config)
        }
    }

    fun setPendingDelta(delta: UsageDelta?) {
        synchronized(lock) {
            val cur = _state.value
            val prev = cur.pendingDelta
            if (prev?.packageName == delta?.packageName &&
                prev?.dayKey == delta?.dayKey &&
                prev?.seconds == delta?.seconds &&
                prev?.categoryId == delta?.categoryId
            ) {
                return
            }
            val nextToday = if (delta != null && delta.dayKey != cur.todayDayKey) currentRomeDayKey() else cur.todayDayKey
            _state.value = cur.copy(pendingDelta = delta, todayDayKey = nextToday)
        }
    }

    fun appendDelta(delta: UsageDelta, nextPendingDelta: UsageDelta? = null) {
        if (delta.seconds <= 0) return
        synchronized(lock) {
            val cur = _state.value
            val today = currentRomeDayKey()
            val nextDeltas = pruneOldDeltas(cur.deltas + delta)
            val resolvedCat = delta.categoryId ?: LimitEngine.findCategoryForPackage(cur.config, delta.packageName)?.id
            val nextRecords = StatsEngine.foldDeltaIntoRecords(
                records = cur.localRecords,
                delta = delta,
                deviceId = cur.deviceId,
                resolvedCategoryId = resolvedCat,
                todayKey = today
            )
            writeAtomic(ledgerFile, JsonCodec.deltasToJson(nextDeltas).toString())
            writeAtomic(statsAggFile, JsonCodec.dailyRecordsToJson(nextRecords).toString())
            _state.value = cur.copy(
                deltas = nextDeltas,
                localRecords = nextRecords,
                todayDayKey = today,
                pendingDelta = nextPendingDelta
            )
        }
    }

    fun markDeltasSynced(eventIds: Set<String>) {
        if (eventIds.isEmpty()) return
        synchronized(lock) {
            val cur = _state.value
            val nextDeltas = cur.deltas.map {
                if (eventIds.contains(it.eventId)) it.copy(synced = true) else it
            }
            writeAtomic(ledgerFile, JsonCodec.deltasToJson(nextDeltas).toString())
            _state.value = cur.copy(deltas = nextDeltas)
        }
    }

    fun saveRemoteTotals(remoteTotals: RemoteTotals) {
        synchronized(lock) {
            val cur = _state.value
            val prev = cur.remoteTotals
            val isResetAdvance = prev != null && prev.dayKey == remoteTotals.dayKey && (
                remoteTotals.resetVersion > prev.resetVersion ||
                    (remoteTotals.resetAtMs > 0L && remoteTotals.resetAtMs > prev.resetAtMs)
                )
            val isFreshResetOnDay = (prev == null || prev.dayKey != remoteTotals.dayKey) &&
                remoteTotals.resetVersion > 0 && remoteTotals.resetAtMs > 0L

            if (isResetAdvance || isFreshResetOnDay) {
                val filtered = UsageAccumulator.pruneDeltasForReset(
                    deltas = cur.deltas,
                    dayKey = remoteTotals.dayKey,
                    resetAtMs = remoteTotals.resetAtMs
                )
                writeAtomic(ledgerFile, JsonCodec.deltasToJson(filtered).toString())
                val rtJson = JsonCodec.remoteTotalsToJson(remoteTotals).toString()
                writeAtomic(remoteFile, rtJson)
                groupRegistry.activeGroupId?.let { writeAtomic(groupFile(it, "remote_cache.json"), rtJson) }
                _state.value = cur.copy(
                    remoteTotals = remoteTotals,
                    deltas = filtered,
                    todayDayKey = currentRomeDayKey()
                )
                return
            }
            val rtJson = JsonCodec.remoteTotalsToJson(remoteTotals).toString()
            writeAtomic(remoteFile, rtJson)
            groupRegistry.activeGroupId?.let { writeAtomic(groupFile(it, "remote_cache.json"), rtJson) }
            _state.value = cur.copy(remoteTotals = remoteTotals, todayDayKey = currentRomeDayKey())
        }
    }

    fun resetTodayLocal(dayKey: String = currentRomeDayKey()) {
        synchronized(lock) {
            val cur = _state.value
            val nowMs = System.currentTimeMillis()
            val emptyRemote = RemoteTotals(
                dayKey = dayKey,
                resetVersion = (cur.remoteTotals?.resetVersion ?: 0) + 1,
                resetAtMs = nowMs
            )
            val filtered = cur.deltas.filterNot { it.dayKey == dayKey }
            val filteredRecords = cur.localRecords.filterNot { it.dayKey == dayKey }
            writeAtomic(ledgerFile, JsonCodec.deltasToJson(filtered).toString())
            writeAtomic(statsAggFile, JsonCodec.dailyRecordsToJson(filteredRecords).toString())
            writeAtomic(remoteFile, JsonCodec.remoteTotalsToJson(emptyRemote).toString())
            _state.value = cur.copy(
                deltas = filtered,
                localRecords = filteredRecords,
                remoteTotals = emptyRemote,
                pendingDelta = null
            )
        }
    }

    fun clearHistoryLocal(fromDay: String? = null, toDay: String? = null) {
        synchronized(lock) {
            val cur = _state.value
            val today = currentRomeDayKey()
            val nowMs = System.currentTimeMillis()
            val activeId = groupRegistry.activeGroupId

            if (fromDay.isNullOrBlank() || toDay.isNullOrBlank()) {
                val emptyRemote = RemoteTotals(
                    dayKey = today,
                    resetVersion = (cur.remoteTotals?.resetVersion ?: 0) + 1,
                    resetAtMs = nowMs
                )
                writeAtomic(statsAggFile, JsonCodec.dailyRecordsToJson(emptyList()).toString())
                writeAtomic(historyFile, JsonCodec.historyToJson(emptyList()).toString())
                writeAtomic(ledgerFile, JsonCodec.deltasToJson(emptyList()).toString())
                writeAtomic(remoteFile, JsonCodec.remoteTotalsToJson(emptyRemote).toString())
                runCatching { statsCacheFile.delete() }
                if (activeId != null) {
                    runCatching { groupFile(activeId, "stats_cache.json").delete() }
                    writeAtomic(groupFile(activeId, "history.json"), JsonCodec.historyToJson(emptyList()).toString())
                    writeAtomic(groupFile(activeId, "remote_cache.json"), JsonCodec.remoteTotalsToJson(emptyRemote).toString())
                }
                _state.value = cur.copy(
                    deltas = emptyList(),
                    localRecords = emptyList(),
                    history7Days = emptyList(),
                    cachedStatsReport = null,
                    remoteTotals = emptyRemote,
                    todayDayKey = today,
                    pendingDelta = null
                )
            } else {
                val nextRecords = cur.localRecords.filterNot { it.dayKey in fromDay..toDay }
                val nextHistory = cur.history7Days.filterNot { it.dayKey in fromDay..toDay }
                val nextDeltas = cur.deltas.filterNot { it.dayKey in fromDay..toDay }
                val nextRemote = if (today in fromDay..toDay) {
                    RemoteTotals(
                        dayKey = today,
                        resetVersion = (cur.remoteTotals?.resetVersion ?: 0) + 1,
                        resetAtMs = nowMs
                    )
                } else {
                    cur.remoteTotals
                }
                val nextCached = cur.cachedStatsReport?.let { prev ->
                    val remainingRecords = prev.records.filterNot { it.dayKey in fromDay..toDay }
                    val remainingDays = prev.daysList.map { d ->
                        if (d.dayKey in fromDay..toDay) d.copy(totalSeconds = 0, byCategory = emptyMap(), byDevice = emptyMap(), byPackage = emptyMap()) else d
                    }
                    if (remainingRecords.isEmpty()) null else prev.copy(
                        daysList = remainingDays,
                        records = remainingRecords,
                        totalSeconds = remainingRecords.sumOf { it.seconds },
                        earliestDayKey = remainingRecords.minOfOrNull { it.dayKey },
                        previousPeriod = null
                    )
                }

                writeAtomic(statsAggFile, JsonCodec.dailyRecordsToJson(nextRecords).toString())
                writeAtomic(historyFile, JsonCodec.historyToJson(nextHistory).toString())
                writeAtomic(ledgerFile, JsonCodec.deltasToJson(nextDeltas).toString())
                if (nextRemote != null) {
                    writeAtomic(remoteFile, JsonCodec.remoteTotalsToJson(nextRemote).toString())
                }
                if (nextCached != null) {
                    writeAtomic(statsCacheFile, JsonCodec.statsReportToJson(nextCached).toString())
                } else {
                    runCatching { statsCacheFile.delete() }
                }
                if (activeId != null) {
                    writeAtomic(groupFile(activeId, "history.json"), JsonCodec.historyToJson(nextHistory).toString())
                    if (nextRemote != null) {
                        writeAtomic(groupFile(activeId, "remote_cache.json"), JsonCodec.remoteTotalsToJson(nextRemote).toString())
                    }
                    if (nextCached != null) {
                        writeAtomic(groupFile(activeId, "stats_cache.json"), JsonCodec.statsReportToJson(nextCached).toString())
                    } else {
                        runCatching { groupFile(activeId, "stats_cache.json").delete() }
                    }
                }
                _state.value = cur.copy(
                    deltas = nextDeltas,
                    localRecords = nextRecords,
                    history7Days = nextHistory,
                    cachedStatsReport = nextCached,
                    remoteTotals = nextRemote,
                    todayDayKey = today,
                    pendingDelta = null
                )
            }
        }
    }

    fun saveCachedStats(report: StatsReport) {
        synchronized(lock) {
            val json = JsonCodec.statsReportToJson(report).toString()
            writeAtomic(statsCacheFile, json)
            groupRegistry.activeGroupId?.let { writeAtomic(groupFile(it, "stats_cache.json"), json) }
            _state.value = _state.value.copy(cachedStatsReport = report)
        }
    }

    fun saveHistory(history: List<HistoryDay>) {
        synchronized(lock) {
            val json = JsonCodec.historyToJson(history).toString()
            writeAtomic(historyFile, json)
            groupRegistry.activeGroupId?.let { writeAtomic(groupFile(it, "history.json"), json) }
            _state.value = _state.value.copy(history7Days = history)
        }
    }

    fun setDevices(devices: List<DeviceInfo>) {
        synchronized(lock) {
            groupRegistry.activeGroupId?.let {
                writeAtomic(groupFile(it, "devices_cache.json"), JsonCodec.devicesToJson(devices).toString())
            }
            _state.value = _state.value.copy(devices = devices)
        }
    }

    fun setSyncStatus(syncing: Boolean, lastSyncAtMs: Long? = null, error: String? = null) {
        synchronized(lock) {
            if (lastSyncAtMs != null && lastSyncAtMs > 0L) {
                prefs.edit().putLong(KEY_LAST_SYNC_MS, lastSyncAtMs).apply()
                val activeId = groupRegistry.activeGroupId
                if (activeId != null) {
                    val updated = groupRegistry.groups.map {
                        if (it.id == activeId) it.copy(lastSyncAtMs = lastSyncAtMs) else it
                    }
                    groupRegistry = groupRegistry.copy(groups = updated)
                    saveGroupRegistry()
                }
            }
            val cur = _state.value
            _state.value = cur.copy(
                syncStatus = SyncStatus(
                    configured = cur.isPaired,
                    lastSyncAtMs = lastSyncAtMs ?: cur.syncStatus.lastSyncAtMs,
                    syncing = syncing,
                    lastError = error
                ),
                managedGroups = groupSummaries()
            )
        }
    }

    fun setActiveForeground(packageName: String?, categoryName: String?) {
        val cur = _state.value
        if (cur.activePackageName == packageName && cur.activeCategoryName == categoryName) return
        updateSnapshot { it.copy(activePackageName = packageName, activeCategoryName = categoryName) }
    }

    fun refreshDayKey() {
        val today = currentRomeDayKey()
        if (_state.value.todayDayKey != today) {
            updateSnapshot { it.copy(todayDayKey = today) }
        }
    }

    fun shouldSendWarning(dayKey: String, categoryId: String): Boolean {
        val key = "$dayKey:$categoryId"
        val set = prefs.getStringSet(KEY_WARNED_SET, emptySet()) ?: emptySet()
        return !set.contains(key)
    }

    fun markWarningSent(dayKey: String, categoryId: String) {
        val current = prefs.getStringSet(KEY_WARNED_SET, emptySet()) ?: emptySet()
        val cleaned = current.filter { it.startsWith("$dayKey:") }.toMutableSet()
        cleaned.add("$dayKey:$categoryId")
        prefs.edit().putStringSet(KEY_WARNED_SET, cleaned).apply()
    }

    fun getLastConfigPushedAtMs(): Long = synchronized(lock) {
        groupRegistry.activeGroup?.lastConfigPushedAtMs ?: prefs.getLong(KEY_LAST_CONFIG_PUSH_MS, 0L)
    }

    fun setLastConfigPushedAtMs(ts: Long) {
        synchronized(lock) {
            prefs.edit().putLong(KEY_LAST_CONFIG_PUSH_MS, ts).apply()
            val activeId = groupRegistry.activeGroupId
            if (activeId != null) {
                val updated = groupRegistry.groups.map {
                    if (it.id == activeId) it.copy(lastConfigPushedAtMs = ts) else it
                }
                groupRegistry = groupRegistry.copy(groups = updated)
                saveGroupRegistry()
            }
        }
    }

    fun buildLocalHistory7Days(): List<HistoryDay> {
        val snap = _state.value
        if (snap.history7Days.isNotEmpty()) return snap.history7Days
        val today = LocalDate.now(ROME_ZONE)
        return (6 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong()).toString()
            val byCat = mutableMapOf<String, Int>()
            var total = 0
            for (d in snap.deltas) {
                if (d.dayKey == day) {
                    total += d.seconds
                    val catId = d.categoryId
                        ?: LimitEngine.findCategoryForPackage(snap.config, d.packageName)?.id
                        ?: StatsEngine.UNCATEGORIZED_CATEGORY_ID
                    byCat[catId] = (byCat[catId] ?: 0) + d.seconds
                }
            }
            if (day == snap.todayDayKey && snap.remoteTotals?.dayKey == day) {
                val remoteTotal = snap.remoteTotals.totalSeconds
                if (remoteTotal > total) total = remoteTotal
            }
            HistoryDay(dayKey = day, totalSeconds = total, byCategorySeconds = byCat)
        }
    }

    private fun updateSnapshot(transform: (StoreSnapshot) -> StoreSnapshot) {
        synchronized(lock) {
            _state.value = transform(_state.value)
        }
    }

    fun dismissSeedSuggestion(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        synchronized(lock) {
            val prev = prefs.getStringSet(KEY_DISMISSED_SEED_PACKAGES, emptySet()) ?: emptySet()
            if (pkg in prev) return
            val next = HashSet(prev)
            next.add(pkg)
            prefs.edit().putStringSet(KEY_DISMISSED_SEED_PACKAGES, next).apply()
            _state.value = _state.value.copy(dismissedSeedPackages = next.toSet())
        }
    }

    fun queryLaunchablePackageNames(): Set<String> = runCatching {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .filter { it.isNotBlank() && it != appContext.packageName }
            .toSet()
    }.getOrElse { emptySet() }

    fun queryLauncherPackageNames(): Set<String> = runCatching {
        val pm = appContext.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val result = mutableSetOf<String>()
        pm.queryIntentActivities(homeIntent, 0).forEach { ri ->
            val pkg = ri.activityInfo?.packageName
            if (!pkg.isNullOrBlank() && pkg != appContext.packageName && pkg != "android") {
                result.add(pkg)
            }
        }
        pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.let { pkg ->
            if (pkg.isNotBlank() && pkg != appContext.packageName && pkg != "android") {
                result.add(pkg)
            }
        }
        result.toSet()
    }.getOrElse { emptySet() }

    private fun loadConfigFromFile(
        file: File,
        deviceId: String,
        installedPackages: Set<String>
    ): FamilyConfig {
        val en = isEnglishLocale()
        return runCatching {
            if (!file.exists()) {
                return@runCatching SeedDefaults.defaultConfig(
                    nowMs = System.currentTimeMillis(),
                    deviceId = deviceId,
                    useEnglishNames = en,
                    installedPackages = installedPackages
                )
            }
            val parsed = JsonCodec.configFromJson(JSONObject(file.readText()))
            LimitSliderPolicy.migrateConfig(
                SeedDefaults.migrateLegacyFilmCategory(parsed, useEnglishNames = en)
            )
        }.getOrElse {
            SeedDefaults.defaultConfig(
                nowMs = System.currentTimeMillis(),
                deviceId = deviceId,
                useEnglishNames = en,
                installedPackages = installedPackages
            )
        }
    }

    private fun loadDeltas(): List<UsageDelta> = runCatching {
        if (!ledgerFile.exists()) return@runCatching emptyList()
        JsonCodec.deltasFromJson(JSONArray(ledgerFile.readText()))
    }.getOrElse { emptyList() }

    private fun loadRemoteTotalsFromFile(file: File): RemoteTotals? = runCatching {
        if (!file.exists()) return@runCatching null
        JsonCodec.remoteTotalsFromCacheJson(JSONObject(file.readText()))
    }.getOrNull()

    private fun loadHistoryFromFile(file: File): List<HistoryDay> = runCatching {
        if (!file.exists()) return@runCatching emptyList()
        JsonCodec.historyFromJson(JSONArray(file.readText()))
    }.getOrElse { emptyList() }

    private fun loadLocalRecords(): List<DailyUsageRecord> = runCatching {
        if (!statsAggFile.exists()) return@runCatching emptyList()
        JsonCodec.dailyRecordsFromJson(JSONArray(statsAggFile.readText()))
    }.getOrElse { emptyList() }

    private fun loadCachedStatsFromFile(file: File): StatsReport? = runCatching {
        if (!file.exists()) return@runCatching null
        JsonCodec.statsReportFromJson(JSONObject(file.readText()))
    }.getOrNull()

    private fun loadDevicesFromFile(file: File): List<DeviceInfo> = runCatching {
        if (!file.exists()) return@runCatching emptyList()
        JsonCodec.devicesFromServerJson(JSONArray(file.readText()))
    }.getOrElse { emptyList() }

    private fun pruneOldDeltas(deltas: List<UsageDelta>): List<UsageDelta> {
        val cutoff = LocalDate.now(ROME_ZONE).minusDays(10).toString()
        return deltas.filter { it.dayKey >= cutoff }
    }

    private fun writeAtomic(target: File, content: String) {
        val parent = target.parentFile ?: filesDir
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }

    companion object {
        val ROME_ZONE: ZoneId = ZoneId.of("Europe/Rome")

        private const val PREFS_NAME = "tempo_famiglia_prefs"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_DEVICE_ROLE = "device_role"
        private const val KEY_USAGE_MODE = "usage_mode"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_FAMILY_ID = "family_id"
        private const val KEY_FAMILY_CODE = "family_code"
        private const val KEY_ACCOUNT_EMAIL = "account_email"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_PIN_LOCKED_UNTIL_MS = "pin_locked_until_ms"
        private const val KEY_FIRST_RUN_DONE = "first_run_done"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LAST_CONFIG_PUSH_MS = "last_config_push_ms"
        private const val KEY_WARNED_SET = "warned_categories"
        private const val KEY_GHOST_SEED_MIGRATION_V1_DONE = "ghost_seed_migration_v1_done"
        private const val KEY_PERMANENT_HISTORY_MIGRATION_V1_DONE = "permanent_history_migration_v1_done"
        private const val KEY_DISMISSED_SEED_PACKAGES = "dismissed_seed_packages"

        fun currentRomeDayKey(nowMs: Long = System.currentTimeMillis()): String =
            StatsEngine.romeDayKeyForEpochMs(nowMs)

        fun currentRomeDayOfWeek(nowMs: Long = System.currentTimeMillis()): Int =
            Instant.ofEpochMilli(nowMs).atZone(ROME_ZONE).dayOfWeek.value

        fun currentRomeMinuteOfDay(nowMs: Long = System.currentTimeMillis()): Int {
            val zdt: ZonedDateTime = Instant.ofEpochMilli(nowMs).atZone(ROME_ZONE)
            return zdt.hour * 60 + zdt.minute
        }
    }
}

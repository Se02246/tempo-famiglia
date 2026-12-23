package it.mereu.tempofamiglia.data

import android.content.Context
import android.os.Build
import it.mereu.tempofamiglia.domain.DailyUsageRecord
import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.HistoryDay
import it.mereu.tempofamiglia.domain.LimitEngine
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
    val serverUrl: String,
    val familyId: String,
    val hasFamilyCode: Boolean = false,
    val isPaired: Boolean,
    val isFirstRunCompleted: Boolean,
    val syncStatus: SyncStatus,
    val todayDayKey: String,
    val activeCategoryName: String? = null,
    val activePackageName: String? = null
)

class LocalStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val filesDir = appContext.filesDir
    private val lock = Any()

    private val configFile = File(filesDir, "config.json")
    private val ledgerFile = File(filesDir, "ledger.json")
    private val remoteFile = File(filesDir, "remote_cache.json")
    private val historyFile = File(filesDir, "history.json")
    private val statsAggFile = File(filesDir, "stats_agg.json")
    private val statsCacheFile = File(filesDir, "stats_cache.json")

    private val _state: MutableStateFlow<StoreSnapshot>
    val state: StateFlow<StoreSnapshot>

    init {
        val deviceId = ensureDeviceId()
        val deviceName = ensureDeviceName()
        val config = loadConfig(deviceId)
        val deltas = pruneOldDeltas(loadDeltas())
        val remote = loadRemoteTotals()
        val history = loadHistory()
        val today = currentRomeDayKey()
        val localRecords = StatsEngine.pruneRecords(loadLocalRecords(), today)
        val cachedStats = loadCachedStats()
        val rawStoredUrl = prefs.getString(KEY_SERVER_URL, "") ?: ""
        val serverUrl = UrlPolicy.normalizeServerUrl(rawStoredUrl)
        if (serverUrl.isNotBlank() && serverUrl != rawStoredUrl) {
            prefs.edit().putString(KEY_SERVER_URL, serverUrl).apply()
        }
        val familyId = prefs.getString(KEY_FAMILY_ID, "") ?: ""
        val token = readAndMigrateToken()
        val hasFamilyCode = readAndMigrateFamilyCode().isNotBlank()

        _state = MutableStateFlow(
            StoreSnapshot(
                config = config,
                deltas = deltas,
                remoteTotals = remote,
                history7Days = history,
                localRecords = localRecords,
                cachedStatsReport = cachedStats,
                devices = emptyList(),
                deviceId = deviceId,
                deviceName = deviceName,
                serverUrl = serverUrl,
                familyId = familyId,
                hasFamilyCode = hasFamilyCode,
                isPaired = serverUrl.isNotBlank() && token.isNotBlank(),
                isFirstRunCompleted = prefs.getBoolean(KEY_FIRST_RUN_DONE, false),
                syncStatus = SyncStatus(
                    configured = serverUrl.isNotBlank() && token.isNotBlank(),
                    lastSyncAtMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
                ),
                todayDayKey = currentRomeDayKey()
            )
        )
        state = _state.asStateFlow()
    }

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
        readAndMigrateToken()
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
        readAndMigrateFamilyCode()
    }

    fun saveFamilyCode(code: String) {
        synchronized(lock) {
            val encrypted = if (code.isNotBlank()) TokenCrypto.encrypt(code) else ""
            if (encrypted.isNotBlank()) {
                prefs.edit().putString(KEY_FAMILY_CODE, encrypted).apply()
            } else {
                prefs.edit().remove(KEY_FAMILY_CODE).apply()
            }
            _state.value = _state.value.copy(hasFamilyCode = encrypted.isNotBlank())
        }
    }

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String) {
        require(PinCrypto.isValidPinFormat(pin)) { "Il PIN deve avere tra 4 e 6 cifre." }
        val hash = PinCrypto.hashPin(pin)
        synchronized(lock) {
            prefs.edit()
                .putString(KEY_PIN_HASH, hash)
                .putInt(KEY_PIN_FAILED_ATTEMPTS, 0)
                .putLong(KEY_PIN_LOCKED_UNTIL_MS, 0L)
                .apply()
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
            val paired = cleaned.isNotBlank() && readAndMigrateToken().isNotBlank()
            val cur = _state.value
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
        familyCode: String = ""
    ) {
        val cleanedUrl = UrlPolicy.normalizeServerUrl(serverUrl)
        require(cleanedUrl.isNotBlank()) { "Indirizzo server mancante." }
        synchronized(lock) {
            val encryptedToken = TokenCrypto.encrypt(deviceToken)
            val encryptedCode = if (familyCode.isNotBlank()) TokenCrypto.encrypt(familyCode) else ""
            val editor = prefs.edit()
                .putString(KEY_SERVER_URL, cleanedUrl)
                .putString(KEY_FAMILY_ID, familyId)
                .putString(KEY_DEVICE_ID, deviceId)
                .putString(KEY_DEVICE_TOKEN, encryptedToken)
                .remove(KEY_ACCOUNT_EMAIL)
            if (encryptedCode.isNotBlank()) {
                editor.putString(KEY_FAMILY_CODE, encryptedCode)
            }
            editor.apply()
            val cur = _state.value
            val hasCode = encryptedCode.isNotBlank() || readAndMigrateFamilyCode().isNotBlank()
            _state.value = cur.copy(
                serverUrl = cleanedUrl,
                familyId = familyId,
                deviceId = deviceId,
                hasFamilyCode = hasCode,
                isPaired = cleanedUrl.isNotBlank() && encryptedToken.isNotBlank(),
                syncStatus = cur.syncStatus.copy(configured = true, lastError = null)
            )
        }
    }

    fun clearPairing() {
        synchronized(lock) {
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

    fun saveConfig(config: FamilyConfig) {
        synchronized(lock) {
            writeAtomic(configFile, JsonCodec.configToJson(config).toString())
            _state.value = _state.value.copy(config = config)
        }
    }

    fun appendDelta(delta: UsageDelta) {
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
                todayDayKey = today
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
                writeAtomic(remoteFile, JsonCodec.remoteTotalsToJson(remoteTotals).toString())
                _state.value = cur.copy(
                    remoteTotals = remoteTotals,
                    deltas = filtered,
                    todayDayKey = currentRomeDayKey()
                )
                return
            }
            writeAtomic(remoteFile, JsonCodec.remoteTotalsToJson(remoteTotals).toString())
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
                remoteTotals = emptyRemote
            )
        }
    }

    fun saveCachedStats(report: StatsReport) {
        synchronized(lock) {
            writeAtomic(statsCacheFile, JsonCodec.statsReportToJson(report).toString())
            _state.value = _state.value.copy(cachedStatsReport = report)
        }
    }

    fun saveHistory(history: List<HistoryDay>) {
        synchronized(lock) {
            writeAtomic(historyFile, JsonCodec.historyToJson(history).toString())
            _state.value = _state.value.copy(history7Days = history)
        }
    }

    fun setDevices(devices: List<DeviceInfo>) {
        updateSnapshot { it.copy(devices = devices) }
    }

    fun setSyncStatus(syncing: Boolean, lastSyncAtMs: Long? = null, error: String? = null) {
        if (lastSyncAtMs != null && lastSyncAtMs > 0L) {
            prefs.edit().putLong(KEY_LAST_SYNC_MS, lastSyncAtMs).apply()
        }
        updateSnapshot {
            it.copy(
                syncStatus = SyncStatus(
                    configured = it.isPaired,
                    lastSyncAtMs = lastSyncAtMs ?: it.syncStatus.lastSyncAtMs,
                    syncing = syncing,
                    lastError = error
                )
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

    fun getLastConfigPushedAtMs(): Long = prefs.getLong(KEY_LAST_CONFIG_PUSH_MS, 0L)

    fun setLastConfigPushedAtMs(ts: Long) {
        prefs.edit().putLong(KEY_LAST_CONFIG_PUSH_MS, ts).apply()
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
                    val cat = LimitEngine.findCategoryForPackage(snap.config, d.packageName)
                    if (cat != null) byCat[cat.id] = (byCat[cat.id] ?: 0) + d.seconds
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

    private fun loadConfig(deviceId: String): FamilyConfig {
        return runCatching {
            if (!configFile.exists()) return@runCatching SeedDefaults.defaultConfig(System.currentTimeMillis(), deviceId)
            JsonCodec.configFromJson(JSONObject(configFile.readText()))
        }.getOrElse {
            SeedDefaults.defaultConfig(System.currentTimeMillis(), deviceId)
        }
    }

    private fun loadDeltas(): List<UsageDelta> = runCatching {
        if (!ledgerFile.exists()) return@runCatching emptyList()
        JsonCodec.deltasFromJson(JSONArray(ledgerFile.readText()))
    }.getOrElse { emptyList() }

    private fun loadRemoteTotals(): RemoteTotals? = runCatching {
        if (!remoteFile.exists()) return@runCatching null
        JsonCodec.remoteTotalsFromCacheJson(JSONObject(remoteFile.readText()))
    }.getOrNull()

    private fun loadHistory(): List<HistoryDay> = runCatching {
        if (!historyFile.exists()) return@runCatching emptyList()
        JsonCodec.historyFromJson(JSONArray(historyFile.readText()))
    }.getOrElse { emptyList() }

    private fun loadLocalRecords(): List<DailyUsageRecord> = runCatching {
        if (!statsAggFile.exists()) return@runCatching emptyList()
        JsonCodec.dailyRecordsFromJson(JSONArray(statsAggFile.readText()))
    }.getOrElse { emptyList() }

    private fun loadCachedStats(): StatsReport? = runCatching {
        if (!statsCacheFile.exists()) return@runCatching null
        JsonCodec.statsReportFromJson(JSONObject(statsCacheFile.readText()))
    }.getOrNull()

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

        fun currentRomeDayKey(nowMs: Long = System.currentTimeMillis()): String =
            Instant.ofEpochMilli(nowMs).atZone(ROME_ZONE).toLocalDate().toString()

        fun currentRomeDayOfWeek(nowMs: Long = System.currentTimeMillis()): Int =
            Instant.ofEpochMilli(nowMs).atZone(ROME_ZONE).dayOfWeek.value

        fun currentRomeMinuteOfDay(nowMs: Long = System.currentTimeMillis()): Int {
            val zdt: ZonedDateTime = Instant.ofEpochMilli(nowMs).atZone(ROME_ZONE)
            return zdt.hour * 60 + zdt.minute
        }
    }
}

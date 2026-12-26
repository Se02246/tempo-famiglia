package it.mereu.tempofamiglia.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class StatsPeriod(val days: Int?) {
    DAYS_7(7),
    DAYS_30(30),
    DAYS_90(90),
    ALL(null)
}

enum class ChartGranularity {
    DAY,
    WEEK,
    MONTH
}

enum class BreakdownBarReference {
    PERIOD_LIMIT,
    DEVICE_PERIOD_LIMIT,
    CATEGORY_SHARE,
    DEVICE_TOTAL_SHARE,
    UNLIMITED_NO_LIMIT
}

data class PeriodLimitSummary(
    val totalLimitSeconds: Int,
    val periodDays: Int,
    val uniformDailyLimitSeconds: Int?
)

data class BreakdownBarMetrics(
    val usedSeconds: Int,
    val referenceSeconds: Int?,
    val fraction: Float,
    val percent: Int?,
    val referenceType: BreakdownBarReference,
    val categorySharePercent: Int?,
    val periodDays: Int = 1,
    val uniformDailyLimitSeconds: Int? = null
)

data class PreviousPeriodStats(
    val fromKey: String,
    val toKey: String,
    val days: Int,
    val totalSeconds: Int,
    val byCategory: Map<String, Int> = emptyMap(),
    val byDevice: Map<String, Int> = emptyMap(),
    val byPackage: Map<String, Int> = emptyMap(),
    val dailyTotals: List<Int> = emptyList()
)

data class PeriodComparison(
    val currentTotalSeconds: Int,
    val previousTotalSeconds: Int,
    val deltaSeconds: Int,
    val deltaPercent: Int?,
    val previousFromKey: String = "",
    val previousToKey: String = ""
)

data class ChartBucketPoint(
    val index: Int,
    val startDayKey: String,
    val endDayKey: String,
    val totalSeconds: Int,
    val averageDailySeconds: Int,
    val previousTotalSeconds: Int?,
    val dayCount: Int,
    val granularity: ChartGranularity,
    val byCategory: Map<String, Int> = emptyMap(),
    val byDevice: Map<String, Int> = emptyMap(),
    val byPackage: Map<String, Int> = emptyMap()
)

data class DayStatsEntry(
    val dayKey: String,
    val totalSeconds: Int,
    val byCategory: Map<String, Int> = emptyMap(),
    val byDevice: Map<String, Int> = emptyMap(),
    val byPackage: Map<String, Int> = emptyMap()
)

data class CategoryStatsEntry(
    val categoryId: String,
    val name: String,
    val totalSeconds: Int,
    val byDay: Map<String, Int> = emptyMap(),
    val byDevice: Map<String, Int> = emptyMap(),
    val byPackage: Map<String, Int> = emptyMap()
)

data class DeviceStatsEntry(
    val deviceId: String,
    val deviceName: String,
    val totalSeconds: Int,
    val byDay: Map<String, Int> = emptyMap(),
    val byCategory: Map<String, Int> = emptyMap(),
    val byPackage: Map<String, Int> = emptyMap()
)

data class PackageStatsEntry(
    val packageName: String,
    val lastCategoryId: String?,
    val totalSeconds: Int,
    val byDay: Map<String, Int> = emptyMap(),
    val byDevice: Map<String, Int> = emptyMap()
)

data class StatsReport(
    val todayKey: String,
    val days: Int,
    val isLocalOnly: Boolean = false,
    val totalSeconds: Int = 0,
    val daysList: List<DayStatsEntry> = emptyList(),
    val byCategory: Map<String, CategoryStatsEntry> = emptyMap(),
    val byDevice: Map<String, DeviceStatsEntry> = emptyMap(),
    val byPackage: Map<String, PackageStatsEntry> = emptyMap(),
    val fromKey: String = "",
    val toKey: String = todayKey,
    val allTime: Boolean = false,
    val earliestDayKey: String? = null,
    val records: List<DailyUsageRecord> = emptyList(),
    val previousPeriod: PreviousPeriodStats? = null
)

object StatsEngine {
    val ROME_ZONE: ZoneId = ZoneId.of("Europe/Rome")
    val RETENTION_DAYS: Int? = null
    const val MAX_SPAN_DAYS = 3660
    const val UNCATEGORIZED_CATEGORY_ID = "__uncategorized__"
    const val DEFAULT_UNCATEGORIZED_NAME = "Senza categoria"
    private const val ESTIMATED_BYTES_PER_RECORD = 115L
    private val DAY_KEY_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun romeDayKeyForEpochMs(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ROME_ZONE).toLocalDate().toString()

    fun isValidDayKey(dayKey: String): Boolean =
        DAY_KEY_REGEX.matches(dayKey) && runCatching { LocalDate.parse(dayKey) }.isSuccess

    fun normalizeRecords(records: List<DailyUsageRecord>): List<DailyUsageRecord> {
        if (records.isEmpty()) return emptyList()
        val merged = linkedMapOf<String, DailyUsageRecord>()
        for (r in records) {
            if (r.seconds <= 0 || !isValidDayKey(r.dayKey)) continue
            val key = "${r.dayKey}|${r.deviceId}|${r.packageName}|${r.categoryId ?: "__none__"}"
            val prev = merged[key]
            if (prev == null) {
                merged[key] = r
            } else {
                merged[key] = prev.copy(seconds = prev.seconds + r.seconds)
            }
        }
        return merged.values.sortedWith(compareBy({ it.dayKey }, { it.deviceId }, { it.packageName }))
    }

    /**
     * Conservazione permanente: quando `retentionDays == null` (predefinito) nessun dato storico viene eliminato.
     * Il parametro opzionale `retentionDays` rimane disponibile per eventuali chiamate esplicite.
     */
    fun pruneRecords(
        records: List<DailyUsageRecord>,
        todayKey: String,
        retentionDays: Int? = RETENTION_DAYS
    ): List<DailyUsageRecord> {
        val valid = normalizeRecords(records)
        if (retentionDays == null) return valid
        val cutoff = runCatching {
            LocalDate.parse(todayKey).minusDays((retentionDays - 1).coerceAtLeast(0).toLong()).toString()
        }.getOrNull() ?: return valid
        return valid.filter { it.dayKey >= cutoff }
    }

    fun foldDeltaIntoRecords(
        records: List<DailyUsageRecord>,
        delta: UsageDelta,
        deviceId: String,
        resolvedCategoryId: String?,
        todayKey: String
    ): List<DailyUsageRecord> {
        if (delta.seconds <= 0 || !isValidDayKey(delta.dayKey)) return records
        val catId = delta.categoryId ?: resolvedCategoryId
        val mutable = records.toMutableList()
        val idx = mutable.indexOfFirst {
            it.dayKey == delta.dayKey &&
                it.deviceId == deviceId &&
                it.packageName == delta.packageName &&
                it.categoryId == catId
        }
        if (idx >= 0) {
            val prev = mutable[idx]
            mutable[idx] = prev.copy(seconds = prev.seconds + delta.seconds)
        } else {
            mutable.add(
                DailyUsageRecord(
                    dayKey = delta.dayKey,
                    deviceId = deviceId,
                    packageName = delta.packageName,
                    categoryId = catId,
                    seconds = delta.seconds
                )
            )
        }
        return normalizeRecords(mutable)
    }

    /**
     * Migra eventuali delta legacy non ancora presenti negli aggregati permanenti,
     * senza duplicare le coppie (dayKey, deviceId, packageName) già coperte.
     */
    fun migrateLegacyDataToRecords(
        existingRecords: List<DailyUsageRecord>,
        legacyDeltas: List<UsageDelta>,
        config: FamilyConfig,
        deviceId: String
    ): List<DailyUsageRecord> {
        val normalized = normalizeRecords(existingRecords)
        if (legacyDeltas.isEmpty()) return normalized
        val coveredKeys = normalized.map { "${it.dayKey}|${it.deviceId}|${it.packageName}" }.toSet()
        val additions = mutableListOf<DailyUsageRecord>()
        for (d in legacyDeltas) {
            if (d.seconds <= 0 || !isValidDayKey(d.dayKey)) continue
            val pairKey = "${d.dayKey}|$deviceId|${d.packageName}"
            if (pairKey in coveredKeys) continue
            val resolvedCat = d.categoryId ?: LimitEngine.findCategoryForPackage(config, d.packageName)?.id
            additions.add(
                DailyUsageRecord(
                    dayKey = d.dayKey,
                    deviceId = deviceId,
                    packageName = d.packageName,
                    categoryId = resolvedCat,
                    seconds = d.seconds
                )
            )
        }
        if (additions.isEmpty()) return normalized
        return normalizeRecords(normalized + additions)
    }

    fun dayKeysBetween(fromKey: String, toKey: String): List<String> {
        val from = runCatching { LocalDate.parse(fromKey) }.getOrNull() ?: return emptyList()
        val to = runCatching { LocalDate.parse(toKey) }.getOrNull() ?: return emptyList()
        if (from.isAfter(to)) return emptyList()
        val span = ChronoUnit.DAYS.between(from, to).coerceAtMost((MAX_SPAN_DAYS - 1).toLong()).toInt()
        return (0..span).map { offset -> from.plusDays(offset.toLong()).toString() }
    }

    fun lastDayKeys(todayKey: String, days: Int): List<String> {
        val clamped = days.coerceIn(1, MAX_SPAN_DAYS)
        val today = runCatching { LocalDate.parse(todayKey) }.getOrNull() ?: return listOf(todayKey)
        return ((clamped - 1) downTo 0).map { offset -> today.minusDays(offset.toLong()).toString() }
    }

    fun shiftDayKey(dayKey: String, deltaDays: Long): String {
        val d = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: return dayKey
        return d.plusDays(deltaDays).toString()
    }

    fun buildReportFromRecords(
        records: List<DailyUsageRecord>,
        config: FamilyConfig,
        deviceId: String,
        deviceName: String,
        todayKey: String,
        fromKey: String,
        toKey: String,
        allTime: Boolean,
        isLocalOnly: Boolean,
        deviceNames: Map<String, String> = emptyMap(),
        uncategorizedLabel: String = DEFAULT_UNCATEGORIZED_NAME
    ): StatsReport {
        val validRecords = normalizeRecords(records)
        val earliest = validRecords.minOfOrNull { it.dayKey }
        val resolvedFrom: String
        val resolvedTo: String
        val keys: List<String>

        if (allTime) {
            resolvedTo = todayKey
            resolvedFrom = if (earliest != null && earliest <= todayKey) earliest else todayKey
            val fromDate = runCatching { LocalDate.parse(resolvedFrom) }.getOrNull()
            val toDate = runCatching { LocalDate.parse(resolvedTo) }.getOrNull()
            val span = if (fromDate != null && toDate != null) {
                ChronoUnit.DAYS.between(fromDate, toDate) + 1
            } else 1L
            keys = if (span <= MAX_SPAN_DAYS) {
                dayKeysBetween(resolvedFrom, resolvedTo)
            } else {
                (validRecords.map { it.dayKey } + todayKey).distinct().sorted()
            }
        } else {
            resolvedFrom = fromKey.ifBlank { todayKey }
            resolvedTo = toKey.ifBlank { todayKey }
            keys = dayKeysBetween(resolvedFrom, resolvedTo).ifEmpty { listOf(todayKey) }
        }

        val keySet = keys.toSet()
        val catNameMap = config.categories.associate { it.id to it.name }
        val dayTotals = keys.associateWith { MutableDayAgg(it) }
        val byCat = mutableMapOf<String, MutableCategoryAgg>()
        val byDev = mutableMapOf<String, MutableDeviceAgg>()
        val byPkg = mutableMapOf<String, MutablePackageAgg>()
        val rangeRecords = mutableListOf<DailyUsageRecord>()
        var total = 0

        for (r in validRecords) {
            if (r.dayKey !in keySet) continue
            val dAgg = dayTotals[r.dayKey] ?: continue
            rangeRecords.add(r)
            total += r.seconds
            dAgg.total += r.seconds
            dAgg.byDevice[r.deviceId] = (dAgg.byDevice[r.deviceId] ?: 0) + r.seconds
            dAgg.byPackage[r.packageName] = (dAgg.byPackage[r.packageName] ?: 0) + r.seconds

            val devAgg = byDev.getOrPut(r.deviceId) {
                val resolvedName = deviceNames[r.deviceId]
                    ?: if (r.deviceId == deviceId) deviceName else r.deviceId
                MutableDeviceAgg(r.deviceId, resolvedName)
            }
            devAgg.total += r.seconds
            devAgg.byDay[r.dayKey] = (devAgg.byDay[r.dayKey] ?: 0) + r.seconds
            devAgg.byPackage[r.packageName] = (devAgg.byPackage[r.packageName] ?: 0) + r.seconds

            val pkgAgg = byPkg.getOrPut(r.packageName) { MutablePackageAgg(r.packageName, r.categoryId) }
            pkgAgg.total += r.seconds
            pkgAgg.lastCatId = r.categoryId
            pkgAgg.byDay[r.dayKey] = (pkgAgg.byDay[r.dayKey] ?: 0) + r.seconds
            pkgAgg.byDevice[r.deviceId] = (pkgAgg.byDevice[r.deviceId] ?: 0) + r.seconds

            val effectiveCatId = r.categoryId ?: UNCATEGORIZED_CATEGORY_ID
            val effectiveCatName = if (r.categoryId != null) {
                catNameMap[r.categoryId] ?: r.categoryId
            } else {
                uncategorizedLabel
            }
            dAgg.byCategory[effectiveCatId] = (dAgg.byCategory[effectiveCatId] ?: 0) + r.seconds
            devAgg.byCategory[effectiveCatId] = (devAgg.byCategory[effectiveCatId] ?: 0) + r.seconds
            val catAgg = byCat.getOrPut(effectiveCatId) {
                MutableCategoryAgg(effectiveCatId, effectiveCatName)
            }
            catAgg.total += r.seconds
            catAgg.byDay[r.dayKey] = (catAgg.byDay[r.dayKey] ?: 0) + r.seconds
            catAgg.byDevice[r.deviceId] = (catAgg.byDevice[r.deviceId] ?: 0) + r.seconds
            catAgg.byPackage[r.packageName] = (catAgg.byPackage[r.packageName] ?: 0) + r.seconds
        }

        val previousPeriod = if (!allTime && keys.isNotEmpty()) {
            val count = keys.size
            val prevTo = shiftDayKey(keys.first(), -1L)
            val prevFrom = shiftDayKey(keys.first(), -count.toLong())
            val prevKeys = dayKeysBetween(prevFrom, prevTo)
            val prevKeyIndex = prevKeys.withIndex().associate { it.value to it.index }
            val prevDaily = IntArray(prevKeys.size)
            val prevByCat = mutableMapOf<String, Int>()
            val prevByDev = mutableMapOf<String, Int>()
            val prevByPkg = mutableMapOf<String, Int>()
            var prevTotal = 0
            for (r in validRecords) {
                val idx = prevKeyIndex[r.dayKey] ?: continue
                prevDaily[idx] += r.seconds
                prevTotal += r.seconds
                prevByDev[r.deviceId] = (prevByDev[r.deviceId] ?: 0) + r.seconds
                prevByPkg[r.packageName] = (prevByPkg[r.packageName] ?: 0) + r.seconds
                val effectiveCatId = r.categoryId ?: UNCATEGORIZED_CATEGORY_ID
                prevByCat[effectiveCatId] = (prevByCat[effectiveCatId] ?: 0) + r.seconds
            }
            PreviousPeriodStats(
                fromKey = prevFrom,
                toKey = prevTo,
                days = prevKeys.size,
                totalSeconds = prevTotal,
                byCategory = prevByCat,
                byDevice = prevByDev,
                byPackage = prevByPkg,
                dailyTotals = prevDaily.toList()
            )
        } else {
            null
        }

        return StatsReport(
            todayKey = todayKey,
            days = keys.size,
            isLocalOnly = isLocalOnly,
            totalSeconds = total,
            daysList = keys.map { k ->
                val a = dayTotals[k]!!
                DayStatsEntry(k, a.total, a.byCategory, a.byDevice, a.byPackage)
            },
            byCategory = byCat.mapValues { (cid, a) ->
                CategoryStatsEntry(cid, a.name, a.total, a.byDay, a.byDevice, a.byPackage)
            },
            byDevice = byDev.mapValues { (did, a) ->
                DeviceStatsEntry(did, a.name, a.total, a.byDay, a.byCategory, a.byPackage)
            },
            byPackage = byPkg.mapValues { (pkg, a) ->
                PackageStatsEntry(pkg, a.lastCatId, a.total, a.byDay, a.byDevice)
            },
            fromKey = keys.firstOrNull() ?: resolvedFrom,
            toKey = keys.lastOrNull() ?: resolvedTo,
            allTime = allTime,
            earliestDayKey = earliest,
            records = rangeRecords,
            previousPeriod = previousPeriod
        )
    }

    fun sliceReport(report: StatsReport, period: StatsPeriod): StatsReport {
        val days = period.days
        return if (days == null) {
            sliceReportAllTime(report)
        } else {
            sliceReport(report, days)
        }
    }

    private fun sliceReportAllTime(report: StatsReport): StatsReport {
        if (report.records.isNotEmpty()) {
            val devNames = report.byDevice.mapValues { it.value.deviceName }
            val dummyCats = report.byCategory.values
                .filter { it.categoryId != UNCATEGORIZED_CATEGORY_ID }
                .map { CategoryRule(id = it.categoryId, name = it.name) }
            val cfg = FamilyConfig(categories = dummyCats)
            return buildReportFromRecords(
                records = report.records,
                config = cfg,
                deviceId = "",
                deviceName = "",
                todayKey = report.todayKey,
                fromKey = "",
                toKey = report.todayKey,
                allTime = true,
                isLocalOnly = report.isLocalOnly,
                deviceNames = devNames,
                uncategorizedLabel = report.byCategory[UNCATEGORIZED_CATEGORY_ID]?.name ?: DEFAULT_UNCATEGORIZED_NAME
            )
        }
        return report.copy(allTime = true, previousPeriod = null)
    }

    fun sliceReportByDateRange(report: StatsReport, fromKey: String, toKey: String): StatsReport {
        if (!isValidDayKey(fromKey) || !isValidDayKey(toKey) || fromKey > toKey) {
            return report
        }
        if (report.records.isNotEmpty()) {
            val devNames = report.byDevice.mapValues { it.value.deviceName }
            val dummyCats = report.byCategory.values
                .filter { it.categoryId != UNCATEGORIZED_CATEGORY_ID }
                .map { CategoryRule(id = it.categoryId, name = it.name) }
            val cfg = FamilyConfig(categories = dummyCats)
            return buildReportFromRecords(
                records = report.records,
                config = cfg,
                deviceId = "",
                deviceName = "",
                todayKey = report.todayKey,
                fromKey = fromKey,
                toKey = toKey,
                allTime = false,
                isLocalOnly = report.isLocalOnly,
                deviceNames = devNames,
                uncategorizedLabel = report.byCategory[UNCATEGORIZED_CATEGORY_ID]?.name ?: DEFAULT_UNCATEGORIZED_NAME
            )
        }
        val keys = dayKeysBetween(fromKey, toKey)
        val keySet = keys.toSet()
        val existingByDay = report.daysList.associateBy { it.dayKey }
        val filteredDays = keys.map { k -> existingByDay[k] ?: DayStatsEntry(k, 0) }
        val prevTo = shiftDayKey(fromKey, -1L)
        val prevFrom = shiftDayKey(fromKey, -keys.size.toLong())
        val prevKeys = dayKeysBetween(prevFrom, prevTo)
        val hasAnyPrev = prevKeys.any { it in existingByDay }
        val prevStats = if (hasAnyPrev) {
            val prevDaily = prevKeys.map { existingByDay[it]?.totalSeconds ?: 0 }
            val prevByCat = mutableMapOf<String, Int>()
            val prevByDev = mutableMapOf<String, Int>()
            val prevByPkg = mutableMapOf<String, Int>()
            prevKeys.forEach { pk ->
                val e = existingByDay[pk] ?: return@forEach
                e.byCategory.forEach { (k, v) -> prevByCat[k] = (prevByCat[k] ?: 0) + v }
                e.byDevice.forEach { (k, v) -> prevByDev[k] = (prevByDev[k] ?: 0) + v }
                e.byPackage.forEach { (k, v) -> prevByPkg[k] = (prevByPkg[k] ?: 0) + v }
            }
            PreviousPeriodStats(
                fromKey = prevFrom,
                toKey = prevTo,
                days = prevKeys.size,
                totalSeconds = prevDaily.sum(),
                byCategory = prevByCat,
                byDevice = prevByDev,
                byPackage = prevByPkg,
                dailyTotals = prevDaily
            )
        } else {
            null
        }
        return aggregateDaysList(report, filteredDays, keySet, fromKey, toKey, allTime = false, previousPeriod = prevStats)
    }

    fun sliceReport(report: StatsReport, days: Int): StatsReport {
        val clamped = days.coerceIn(1, MAX_SPAN_DAYS)
        val targetKeys = lastDayKeys(report.todayKey, clamped)
        val fromKey = targetKeys.firstOrNull() ?: report.todayKey
        val toKey = targetKeys.lastOrNull() ?: report.todayKey
        if (report.records.isNotEmpty()) {
            val devNames = report.byDevice.mapValues { it.value.deviceName }
            val dummyCats = report.byCategory.values
                .filter { it.categoryId != UNCATEGORIZED_CATEGORY_ID }
                .map { CategoryRule(id = it.categoryId, name = it.name) }
            val cfg = FamilyConfig(categories = dummyCats)
            return buildReportFromRecords(
                records = report.records,
                config = cfg,
                deviceId = "",
                deviceName = "",
                todayKey = report.todayKey,
                fromKey = fromKey,
                toKey = toKey,
                allTime = false,
                isLocalOnly = report.isLocalOnly,
                deviceNames = devNames,
                uncategorizedLabel = report.byCategory[UNCATEGORIZED_CATEGORY_ID]?.name ?: DEFAULT_UNCATEGORIZED_NAME
            )
        }
        val keySet = targetKeys.toSet()
        val existingByDay = report.daysList.associateBy { it.dayKey }
        val filteredDays = targetKeys.map { k -> existingByDay[k] ?: DayStatsEntry(k, 0) }
        val prevTo = shiftDayKey(fromKey, -1L)
        val prevFrom = shiftDayKey(fromKey, -targetKeys.size.toLong())
        val prevKeys = dayKeysBetween(prevFrom, prevTo)
        val prevStats = if (prevKeys.any { it in existingByDay }) {
            val prevDaily = prevKeys.map { existingByDay[it]?.totalSeconds ?: 0 }
            val prevByCat = mutableMapOf<String, Int>()
            val prevByDev = mutableMapOf<String, Int>()
            val prevByPkg = mutableMapOf<String, Int>()
            prevKeys.forEach { pk ->
                val e = existingByDay[pk] ?: return@forEach
                e.byCategory.forEach { (k, v) -> prevByCat[k] = (prevByCat[k] ?: 0) + v }
                e.byDevice.forEach { (k, v) -> prevByDev[k] = (prevByDev[k] ?: 0) + v }
                e.byPackage.forEach { (k, v) -> prevByPkg[k] = (prevByPkg[k] ?: 0) + v }
            }
            PreviousPeriodStats(
                fromKey = prevFrom,
                toKey = prevTo,
                days = prevKeys.size,
                totalSeconds = prevDaily.sum(),
                byCategory = prevByCat,
                byDevice = prevByDev,
                byPackage = prevByPkg,
                dailyTotals = prevDaily
            )
        } else if (report.days == clamped && !report.allTime) {
            report.previousPeriod
        } else {
            null
        }
        return aggregateDaysList(report, filteredDays, keySet, fromKey, toKey, allTime = false, previousPeriod = prevStats)
    }

    private fun aggregateDaysList(
        report: StatsReport,
        filteredDays: List<DayStatsEntry>,
        keySet: Set<String>,
        fromKey: String,
        toKey: String,
        allTime: Boolean,
        previousPeriod: PreviousPeriodStats?
    ): StatsReport {
        var total = 0
        val byCat = mutableMapOf<String, MutableCategoryAgg>()
        val byDev = mutableMapOf<String, MutableDeviceAgg>()
        val byPkg = mutableMapOf<String, MutablePackageAgg>()

        val normalizedDays = mutableListOf<DayStatsEntry>()
        for (d in filteredDays) {
            total += d.totalSeconds
            val dayByCat = d.byCategory.toMutableMap()
            val catSum = dayByCat.values.sum()
            if (d.totalSeconds > catSum && !dayByCat.containsKey(UNCATEGORIZED_CATEGORY_ID)) {
                dayByCat[UNCATEGORIZED_CATEGORY_ID] = d.totalSeconds - catSum
            }
            normalizedDays.add(d.copy(byCategory = dayByCat))
            dayByCat.forEach { (k, v) ->
                val src = report.byCategory[k]
                val fallbackName = if (k == UNCATEGORIZED_CATEGORY_ID) DEFAULT_UNCATEGORIZED_NAME else k
                val agg = byCat.getOrPut(k) { MutableCategoryAgg(k, src?.name ?: fallbackName) }
                agg.total += v
                agg.byDay[d.dayKey] = (agg.byDay[d.dayKey] ?: 0) + v
            }
            d.byDevice.forEach { (k, v) ->
                val src = report.byDevice[k]
                val agg = byDev.getOrPut(k) { MutableDeviceAgg(k, src?.deviceName ?: k) }
                agg.total += v
                agg.byDay[d.dayKey] = (agg.byDay[d.dayKey] ?: 0) + v
            }
            d.byPackage.forEach { (k, v) ->
                val src = report.byPackage[k]
                val agg = byPkg.getOrPut(k) { MutablePackageAgg(k, src?.lastCategoryId) }
                agg.total += v
                agg.byDay[d.dayKey] = (agg.byDay[d.dayKey] ?: 0) + v
            }
        }
        return StatsReport(
            todayKey = report.todayKey,
            days = normalizedDays.size,
            isLocalOnly = report.isLocalOnly,
            totalSeconds = total,
            daysList = normalizedDays,
            byCategory = byCat.mapValues { (cid, agg) ->
                val orig = report.byCategory[cid]
                CategoryStatsEntry(cid, agg.name, agg.total, agg.byDay, orig?.byDevice ?: emptyMap(), orig?.byPackage ?: emptyMap())
            },
            byDevice = byDev.mapValues { (did, agg) ->
                val orig = report.byDevice[did]
                DeviceStatsEntry(did, agg.name, agg.total, agg.byDay, orig?.byCategory ?: emptyMap(), orig?.byPackage ?: emptyMap())
            },
            byPackage = byPkg.mapValues { (pkg, agg) ->
                val orig = report.byPackage[pkg]
                PackageStatsEntry(pkg, agg.lastCatId, agg.total, agg.byDay, orig?.byDevice ?: emptyMap())
            },
            fromKey = fromKey,
            toKey = toKey,
            allTime = allTime,
            earliestDayKey = report.earliestDayKey,
            records = report.records.filter { it.dayKey in keySet },
            previousPeriod = previousPeriod
        )
    }

    fun filterReport(
        report: StatsReport,
        categoryId: String? = null,
        deviceId: String? = null
    ): StatsReport {
        if (categoryId == null && deviceId == null) return report
        if (report.records.isNotEmpty()) {
            val filteredRecords = report.records.filter { r ->
                (categoryId == null || (r.categoryId ?: UNCATEGORIZED_CATEGORY_ID) == categoryId) &&
                    (deviceId == null || r.deviceId == deviceId)
            }
            val devNames = report.byDevice.mapValues { it.value.deviceName }
            val dummyCats = report.byCategory.values
                .filter { it.categoryId != UNCATEGORIZED_CATEGORY_ID }
                .map { CategoryRule(id = it.categoryId, name = it.name) }
            val cfg = FamilyConfig(categories = dummyCats)
            val rebuilt = buildReportFromRecords(
                records = filteredRecords,
                config = cfg,
                deviceId = "",
                deviceName = "",
                todayKey = report.todayKey,
                fromKey = report.fromKey.ifBlank { report.todayKey },
                toKey = report.toKey.ifBlank { report.todayKey },
                allTime = report.allTime,
                isLocalOnly = report.isLocalOnly,
                deviceNames = devNames,
                uncategorizedLabel = report.byCategory[UNCATEGORIZED_CATEGORY_ID]?.name ?: DEFAULT_UNCATEGORIZED_NAME
            )
            return rebuilt.copy(earliestDayKey = report.earliestDayKey)
        }
        val filteredDays = report.daysList.map { d ->
            val secs = when {
                categoryId != null && deviceId == null -> d.byCategory[categoryId] ?: 0
                deviceId != null && categoryId == null -> d.byDevice[deviceId] ?: 0
                else -> minOf(d.byCategory[categoryId] ?: 0, d.byDevice[deviceId] ?: 0)
            }
            DayStatsEntry(
                dayKey = d.dayKey,
                totalSeconds = secs,
                byCategory = if (categoryId != null) d.byCategory.filterKeys { it == categoryId } else d.byCategory,
                byDevice = when {
                    deviceId != null -> d.byDevice.filterKeys { it == deviceId }
                    categoryId != null -> if (secs > 0 && d.byDevice.size == 1) mapOf(d.byDevice.keys.first() to secs) else emptyMap()
                    else -> d.byDevice
                },
                byPackage = d.byPackage
            )
        }
        return aggregateDaysList(
            report = report,
            filteredDays = filteredDays,
            keySet = filteredDays.map { it.dayKey }.toSet(),
            fromKey = report.fromKey,
            toKey = report.toKey,
            allTime = report.allTime,
            previousPeriod = null
        )
    }

    fun mergeCachedReportWithLiveUsage(
        cached: StatsReport,
        todayKey: String,
        unsyncedLocalDeltas: List<UsageDelta>,
        config: FamilyConfig,
        localDeviceId: String,
        localDeviceName: String,
        remoteTotals: RemoteTotals? = null,
        deviceNames: Map<String, String> = emptyMap(),
        uncategorizedLabel: String = DEFAULT_UNCATEGORIZED_NAME
    ): StatsReport {
        val effectiveToday = if (isValidDayKey(todayKey)) todayKey else cached.todayKey
        val allDeviceNames = buildMap {
            cached.byDevice.forEach { (id, d) -> put(id, d.deviceName) }
            putAll(deviceNames)
            if (localDeviceId.isNotBlank()) put(localDeviceId, localDeviceName)
        }
        val activeDeltas = unsyncedLocalDeltas.filter { !it.synced && it.seconds > 0 && isValidDayKey(it.dayKey) }
        val hasRemoteToday = remoteTotals != null &&
            remoteTotals.dayKey == effectiveToday &&
            remoteTotals.byDevicePackageSeconds.isNotEmpty()

        if (cached.records.isNotEmpty() || cached.totalSeconds == 0) {
            var mergedRecords = normalizeRecords(cached.records)
            if (hasRemoteToday) {
                val existingTodayByDevPkg = mutableMapOf<String, Int>()
                for (r in mergedRecords) {
                    if (r.dayKey == effectiveToday) {
                        val k = "${r.deviceId}|${r.packageName}"
                        existingTodayByDevPkg[k] = (existingTodayByDevPkg[k] ?: 0) + r.seconds
                    }
                }
                val additions = mutableListOf<DailyUsageRecord>()
                for ((devId, pkgMap) in remoteTotals!!.byDevicePackageSeconds) {
                    for ((pkg, remoteSecs) in pkgMap) {
                        if (remoteSecs <= 0) continue
                        val existingSecs = existingTodayByDevPkg["$devId|$pkg"] ?: 0
                        if (remoteSecs > existingSecs) {
                            additions.add(
                                DailyUsageRecord(
                                    dayKey = effectiveToday,
                                    deviceId = devId,
                                    packageName = pkg,
                                    categoryId = LimitEngine.findCategoryForPackage(config, pkg)?.id,
                                    seconds = remoteSecs - existingSecs
                                )
                            )
                        }
                    }
                }
                if (additions.isNotEmpty()) {
                    mergedRecords = normalizeRecords(mergedRecords + additions)
                }
            }
            for (d in activeDeltas) {
                val resolvedCat = d.categoryId ?: LimitEngine.findCategoryForPackage(config, d.packageName)?.id
                mergedRecords = foldDeltaIntoRecords(mergedRecords, d, localDeviceId, resolvedCat, effectiveToday)
            }
            return buildReportFromRecords(
                records = mergedRecords,
                config = config,
                deviceId = localDeviceId,
                deviceName = localDeviceName,
                todayKey = effectiveToday,
                fromKey = "",
                toKey = effectiveToday,
                allTime = true,
                isLocalOnly = cached.isLocalOnly,
                deviceNames = allDeviceNames,
                uncategorizedLabel = uncategorizedLabel
            )
        }

        // Legacy fallback when cached report has no granular records
        val dayMap = linkedMapOf<String, DayStatsEntry>()
        cached.daysList.forEach { dayMap[it.dayKey] = it }
        if (cached.toKey.isNotBlank() && isValidDayKey(cached.toKey) && effectiveToday > cached.toKey) {
            dayKeysBetween(shiftDayKey(cached.toKey, 1L), effectiveToday).forEach { k ->
                dayMap.putIfAbsent(k, DayStatsEntry(k, 0))
            }
        }
        for (d in activeDeltas) {
            val prev = dayMap[d.dayKey] ?: DayStatsEntry(d.dayKey, 0)
            val catId = d.categoryId
                ?: LimitEngine.findCategoryForPackage(config, d.packageName)?.id
                ?: UNCATEGORIZED_CATEGORY_ID
            val nextByCat = prev.byCategory.toMutableMap()
            nextByCat[catId] = (nextByCat[catId] ?: 0) + d.seconds
            val nextByDev = prev.byDevice.toMutableMap()
            nextByDev[localDeviceId] = (nextByDev[localDeviceId] ?: 0) + d.seconds
            val nextByPkg = prev.byPackage.toMutableMap()
            nextByPkg[d.packageName] = (nextByPkg[d.packageName] ?: 0) + d.seconds
            dayMap[d.dayKey] = prev.copy(
                totalSeconds = prev.totalSeconds + d.seconds,
                byCategory = nextByCat,
                byDevice = nextByDev,
                byPackage = nextByPkg
            )
        }
        val sortedDays = dayMap.values.sortedBy { it.dayKey }
        val fromKey = sortedDays.firstOrNull()?.dayKey ?: effectiveToday
        val toKey = sortedDays.lastOrNull()?.dayKey ?: effectiveToday
        val baseWithNames = cached.copy(
            todayKey = effectiveToday,
            byCategory = cached.byCategory.toMutableMap().apply {
                config.categories.forEach { c ->
                    putIfAbsent(c.id, CategoryStatsEntry(c.id, c.name, 0))
                }
            },
            byDevice = cached.byDevice.toMutableMap().apply {
                allDeviceNames.forEach { (id, name) ->
                    putIfAbsent(id, DeviceStatsEntry(id, name, 0))
                }
            }
        )
        return aggregateDaysList(
            report = baseWithNames,
            filteredDays = sortedDays,
            keySet = sortedDays.map { it.dayKey }.toSet(),
            fromKey = fromKey,
            toKey = toKey,
            allTime = cached.allTime,
            previousPeriod = null
        )
    }

    fun buildLocalStatsReport(
        records: List<DailyUsageRecord>,
        unsyncedDeltas: List<UsageDelta>,
        config: FamilyConfig,
        deviceId: String,
        deviceName: String,
        todayKey: String,
        days: Int = 30
    ): StatsReport {
        val merged = migrateLegacyDataToRecords(records, unsyncedDeltas, config, deviceId)
        val keys = lastDayKeys(todayKey, days)
        return buildReportFromRecords(
            records = merged,
            config = config,
            deviceId = deviceId,
            deviceName = deviceName,
            todayKey = todayKey,
            fromKey = keys.firstOrNull() ?: todayKey,
            toKey = keys.lastOrNull() ?: todayKey,
            allTime = false,
            isLocalOnly = true
        )
    }

    fun buildLocalStatsReport(
        records: List<DailyUsageRecord>,
        unsyncedDeltas: List<UsageDelta>,
        config: FamilyConfig,
        deviceId: String,
        deviceName: String,
        todayKey: String,
        period: StatsPeriod
    ): StatsReport {
        val merged = migrateLegacyDataToRecords(records, unsyncedDeltas, config, deviceId)
        val days = period.days
        return if (days == null) {
            buildReportFromRecords(
                records = merged,
                config = config,
                deviceId = deviceId,
                deviceName = deviceName,
                todayKey = todayKey,
                fromKey = "",
                toKey = todayKey,
                allTime = true,
                isLocalOnly = true
            )
        } else {
            val keys = lastDayKeys(todayKey, days)
            buildReportFromRecords(
                records = merged,
                config = config,
                deviceId = deviceId,
                deviceName = deviceName,
                todayKey = todayKey,
                fromKey = keys.firstOrNull() ?: todayKey,
                toKey = keys.lastOrNull() ?: todayKey,
                allTime = false,
                isLocalOnly = true
            )
        }
    }

    fun buildLocalStatsReportForRange(
        records: List<DailyUsageRecord>,
        unsyncedDeltas: List<UsageDelta>,
        config: FamilyConfig,
        deviceId: String,
        deviceName: String,
        todayKey: String,
        fromKey: String,
        toKey: String
    ): StatsReport {
        val merged = migrateLegacyDataToRecords(records, unsyncedDeltas, config, deviceId)
        return buildReportFromRecords(
            records = merged,
            config = config,
            deviceId = deviceId,
            deviceName = deviceName,
            todayKey = todayKey,
            fromKey = fromKey,
            toKey = toKey,
            allTime = false,
            isLocalOnly = true
        )
    }

    fun computeComparison(
        currentSeconds: Int,
        previousSeconds: Int,
        previousFromKey: String = "",
        previousToKey: String = ""
    ): PeriodComparison {
        val delta = currentSeconds - previousSeconds
        val percent = if (previousSeconds > 0) {
            ((delta.toDouble() * 100.0) / previousSeconds.toDouble()).roundToInt()
        } else {
            null
        }
        return PeriodComparison(
            currentTotalSeconds = currentSeconds,
            previousTotalSeconds = previousSeconds,
            deltaSeconds = delta,
            deltaPercent = percent,
            previousFromKey = previousFromKey,
            previousToKey = previousToKey
        )
    }

    fun niceYAxisMaxSeconds(maxSeconds: Int): Int {
        val safe = maxSeconds.coerceAtLeast(0)
        if (safe == 0) return 600
        val presets = intArrayOf(
            120, 240, 360, 600, 1200, 1800, 3600, 7200, 10800, 14400, 21600, 28800, 43200, 57600, 86400
        )
        for (p in presets) {
            if (safe <= p) return p
        }
        val step = 14400
        return ceil(safe.toDouble() / step.toDouble()).toInt() * step
    }

    fun barHeightFraction(valueSeconds: Int, yAxisMaxSeconds: Int): Float {
        if (valueSeconds <= 0 || yAxisMaxSeconds <= 0) return 0f
        return (valueSeconds.toFloat() / yAxisMaxSeconds.toFloat()).coerceIn(0f, 1f)
    }

    fun formatChartDayLabel(
        dayKey: String,
        todayKey: String,
        todayLabel: String = "Oggi",
        yesterdayLabel: String = "Ieri"
    ): String {
        val today = runCatching { LocalDate.parse(todayKey) }.getOrNull() ?: return dayKey
        val d = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: return dayKey
        return when (d) {
            today -> todayLabel
            today.minusDays(1) -> if (yesterdayLabel.length <= 5) yesterdayLabel else "%02d/%02d".format(d.dayOfMonth, d.monthValue)
            else -> "%02d/%02d".format(d.dayOfMonth, d.monthValue)
        }
    }

    fun buildCategoryChartPoints(report: StatsReport, categoryId: String): List<ChartBucketPoint> {
        val hasRecords = report.records.isNotEmpty()
        val dayByDevice = mutableMapOf<String, MutableMap<String, Int>>()
        val dayByPackage = mutableMapOf<String, MutableMap<String, Int>>()
        if (hasRecords) {
            for (r in report.records) {
                val effCat = r.categoryId ?: UNCATEGORIZED_CATEGORY_ID
                if (effCat != categoryId || r.seconds <= 0) continue
                val dMap = dayByDevice.getOrPut(r.dayKey) { mutableMapOf() }
                dMap[r.deviceId] = (dMap[r.deviceId] ?: 0) + r.seconds
                val pMap = dayByPackage.getOrPut(r.dayKey) { mutableMapOf() }
                pMap[r.packageName] = (pMap[r.packageName] ?: 0) + r.seconds
            }
        }
        val singleCatDeviceId = report.byCategory[categoryId]?.byDevice?.keys?.singleOrNull()
        return buildChartPoints(
            daysList = report.daysList,
            valueSelector = { d -> d.byCategory[categoryId] ?: 0 },
            categorySelector = { d ->
                val v = d.byCategory[categoryId] ?: 0
                if (v > 0) mapOf(categoryId to v) else emptyMap()
            },
            deviceSelector = { d ->
                val v = d.byCategory[categoryId] ?: 0
                when {
                    v <= 0 -> emptyMap()
                    hasRecords -> dayByDevice[d.dayKey] ?: emptyMap()
                    singleCatDeviceId != null -> mapOf(singleCatDeviceId to v)
                    d.byDevice.size == 1 -> mapOf(d.byDevice.keys.first() to v)
                    else -> emptyMap()
                }
            },
            packageSelector = { d ->
                val v = d.byCategory[categoryId] ?: 0
                if (v > 0 && hasRecords) dayByPackage[d.dayKey] ?: emptyMap() else emptyMap()
            }
        )
    }

    fun buildDeviceChartPoints(report: StatsReport, deviceId: String): List<ChartBucketPoint> {
        val hasRecords = report.records.isNotEmpty()
        val dayByCategory = mutableMapOf<String, MutableMap<String, Int>>()
        val dayByPackage = mutableMapOf<String, MutableMap<String, Int>>()
        if (hasRecords) {
            for (r in report.records) {
                if (r.deviceId != deviceId || r.seconds <= 0) continue
                val effCat = r.categoryId ?: UNCATEGORIZED_CATEGORY_ID
                val cMap = dayByCategory.getOrPut(r.dayKey) { mutableMapOf() }
                cMap[effCat] = (cMap[effCat] ?: 0) + r.seconds
                val pMap = dayByPackage.getOrPut(r.dayKey) { mutableMapOf() }
                pMap[r.packageName] = (pMap[r.packageName] ?: 0) + r.seconds
            }
        }
        val singleDevCatId = report.byDevice[deviceId]?.byCategory?.keys?.singleOrNull()
        return buildChartPoints(
            daysList = report.daysList,
            valueSelector = { d -> d.byDevice[deviceId] ?: 0 },
            categorySelector = { d ->
                val v = d.byDevice[deviceId] ?: 0
                when {
                    v <= 0 -> emptyMap()
                    hasRecords -> dayByCategory[d.dayKey] ?: emptyMap()
                    singleDevCatId != null -> mapOf(singleDevCatId to v)
                    d.byCategory.size == 1 -> mapOf(d.byCategory.keys.first() to v)
                    else -> emptyMap()
                }
            },
            deviceSelector = { d ->
                val v = d.byDevice[deviceId] ?: 0
                if (v > 0) mapOf(deviceId to v) else emptyMap()
            },
            packageSelector = { d ->
                val v = d.byDevice[deviceId] ?: 0
                if (v > 0 && hasRecords) dayByPackage[d.dayKey] ?: emptyMap() else emptyMap()
            }
        )
    }

    fun buildAppChartPoints(report: StatsReport, packageName: String): List<ChartBucketPoint> {
        val hasRecords = report.records.isNotEmpty()
        val dayByDevice = mutableMapOf<String, MutableMap<String, Int>>()
        if (hasRecords) {
            for (r in report.records) {
                if (r.packageName != packageName || r.seconds <= 0) continue
                val dMap = dayByDevice.getOrPut(r.dayKey) { mutableMapOf() }
                dMap[r.deviceId] = (dMap[r.deviceId] ?: 0) + r.seconds
            }
        }
        val singlePkgDeviceId = report.byPackage[packageName]?.byDevice?.keys?.singleOrNull()
        return buildChartPoints(
            daysList = report.daysList,
            valueSelector = { d -> d.byPackage[packageName] ?: 0 },
            categorySelector = { emptyMap() },
            deviceSelector = { d ->
                val v = d.byPackage[packageName] ?: 0
                when {
                    v <= 0 -> emptyMap()
                    hasRecords -> dayByDevice[d.dayKey] ?: emptyMap()
                    singlePkgDeviceId != null -> mapOf(singlePkgDeviceId to v)
                    d.byDevice.size == 1 -> mapOf(d.byDevice.keys.first() to v)
                    else -> emptyMap()
                }
            },
            packageSelector = { d ->
                val v = d.byPackage[packageName] ?: 0
                if (v > 0) mapOf(packageName to v) else emptyMap()
            }
        )
    }

    fun computeCategoryPeriodLimitSummary(
        category: CategoryRule?,
        config: FamilyConfig,
        dayKeys: List<String>
    ): PeriodLimitSummary? {
        if (category == null || !category.enabled || dayKeys.isEmpty()) return null
        var totalMinutes = 0
        val distinctDaily = mutableSetOf<Int>()
        for (dayKey in dayKeys) {
            val dow = runCatching { LocalDate.parse(dayKey).dayOfWeek.value }.getOrNull() ?: return null
            val limitMin = LimitEngine.effectiveCategoryLimitMinutes(category, config, dayKey, dow) ?: return null
            totalMinutes += limitMin
            distinctDaily.add(limitMin)
        }
        return PeriodLimitSummary(
            totalLimitSeconds = totalMinutes * 60,
            periodDays = dayKeys.size,
            uniformDailyLimitSeconds = if (distinctDaily.size == 1) distinctDaily.first() * 60 else null
        )
    }

    fun computeCategoryPeriodLimitSeconds(
        category: CategoryRule?,
        config: FamilyConfig,
        dayKeys: List<String>
    ): Int? = computeCategoryPeriodLimitSummary(category, config, dayKeys)?.totalLimitSeconds

    fun computeDevicePeriodLimitSummary(
        deviceId: String,
        config: FamilyConfig,
        dayKeys: List<String>
    ): PeriodLimitSummary? {
        if (dayKeys.isEmpty()) return null
        var totalMinutes = 0
        val distinctDaily = mutableSetOf<Int>()
        for (dayKey in dayKeys) {
            val dow = runCatching { LocalDate.parse(dayKey).dayOfWeek.value }.getOrNull() ?: return null
            val limitMin = LimitEngine.effectiveDeviceLimitMinutes(config, deviceId, dayKey, dow) ?: return null
            totalMinutes += limitMin
            distinctDaily.add(limitMin)
        }
        return PeriodLimitSummary(
            totalLimitSeconds = totalMinutes * 60,
            periodDays = dayKeys.size,
            uniformDailyLimitSeconds = if (distinctDaily.size == 1) distinctDaily.first() * 60 else null
        )
    }

    fun computeDevicePeriodLimitSeconds(
        deviceId: String,
        config: FamilyConfig,
        dayKeys: List<String>
    ): Int? = computeDevicePeriodLimitSummary(deviceId, config, dayKeys)?.totalLimitSeconds

    fun computeCategoryDeviceBar(
        deviceCategorySeconds: Int,
        categoryPeriodTotalSeconds: Int,
        deviceCount: Int,
        categoryPeriodLimitSeconds: Int?,
        devicePeriodLimitSeconds: Int?,
        devicePeriodTotalSeconds: Int,
        periodDays: Int = 1,
        uniformDailyLimitSeconds: Int? = null,
        devicePeriodDays: Int = periodDays,
        deviceUniformDailyLimitSeconds: Int? = null
    ): BreakdownBarMetrics {
        val safeUsed = deviceCategorySeconds.coerceAtLeast(0)
        val catSharePct = if (categoryPeriodTotalSeconds > 0) {
            ((safeUsed * 100.0) / categoryPeriodTotalSeconds).roundToInt().coerceIn(0, 100)
        } else 0
        return when {
            categoryPeriodLimitSeconds != null -> {
                val p = UsageProgressPolicy.compute(safeUsed, categoryPeriodLimitSeconds)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = categoryPeriodLimitSeconds,
                    fraction = p.fraction,
                    percent = p.percent,
                    referenceType = BreakdownBarReference.PERIOD_LIMIT,
                    categorySharePercent = catSharePct,
                    periodDays = periodDays.coerceAtLeast(1),
                    uniformDailyLimitSeconds = uniformDailyLimitSeconds
                )
            }
            deviceCount > 1 && categoryPeriodTotalSeconds > 0 -> {
                val frac = (safeUsed.toFloat() / categoryPeriodTotalSeconds.toFloat()).coerceIn(0f, 1f)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = categoryPeriodTotalSeconds,
                    fraction = frac,
                    percent = catSharePct,
                    referenceType = BreakdownBarReference.CATEGORY_SHARE,
                    categorySharePercent = catSharePct,
                    periodDays = periodDays.coerceAtLeast(1)
                )
            }
            devicePeriodLimitSeconds != null -> {
                val p = UsageProgressPolicy.compute(safeUsed, devicePeriodLimitSeconds)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = devicePeriodLimitSeconds,
                    fraction = p.fraction,
                    percent = p.percent,
                    referenceType = BreakdownBarReference.DEVICE_PERIOD_LIMIT,
                    categorySharePercent = catSharePct,
                    periodDays = devicePeriodDays.coerceAtLeast(1),
                    uniformDailyLimitSeconds = deviceUniformDailyLimitSeconds
                )
            }
            devicePeriodTotalSeconds > safeUsed && devicePeriodTotalSeconds > 0 -> {
                val frac = (safeUsed.toFloat() / devicePeriodTotalSeconds.toFloat()).coerceIn(0f, 1f)
                val pct = if (safeUsed == 0) 0 else ((safeUsed * 100.0) / devicePeriodTotalSeconds).roundToInt().coerceIn(1, 99)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = devicePeriodTotalSeconds,
                    fraction = frac,
                    percent = pct,
                    referenceType = BreakdownBarReference.DEVICE_TOTAL_SHARE,
                    categorySharePercent = catSharePct,
                    periodDays = periodDays.coerceAtLeast(1)
                )
            }
            else -> {
                val p = UsageProgressPolicy.compute(safeUsed, null)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = null,
                    fraction = p.fraction,
                    percent = null,
                    referenceType = BreakdownBarReference.UNLIMITED_NO_LIMIT,
                    categorySharePercent = catSharePct,
                    periodDays = periodDays.coerceAtLeast(1)
                )
            }
        }
    }

    fun computeDeviceCategoryBar(
        categoryDeviceSeconds: Int,
        devicePeriodTotalSeconds: Int,
        categoryCount: Int,
        categoryPeriodLimitSeconds: Int?,
        periodDays: Int = 1,
        uniformDailyLimitSeconds: Int? = null
    ): BreakdownBarMetrics {
        val safeUsed = categoryDeviceSeconds.coerceAtLeast(0)
        return when {
            categoryPeriodLimitSeconds != null -> {
                val p = UsageProgressPolicy.compute(safeUsed, categoryPeriodLimitSeconds)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = categoryPeriodLimitSeconds,
                    fraction = p.fraction,
                    percent = p.percent,
                    referenceType = BreakdownBarReference.PERIOD_LIMIT,
                    categorySharePercent = null,
                    periodDays = periodDays.coerceAtLeast(1),
                    uniformDailyLimitSeconds = uniformDailyLimitSeconds
                )
            }
            devicePeriodTotalSeconds > safeUsed || (categoryCount > 1 && devicePeriodTotalSeconds > 0) -> {
                val frac = if (devicePeriodTotalSeconds > 0) {
                    (safeUsed.toFloat() / devicePeriodTotalSeconds.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val pct = if (devicePeriodTotalSeconds > 0) {
                    ((safeUsed * 100.0) / devicePeriodTotalSeconds).roundToInt().coerceIn(0, 100)
                } else 0
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = devicePeriodTotalSeconds,
                    fraction = frac,
                    percent = pct,
                    referenceType = BreakdownBarReference.DEVICE_TOTAL_SHARE,
                    categorySharePercent = pct,
                    periodDays = periodDays.coerceAtLeast(1)
                )
            }
            else -> {
                val p = UsageProgressPolicy.compute(safeUsed, null)
                BreakdownBarMetrics(
                    usedSeconds = safeUsed,
                    referenceSeconds = null,
                    fraction = p.fraction,
                    percent = null,
                    referenceType = BreakdownBarReference.UNLIMITED_NO_LIMIT,
                    categorySharePercent = null,
                    periodDays = periodDays.coerceAtLeast(1)
                )
            }
        }
    }

    fun buildChartPoints(
        daysList: List<DayStatsEntry>,
        previousDailyTotals: List<Int>? = null,
        valueSelector: (DayStatsEntry) -> Int = { it.totalSeconds },
        categorySelector: (DayStatsEntry) -> Map<String, Int> = { it.byCategory },
        deviceSelector: (DayStatsEntry) -> Map<String, Int> = { it.byDevice },
        packageSelector: (DayStatsEntry) -> Map<String, Int> = { it.byPackage },
        maxSingleDayBars: Int = 31
    ): List<ChartBucketPoint> {
        if (daysList.isEmpty()) return emptyList()
        val hasPrev = previousDailyTotals != null && previousDailyTotals.size == daysList.size

        if (daysList.size <= maxSingleDayBars) {
            return daysList.mapIndexed { idx, entry ->
                val v = valueSelector(entry).coerceAtLeast(0)
                ChartBucketPoint(
                    index = idx,
                    startDayKey = entry.dayKey,
                    endDayKey = entry.dayKey,
                    totalSeconds = v,
                    averageDailySeconds = v,
                    previousTotalSeconds = if (hasPrev) previousDailyTotals!![idx].coerceAtLeast(0) else null,
                    dayCount = 1,
                    granularity = ChartGranularity.DAY,
                    byCategory = categorySelector(entry),
                    byDevice = deviceSelector(entry),
                    byPackage = packageSelector(entry)
                )
            }
        }

        if (daysList.size <= 180) {
            // Chunk di 7 giorni allineati alla fine in modo che l'ultimo gruppo arrivi sempre a oggi
            val chunkSize = 7
            val chunks = mutableListOf<IntRange>()
            var end = daysList.size - 1
            while (end >= 0) {
                val start = (end - chunkSize + 1).coerceAtLeast(0)
                chunks.add(start..end)
                end = start - 1
            }
            chunks.reverse()
            return chunks.mapIndexed { bIdx, range ->
                var total = 0
                var prevTotal = 0
                val catMap = mutableMapOf<String, Int>()
                val devMap = mutableMapOf<String, Int>()
                val pkgMap = mutableMapOf<String, Int>()
                for (i in range) {
                    val e = daysList[i]
                    total += valueSelector(e).coerceAtLeast(0)
                    if (hasPrev) prevTotal += previousDailyTotals!![i].coerceAtLeast(0)
                    categorySelector(e).forEach { (k, v) -> catMap[k] = (catMap[k] ?: 0) + v }
                    deviceSelector(e).forEach { (k, v) -> devMap[k] = (devMap[k] ?: 0) + v }
                    packageSelector(e).forEach { (k, v) -> pkgMap[k] = (pkgMap[k] ?: 0) + v }
                }
                val dayCount = range.last - range.first + 1
                ChartBucketPoint(
                    index = bIdx,
                    startDayKey = daysList[range.first].dayKey,
                    endDayKey = daysList[range.last].dayKey,
                    totalSeconds = total,
                    averageDailySeconds = if (dayCount > 0) total / dayCount else 0,
                    previousTotalSeconds = if (hasPrev) prevTotal else null,
                    dayCount = dayCount,
                    granularity = ChartGranularity.WEEK,
                    byCategory = catMap,
                    byDevice = devMap,
                    byPackage = pkgMap
                )
            }
        }

        // > 180 giorni: aggregazione mensile YYYY-MM
        val grouped = linkedMapOf<String, MutableList<Int>>()
        daysList.forEachIndexed { idx, entry ->
            val monthKey = entry.dayKey.take(7)
            grouped.getOrPut(monthKey) { mutableListOf() }.add(idx)
        }
        return grouped.values.mapIndexed { bIdx, indices ->
            var total = 0
            var prevTotal = 0
            val catMap = mutableMapOf<String, Int>()
            val devMap = mutableMapOf<String, Int>()
            val pkgMap = mutableMapOf<String, Int>()
            for (i in indices) {
                val e = daysList[i]
                total += valueSelector(e).coerceAtLeast(0)
                if (hasPrev) prevTotal += previousDailyTotals!![i].coerceAtLeast(0)
                categorySelector(e).forEach { (k, v) -> catMap[k] = (catMap[k] ?: 0) + v }
                deviceSelector(e).forEach { (k, v) -> devMap[k] = (devMap[k] ?: 0) + v }
                packageSelector(e).forEach { (k, v) -> pkgMap[k] = (pkgMap[k] ?: 0) + v }
            }
            val dayCount = indices.size
            ChartBucketPoint(
                index = bIdx,
                startDayKey = daysList[indices.first()].dayKey,
                endDayKey = daysList[indices.last()].dayKey,
                totalSeconds = total,
                averageDailySeconds = if (dayCount > 0) total / dayCount else 0,
                previousTotalSeconds = if (hasPrev) prevTotal else null,
                dayCount = dayCount,
                granularity = ChartGranularity.MONTH,
                byCategory = catMap,
                byDevice = devMap,
                byPackage = pkgMap
            )
        }
    }

    fun estimateStorageBytes(recordCount: Int): Long =
        recordCount.coerceAtLeast(0).toLong() * ESTIMATED_BYTES_PER_RECORD

    fun formatStorageSize(bytes: Long): String = when {
        bytes < 1024L -> if (bytes <= 0L) "0 KB" else "< 1 KB"
        bytes < 1024L * 1024L -> "${((bytes + 512L) / 1024L).coerceAtLeast(1L)} KB"
        else -> "%.1f MB".format(java.util.Locale.US, bytes.toDouble() / (1024.0 * 1024.0))
    }

    fun escapeCsvCell(value: String): String {
        return if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }

    private fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun exportToCsv(
        report: StatsReport,
        categoryNameResolver: (String) -> String = { report.byCategory[it]?.name ?: it },
        deviceNameResolver: (String) -> String = { report.byDevice[it]?.deviceName ?: it },
        appNameResolver: (String) -> String = { it },
        uncategorizedLabel: String = DEFAULT_UNCATEGORIZED_NAME
    ): String {
        val sb = StringBuilder()
        sb.append("date,device_id,device_name,category_id,category_name,package_name,app_name,seconds,minutes\n")
        val sorted = report.records.sortedWith(compareBy({ it.dayKey }, { it.deviceId }, { it.packageName }))
        for (r in sorted) {
            val devName = deviceNameResolver(r.deviceId)
            val catId = r.categoryId ?: ""
            val catName = r.categoryId?.let { categoryNameResolver(it) } ?: uncategorizedLabel
            val appName = appNameResolver(r.packageName)
            val mins = "%.2f".format(java.util.Locale.US, r.seconds.toDouble() / 60.0)
            sb.append(
                listOf(
                    r.dayKey,
                    r.deviceId,
                    devName,
                    catId,
                    catName,
                    r.packageName,
                    appName,
                    r.seconds.toString(),
                    mins
                ).joinToString(",") { escapeCsvCell(it) }
            ).append('\n')
        }
        return sb.toString()
    }

    fun exportToJson(
        report: StatsReport,
        exportedAtMs: Long,
        categoryNameResolver: (String) -> String = { report.byCategory[it]?.name ?: it },
        deviceNameResolver: (String) -> String = { report.byDevice[it]?.deviceName ?: it },
        appNameResolver: (String) -> String = { it },
        uncategorizedLabel: String = DEFAULT_UNCATEGORIZED_NAME
    ): String {
        val sorted = report.records.sortedWith(compareBy({ it.dayKey }, { it.deviceId }, { it.packageName }))
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"exportedAtMs\": ").append(exportedAtMs).append(",\n")
        sb.append("  \"from\": ").append(escapeJsonString(report.fromKey.ifBlank { report.todayKey })).append(",\n")
        sb.append("  \"to\": ").append(escapeJsonString(report.toKey.ifBlank { report.todayKey })).append(",\n")
        sb.append("  \"days\": ").append(report.days).append(",\n")
        sb.append("  \"allTime\": ").append(report.allTime).append(",\n")
        sb.append("  \"totalSeconds\": ").append(report.totalSeconds).append(",\n")
        sb.append("  \"records\": [\n")
        sorted.forEachIndexed { idx, r ->
            val devName = deviceNameResolver(r.deviceId)
            val catIdJson = r.categoryId?.let { escapeJsonString(it) } ?: "null"
            val catNameJson = escapeJsonString(r.categoryId?.let { categoryNameResolver(it) } ?: uncategorizedLabel)
            val appName = appNameResolver(r.packageName)
            val mins = "%.2f".format(java.util.Locale.US, r.seconds.toDouble() / 60.0)
            sb.append("    {\n")
            sb.append("      \"dayKey\": ").append(escapeJsonString(r.dayKey)).append(",\n")
            sb.append("      \"deviceId\": ").append(escapeJsonString(r.deviceId)).append(",\n")
            sb.append("      \"deviceName\": ").append(escapeJsonString(devName)).append(",\n")
            sb.append("      \"categoryId\": ").append(catIdJson).append(",\n")
            sb.append("      \"categoryName\": ").append(catNameJson).append(",\n")
            sb.append("      \"packageName\": ").append(escapeJsonString(r.packageName)).append(",\n")
            sb.append("      \"appName\": ").append(escapeJsonString(appName)).append(",\n")
            sb.append("      \"seconds\": ").append(r.seconds).append(",\n")
            sb.append("      \"minutes\": ").append(mins).append("\n")
            sb.append("    }")
            if (idx < sorted.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append("  ]\n")
        sb.append("}\n")
        return sb.toString()
    }

    fun formatDayLabel(dayKey: String, todayKey: String): String {
        val today = runCatching { LocalDate.parse(todayKey) }.getOrNull() ?: return dayKey
        val d = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: return dayKey
        return when (d) {
            today -> "Oggi"
            today.minusDays(1) -> "Ieri"
            else -> "%02d/%02d".format(d.dayOfMonth, d.monthValue)
        }
    }

    private class MutableDayAgg(
        val dayKey: String,
        var total: Int = 0,
        val byCategory: MutableMap<String, Int> = mutableMapOf(),
        val byDevice: MutableMap<String, Int> = mutableMapOf(),
        val byPackage: MutableMap<String, Int> = mutableMapOf()
    )

    private class MutableCategoryAgg(
        val id: String,
        val name: String,
        var total: Int = 0,
        val byDay: MutableMap<String, Int> = mutableMapOf(),
        val byDevice: MutableMap<String, Int> = mutableMapOf(),
        val byPackage: MutableMap<String, Int> = mutableMapOf()
    )

    private class MutableDeviceAgg(
        val id: String,
        val name: String,
        var total: Int = 0,
        val byDay: MutableMap<String, Int> = mutableMapOf(),
        val byCategory: MutableMap<String, Int> = mutableMapOf(),
        val byPackage: MutableMap<String, Int> = mutableMapOf()
    )

    private class MutablePackageAgg(
        val pkg: String,
        var lastCatId: String?,
        var total: Int = 0,
        val byDay: MutableMap<String, Int> = mutableMapOf(),
        val byDevice: MutableMap<String, Int> = mutableMapOf()
    )
}

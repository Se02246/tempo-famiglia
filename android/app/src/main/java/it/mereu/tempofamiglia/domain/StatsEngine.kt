package it.mereu.tempofamiglia.domain

import java.time.LocalDate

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
    val byPackage: Map<String, PackageStatsEntry> = emptyMap()
)

object StatsEngine {
    const val RETENTION_DAYS = 90

    fun pruneRecords(
        records: List<DailyUsageRecord>,
        todayKey: String,
        retentionDays: Int = RETENTION_DAYS
    ): List<DailyUsageRecord> {
        val cutoff = runCatching {
            LocalDate.parse(todayKey).minusDays((retentionDays - 1).toLong()).toString()
        }.getOrNull() ?: return records
        return records.filter { it.dayKey >= cutoff && it.seconds > 0 }
    }

    fun foldDeltaIntoRecords(
        records: List<DailyUsageRecord>,
        delta: UsageDelta,
        deviceId: String,
        resolvedCategoryId: String?,
        todayKey: String
    ): List<DailyUsageRecord> {
        if (delta.seconds <= 0) return records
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
        return pruneRecords(mutable, todayKey)
    }

    fun lastDayKeys(todayKey: String, days: Int): List<String> {
        val clamped = days.coerceIn(1, RETENTION_DAYS)
        val today = runCatching { LocalDate.parse(todayKey) }.getOrNull() ?: return listOf(todayKey)
        return ((clamped - 1) downTo 0).map { offset -> today.minusDays(offset.toLong()).toString() }
    }

    fun sliceReport(report: StatsReport, days: Int): StatsReport {
        val targetDays = lastDayKeys(report.todayKey, days).toSet()
        val filteredDays = report.daysList.filter { it.dayKey in targetDays }
        var total = 0
        val byCat = mutableMapOf<String, MutableCategoryAgg>()
        val byDev = mutableMapOf<String, MutableDeviceAgg>()
        val byPkg = mutableMapOf<String, MutablePackageAgg>()

        for (d in filteredDays) {
            total += d.totalSeconds
            d.byCategory.forEach { (k, v) ->
                val src = report.byCategory[k]
                val agg = byCat.getOrPut(k) { MutableCategoryAgg(k, src?.name ?: k) }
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

        // Preserve cross-dimension maps when keeping full range or approximate cleanly for subset
        return if (days >= report.days) {
            report
        } else {
            StatsReport(
                todayKey = report.todayKey,
                days = days,
                isLocalOnly = report.isLocalOnly,
                totalSeconds = total,
                daysList = filteredDays,
                byCategory = byCat.mapValues { (cid, agg) ->
                    val orig = report.byCategory[cid]
                    CategoryStatsEntry(
                        categoryId = cid,
                        name = agg.name,
                        totalSeconds = agg.total,
                        byDay = agg.byDay,
                        byDevice = orig?.byDevice ?: emptyMap(),
                        byPackage = orig?.byPackage ?: emptyMap()
                    )
                },
                byDevice = byDev.mapValues { (did, agg) ->
                    val orig = report.byDevice[did]
                    DeviceStatsEntry(
                        deviceId = did,
                        deviceName = agg.name,
                        totalSeconds = agg.total,
                        byDay = agg.byDay,
                        byCategory = orig?.byCategory ?: emptyMap(),
                        byPackage = orig?.byPackage ?: emptyMap()
                    )
                },
                byPackage = byPkg.mapValues { (pkg, agg) ->
                    val orig = report.byPackage[pkg]
                    PackageStatsEntry(
                        packageName = pkg,
                        lastCategoryId = agg.lastCatId,
                        totalSeconds = agg.total,
                        byDay = agg.byDay,
                        byDevice = orig?.byDevice ?: emptyMap()
                    )
                }
            )
        }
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
        val keys = lastDayKeys(todayKey, days)
        val keySet = keys.toSet()
        val catNameMap = config.categories.associate { it.id to it.name }

        val merged = mutableListOf<DailyUsageRecord>()
        merged.addAll(records.filter { it.dayKey in keySet && it.seconds > 0 })
        // Aggiunge eventuali delta non ancora presenti in records? I delta in LocalStore vengono
        // già ripiegati dentro stats_agg.json al momento dell'append; qui non li duplichiamo.
        if (merged.isEmpty()) {
            for (d in unsyncedDeltas) {
                if (d.dayKey in keySet && d.seconds > 0) {
                    merged.add(
                        DailyUsageRecord(
                            dayKey = d.dayKey,
                            deviceId = deviceId,
                            packageName = d.packageName,
                            categoryId = d.categoryId ?: LimitEngine.findCategoryForPackage(config, d.packageName)?.id,
                            seconds = d.seconds
                        )
                    )
                }
            }
        }

        val dayTotals = keys.associateWith { MutableDayAgg(it) }
        val byCat = mutableMapOf<String, MutableCategoryAgg>()
        val byDev = mutableMapOf<String, MutableDeviceAgg>()
        val byPkg = mutableMapOf<String, MutablePackageAgg>()
        var total = 0

        for (r in merged) {
            val dAgg = dayTotals[r.dayKey] ?: continue
            total += r.seconds
            dAgg.total += r.seconds
            dAgg.byDevice[r.deviceId] = (dAgg.byDevice[r.deviceId] ?: 0) + r.seconds
            dAgg.byPackage[r.packageName] = (dAgg.byPackage[r.packageName] ?: 0) + r.seconds

            val devAgg = byDev.getOrPut(r.deviceId) {
                MutableDeviceAgg(r.deviceId, if (r.deviceId == deviceId) deviceName else r.deviceId)
            }
            devAgg.total += r.seconds
            devAgg.byDay[r.dayKey] = (devAgg.byDay[r.dayKey] ?: 0) + r.seconds
            devAgg.byPackage[r.packageName] = (devAgg.byPackage[r.packageName] ?: 0) + r.seconds

            val pkgAgg = byPkg.getOrPut(r.packageName) { MutablePackageAgg(r.packageName, r.categoryId) }
            pkgAgg.total += r.seconds
            pkgAgg.lastCatId = r.categoryId
            pkgAgg.byDay[r.dayKey] = (pkgAgg.byDay[r.dayKey] ?: 0) + r.seconds
            pkgAgg.byDevice[r.deviceId] = (pkgAgg.byDevice[r.deviceId] ?: 0) + r.seconds

            if (r.categoryId != null) {
                dAgg.byCategory[r.categoryId] = (dAgg.byCategory[r.categoryId] ?: 0) + r.seconds
                devAgg.byCategory[r.categoryId] = (devAgg.byCategory[r.categoryId] ?: 0) + r.seconds
                val catAgg = byCat.getOrPut(r.categoryId) {
                    MutableCategoryAgg(r.categoryId, catNameMap[r.categoryId] ?: r.categoryId)
                }
                catAgg.total += r.seconds
                catAgg.byDay[r.dayKey] = (catAgg.byDay[r.dayKey] ?: 0) + r.seconds
                catAgg.byDevice[r.deviceId] = (catAgg.byDevice[r.deviceId] ?: 0) + r.seconds
                catAgg.byPackage[r.packageName] = (catAgg.byPackage[r.packageName] ?: 0) + r.seconds
            }
        }

        return StatsReport(
            todayKey = todayKey,
            days = keys.size,
            isLocalOnly = true,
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
            }
        )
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

package it.mereu.tempofamiglia.data

import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.CategoryStatsEntry
import it.mereu.tempofamiglia.domain.DailyAdjustment
import it.mereu.tempofamiglia.domain.DailyUsageRecord
import it.mereu.tempofamiglia.domain.DayStatsEntry
import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceStatsEntry
import it.mereu.tempofamiglia.domain.DowntimeRule
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.HistoryDay
import it.mereu.tempofamiglia.domain.LimitExemptions
import it.mereu.tempofamiglia.domain.LimitSliderPolicy
import it.mereu.tempofamiglia.domain.ManagedGroup
import it.mereu.tempofamiglia.domain.PackageStatsEntry
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PreviousPeriodStats
import it.mereu.tempofamiglia.domain.RemoteTotals
import it.mereu.tempofamiglia.domain.StatsReport
import it.mereu.tempofamiglia.domain.UsageDelta
import org.json.JSONArray
import org.json.JSONObject

object JsonCodec {

    fun configToJson(config: FamilyConfig): JSONObject = JSONObject().apply {
        put("childName", config.childName)
        put("avatarColorHex", config.avatarColorHex)
        put("warningThresholdMinutes", config.warningThresholdMinutes)
        if (config.globalDailyLimitMinutes == null) {
            put("globalDailyLimitMinutes", JSONObject.NULL)
        } else {
            put("globalDailyLimitMinutes", config.globalDailyLimitMinutes)
        }
        put("globalExemptCategoryIds", JSONArray().apply {
            config.globalExemptCategoryIds.sorted().forEach { put(it) }
        })
        put("globalExemptPackages", JSONArray().apply {
            config.globalExemptPackages.sorted().forEach { put(it) }
        })
        put("globalExemptDeviceIds", JSONArray().apply {
            config.globalExemptDeviceIds.sorted().forEach { put(it) }
        })
        if (config.deviceDailyLimitMinutes == null) {
            put("deviceDailyLimitMinutes", JSONObject.NULL)
        } else {
            put("deviceDailyLimitMinutes", config.deviceDailyLimitMinutes)
        }
        put("devicePerDayLimits", JSONObject().apply {
            config.devicePerDayLimits.forEach { (day, mins) ->
                if (mins == null) put(day.toString(), JSONObject.NULL) else put(day.toString(), mins)
            }
        })
        put("deviceLimitOverrides", JSONObject().apply {
            config.deviceLimitOverrides.forEach { (devId, mins) ->
                if (mins == null) put(devId, JSONObject.NULL) else put(devId, mins)
            }
        })
        put("deviceExemptCategoryIds", JSONArray().apply {
            config.deviceExemptCategoryIds.sorted().forEach { put(it) }
        })
        put("deviceExemptPackages", JSONArray().apply {
            config.deviceExemptPackages.sorted().forEach { put(it) }
        })
        put("deviceExemptionsByDevice", JSONObject().apply {
            config.deviceExemptionsByDevice.forEach { (devId, ex) ->
                put(devId, JSONObject().apply {
                    put("categoryIds", JSONArray().apply {
                        ex.categoryIds.sorted().forEach { put(it) }
                    })
                    put("packages", JSONArray().apply {
                        ex.packages.sorted().forEach { put(it) }
                    })
                })
            }
        })
        if (config.defaultCategoryId == null) {
            put("defaultCategoryId", JSONObject.NULL)
        } else {
            put("defaultCategoryId", config.defaultCategoryId)
        }
        put("exemptPackages", JSONArray().apply {
            config.exemptPackages.sorted().forEach { put(it) }
        })
        put("categoryExemptPackages", JSONArray().apply {
            config.categoryExemptPackages.sorted().forEach { put(it) }
        })
        put("categories", JSONArray().apply {
            config.categories.forEach { put(categoryToJson(it)) }
        })
        put("appOverrides", JSONObject().apply {
            config.appOverrides.forEach { (pkg, mins) -> put(pkg, mins) }
        })
        put("downtime", downtimeToJson(config.downtime))
        put("dailyAdjustments", JSONObject().apply {
            config.dailyAdjustments.forEach { (day, adj) ->
                put(day, JSONObject().apply {
                    put("extraGlobalMinutes", adj.extraGlobalMinutes)
                    put("extraByCategoryMinutes", JSONObject().apply {
                        adj.extraByCategoryMinutes.forEach { (catId, mins) -> put(catId, mins) }
                    })
                    put("extraByDeviceMinutes", JSONObject().apply {
                        adj.extraByDeviceMinutes.forEach { (devId, mins) -> put(devId, mins) }
                    })
                })
            }
        })
        put("updatedAtMs", config.updatedAtMs)
        put("updatedByDeviceId", config.updatedByDeviceId)
    }

    fun categoryToJson(cat: CategoryRule): JSONObject = JSONObject().apply {
        put("id", cat.id)
        put("name", cat.name)
        put("icon", cat.icon)
        put("colorHex", cat.colorHex)
        put("enabled", cat.enabled)
        if (cat.dailyLimitMinutes == null) {
            put("dailyLimitMinutes", JSONObject.NULL)
        } else {
            put("dailyLimitMinutes", cat.dailyLimitMinutes)
        }
        put("perDayLimits", JSONObject().apply {
            cat.perDayLimits.forEach { (day, mins) ->
                if (mins == null) put(day.toString(), JSONObject.NULL) else put(day.toString(), mins)
            }
        })
        put("packages", JSONArray().apply {
            cat.packages.forEach { put(it) }
        })
    }

    fun downtimeToJson(dt: DowntimeRule): JSONObject = JSONObject().apply {
        put("enabled", dt.enabled)
        put("startMinutes", dt.startMinutes)
        put("endMinutes", dt.endMinutes)
        put("daysOfWeek", JSONArray().apply { dt.daysOfWeek.sorted().forEach { put(it) } })
        put("exemptCategoryIds", JSONArray().apply { dt.exemptCategoryIds.sorted().forEach { put(it) } })
        put("exemptPackages", JSONArray().apply { dt.exemptPackages.sorted().forEach { put(it) } })
    }

    fun configFromJson(obj: JSONObject): FamilyConfig {
        val catsArr = obj.optJSONArray("categories") ?: JSONArray()
        val categories = buildList {
            for (i in 0 until catsArr.length()) {
                val c = catsArr.optJSONObject(i) ?: continue
                val perDayObj = c.optJSONObject("perDayLimits")
                val perDay = mutableMapOf<Int, Int?>()
                if (perDayObj != null) {
                    val keys = perDayObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val day = k.toIntOrNull() ?: continue
                        if (day in 1..7) {
                            perDay[day] = if (perDayObj.isNull(k)) null else perDayObj.optInt(k)
                        }
                    }
                }
                val pkgsArr = c.optJSONArray("packages") ?: JSONArray()
                val pkgs = buildList {
                    for (j in 0 until pkgsArr.length()) {
                        val p = pkgsArr.optString(j, "").trim()
                        if (p.isNotEmpty()) add(p)
                    }
                }.distinct()
                add(
                    CategoryRule(
                        id = c.optString("id", "cat_$i"),
                        name = c.optString("name", "Categoria"),
                        icon = c.optString("icon", "other"),
                        colorHex = c.optString("colorHex", "#1A73E8"),
                        enabled = c.optBoolean("enabled", true),
                        dailyLimitMinutes = if (c.isNull("dailyLimitMinutes")) null else c.optInt("dailyLimitMinutes"),
                        perDayLimits = perDay,
                        packages = pkgs
                    )
                )
            }
        }

        val overridesObj = obj.optJSONObject("appOverrides")
        val appOverrides = mutableMapOf<String, Int>()
        if (overridesObj != null) {
            val keys = overridesObj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                if (!overridesObj.isNull(pkg)) {
                    appOverrides[pkg] = overridesObj.optInt(pkg, 0).coerceAtLeast(0)
                }
            }
        }

        val dtObj = obj.optJSONObject("downtime")
        val downtime = if (dtObj != null) {
            val daysArr = dtObj.optJSONArray("daysOfWeek") ?: JSONArray()
            val days = mutableSetOf<Int>()
            for (i in 0 until daysArr.length()) {
                val d = daysArr.optInt(i)
                if (d in 1..7) days.add(d)
            }
            val exemptArr = dtObj.optJSONArray("exemptCategoryIds") ?: JSONArray()
            val exempt = mutableSetOf<String>()
            for (i in 0 until exemptArr.length()) {
                val id = exemptArr.optString(i, "")
                if (id.isNotEmpty()) exempt.add(id)
            }
            val exemptPkgsArr = dtObj.optJSONArray("exemptPackages") ?: JSONArray()
            val exemptPkgs = mutableSetOf<String>()
            for (i in 0 until exemptPkgsArr.length()) {
                val pkg = exemptPkgsArr.optString(i, "").trim()
                if (pkg.isNotEmpty()) exemptPkgs.add(pkg)
            }
            DowntimeRule(
                enabled = dtObj.optBoolean("enabled", false),
                startMinutes = dtObj.optInt("startMinutes", 21 * 60),
                endMinutes = dtObj.optInt("endMinutes", 7 * 60 + 30),
                daysOfWeek = if (days.isEmpty()) setOf(1, 2, 3, 4, 5, 6, 7) else days,
                exemptCategoryIds = exempt,
                exemptPackages = exemptPkgs
            )
        } else {
            DowntimeRule()
        }

        val adjObj = obj.optJSONObject("dailyAdjustments")
        val dailyAdjustments = mutableMapOf<String, DailyAdjustment>()
        if (adjObj != null) {
            val keys = adjObj.keys()
            while (keys.hasNext()) {
                val day = keys.next()
                val dayObj = adjObj.optJSONObject(day) ?: continue
                val byCatObj = dayObj.optJSONObject("extraByCategoryMinutes")
                val byCat = mutableMapOf<String, Int>()
                if (byCatObj != null) {
                    val ck = byCatObj.keys()
                    while (ck.hasNext()) {
                        val cid = ck.next()
                        byCat[cid] = byCatObj.optInt(cid, 0).coerceAtLeast(0)
                    }
                }
                val byDevObj = dayObj.optJSONObject("extraByDeviceMinutes")
                val byDev = mutableMapOf<String, Int>()
                if (byDevObj != null) {
                    val dk = byDevObj.keys()
                    while (dk.hasNext()) {
                        val did = dk.next()
                        byDev[did] = byDevObj.optInt(did, 0).coerceAtLeast(0)
                    }
                }
                dailyAdjustments[day] = DailyAdjustment(
                    extraGlobalMinutes = dayObj.optInt("extraGlobalMinutes", 0).coerceAtLeast(0),
                    extraByCategoryMinutes = byCat,
                    extraByDeviceMinutes = byDev
                )
            }
        }

        val devPerDayObj = obj.optJSONObject("devicePerDayLimits")
        val devPerDay = mutableMapOf<Int, Int?>()
        if (devPerDayObj != null) {
            val keys = devPerDayObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val dayNum = k.toIntOrNull() ?: continue
                if (dayNum in 1..7) {
                    devPerDay[dayNum] = if (devPerDayObj.isNull(k)) null else devPerDayObj.optInt(k, 0).coerceAtLeast(0)
                }
            }
        }

        // Distingue chiave assente (= Predefinito) da valore JSON null (= Illimitato esplicito)
        val devOverridesObj = obj.optJSONObject("deviceLimitOverrides")
        val devOverrides = mutableMapOf<String, Int?>()
        if (devOverridesObj != null) {
            val keys = devOverridesObj.keys()
            while (keys.hasNext()) {
                val devId = keys.next()
                if (devId.isBlank()) continue
                devOverrides[devId] = if (devOverridesObj.isNull(devId)) null else devOverridesObj.optInt(devId, 0).coerceAtLeast(0)
            }
        }

        val defaultCatId = if (!obj.has("defaultCategoryId") || obj.isNull("defaultCategoryId")) {
            null
        } else {
            obj.optString("defaultCategoryId", "").trim().ifEmpty { null }
        }
        val exemptArr = obj.optJSONArray("exemptPackages") ?: JSONArray()
        val exemptPackages = buildSet {
            for (i in 0 until exemptArr.length()) {
                val p = exemptArr.optString(i, "").trim()
                if (p.isNotEmpty()) add(p)
            }
        }
        val validCategoryIds = categories.map { it.id }.toSet()
        val validDefaultCatId = defaultCatId?.takeIf { it in validCategoryIds }
        val explicitPkgs = categories.flatMap { it.packages }.toSet()

        fun parseStringSet(arr: JSONArray?): Set<String> {
            if (arr == null) return emptySet()
            return buildSet {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "").trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }

        val globalExemptCategoryIds = parseStringSet(obj.optJSONArray("globalExemptCategoryIds")).filter { it in validCategoryIds }.toSet()
        val globalExemptPackages = parseStringSet(obj.optJSONArray("globalExemptPackages"))
        val globalExemptDeviceIds = parseStringSet(obj.optJSONArray("globalExemptDeviceIds"))
        val categoryExemptPackages = parseStringSet(obj.optJSONArray("categoryExemptPackages"))
        val deviceExemptCategoryIds = parseStringSet(obj.optJSONArray("deviceExemptCategoryIds")).filter { it in validCategoryIds }.toSet()
        val deviceExemptPackages = parseStringSet(obj.optJSONArray("deviceExemptPackages"))

        // Distingue chiave assente (= eredita esenzioni generali) da chiave presente (anche con liste vuote)
        val byDevExemptObj = obj.optJSONObject("deviceExemptionsByDevice")
        val deviceExemptionsByDevice = mutableMapOf<String, LimitExemptions>()
        if (byDevExemptObj != null) {
            val keys = byDevExemptObj.keys()
            while (keys.hasNext()) {
                val devId = keys.next().trim()
                if (devId.isEmpty()) continue
                val inner = byDevExemptObj.optJSONObject(devId) ?: continue
                val catIds = parseStringSet(inner.optJSONArray("categoryIds")).filter { it in validCategoryIds }.toSet()
                val pkgs = parseStringSet(inner.optJSONArray("packages"))
                deviceExemptionsByDevice[devId] = LimitExemptions(categoryIds = catIds, packages = pkgs)
            }
        }

        return LimitSliderPolicy.migrateConfig(
            FamilyConfig(
                childName = obj.optString("childName", "Profilo"),
                avatarColorHex = obj.optString("avatarColorHex", "#1A73E8"),
                warningThresholdMinutes = obj.optInt("warningThresholdMinutes", 10).coerceIn(1, 120),
                globalDailyLimitMinutes = if (obj.isNull("globalDailyLimitMinutes")) null else obj.optInt("globalDailyLimitMinutes"),
                globalExemptCategoryIds = globalExemptCategoryIds,
                globalExemptPackages = globalExemptPackages,
                globalExemptDeviceIds = globalExemptDeviceIds,
                deviceDailyLimitMinutes = if (!obj.has("deviceDailyLimitMinutes") || obj.isNull("deviceDailyLimitMinutes")) null else obj.optInt("deviceDailyLimitMinutes").coerceAtLeast(0),
                devicePerDayLimits = devPerDay,
                deviceLimitOverrides = devOverrides,
                deviceExemptCategoryIds = deviceExemptCategoryIds,
                deviceExemptPackages = deviceExemptPackages,
                deviceExemptionsByDevice = deviceExemptionsByDevice,
                defaultCategoryId = validDefaultCatId,
                exemptPackages = exemptPackages - explicitPkgs,
                categoryExemptPackages = categoryExemptPackages,
                categories = categories,
                appOverrides = appOverrides,
                downtime = downtime,
                dailyAdjustments = dailyAdjustments,
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                updatedByDeviceId = obj.optString("updatedByDeviceId", "local")
            )
        )
    }

    fun deltasToJson(deltas: List<UsageDelta>): JSONArray = JSONArray().apply {
        deltas.forEach { d ->
            put(JSONObject().apply {
                put("eventId", d.eventId)
                put("dayKey", d.dayKey)
                put("packageName", d.packageName)
                put("seconds", d.seconds)
                put("recordedAtMs", d.recordedAtMs)
                put("synced", d.synced)
                if (d.categoryId != null) put("categoryId", d.categoryId)
            })
        }
    }

    fun deltasFromJson(arr: JSONArray): List<UsageDelta> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val eventId = o.optString("eventId", "")
            val pkg = o.optString("packageName", "")
            val dayKey = o.optString("dayKey", "")
            val seconds = o.optInt("seconds", 0)
            if (eventId.isEmpty() || pkg.isEmpty() || dayKey.isEmpty() || seconds <= 0) continue
            val catId = if (o.has("categoryId") && !o.isNull("categoryId")) {
                o.optString("categoryId", "").ifBlank { null }
            } else null
            add(
                UsageDelta(
                    eventId = eventId,
                    dayKey = dayKey,
                    packageName = pkg,
                    seconds = seconds,
                    recordedAtMs = o.optLong("recordedAtMs", 0L),
                    synced = o.optBoolean("synced", false),
                    categoryId = catId
                )
            )
        }
    }

    fun dailyRecordsToJson(list: List<DailyUsageRecord>): JSONArray = JSONArray().apply {
        list.forEach { r ->
            put(JSONObject().apply {
                put("dayKey", r.dayKey)
                put("deviceId", r.deviceId)
                put("packageName", r.packageName)
                if (r.categoryId != null) put("categoryId", r.categoryId) else put("categoryId", JSONObject.NULL)
                put("seconds", r.seconds)
            })
        }
    }

    fun dailyRecordsFromJson(arr: JSONArray?): List<DailyUsageRecord> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val dayKey = o.optString("dayKey", "")
                val devId = o.optString("deviceId", "")
                val pkg = o.optString("packageName", "")
                val secs = o.optInt("seconds", 0)
                if (dayKey.isEmpty() || devId.isEmpty() || pkg.isEmpty() || secs <= 0) continue
                val catId = if (o.has("categoryId") && !o.isNull("categoryId")) {
                    o.optString("categoryId", "").ifBlank { null }
                } else null
                add(DailyUsageRecord(dayKey, devId, pkg, catId, secs))
            }
        }
    }

    private fun intMapToJson(map: Map<String, Int>): JSONObject = JSONObject().apply {
        map.forEach { (k, v) -> put(k, v) }
    }

    private fun intMapFromJson(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val out = mutableMapOf<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optInt(k, 0)
        }
        return out
    }

    fun statsReportToJson(report: StatsReport): JSONObject = JSONObject().apply {
        put("today", report.todayKey)
        put("from", report.fromKey)
        put("to", report.toKey)
        put("days", report.days)
        put("allTime", report.allTime)
        if (report.earliestDayKey != null) put("earliestDay", report.earliestDayKey) else put("earliestDay", JSONObject.NULL)
        put("isLocalOnly", report.isLocalOnly)
        put("totalSeconds", report.totalSeconds)
        put("daysList", JSONArray().apply {
            report.daysList.forEach { d ->
                put(JSONObject().apply {
                    put("dayKey", d.dayKey)
                    put("totalSeconds", d.totalSeconds)
                    put("byCategory", intMapToJson(d.byCategory))
                    put("byDevice", intMapToJson(d.byDevice))
                    put("byPackage", intMapToJson(d.byPackage))
                })
            }
        })
        put("byCategory", JSONObject().apply {
            report.byCategory.forEach { (id, c) ->
                put(id, JSONObject().apply {
                    put("categoryId", c.categoryId)
                    put("name", c.name)
                    put("totalSeconds", c.totalSeconds)
                    put("byDay", intMapToJson(c.byDay))
                    put("byDevice", intMapToJson(c.byDevice))
                    put("byPackage", intMapToJson(c.byPackage))
                })
            }
        })
        put("byDevice", JSONObject().apply {
            report.byDevice.forEach { (id, d) ->
                put(id, JSONObject().apply {
                    put("deviceId", d.deviceId)
                    put("deviceName", d.deviceName)
                    put("totalSeconds", d.totalSeconds)
                    put("byDay", intMapToJson(d.byDay))
                    put("byCategory", intMapToJson(d.byCategory))
                    put("byPackage", intMapToJson(d.byPackage))
                })
            }
        })
        put("byPackage", JSONObject().apply {
            report.byPackage.forEach { (pkg, p) ->
                put(pkg, JSONObject().apply {
                    put("packageName", p.packageName)
                    if (p.lastCategoryId != null) put("lastCategoryId", p.lastCategoryId) else put("lastCategoryId", JSONObject.NULL)
                    put("totalSeconds", p.totalSeconds)
                    put("byDay", intMapToJson(p.byDay))
                    put("byDevice", intMapToJson(p.byDevice))
                })
            }
        })
        put("records", dailyRecordsToJson(report.records))
        if (report.previousPeriod != null) {
            val prev = report.previousPeriod
            put("previousPeriod", JSONObject().apply {
                put("from", prev.fromKey)
                put("to", prev.toKey)
                put("days", prev.days)
                put("totalSeconds", prev.totalSeconds)
                put("byCategory", intMapToJson(prev.byCategory))
                put("byDevice", intMapToJson(prev.byDevice))
                put("byPackage", intMapToJson(prev.byPackage))
                put("dailyTotals", JSONArray().apply {
                    prev.dailyTotals.forEach { put(it) }
                })
            })
        } else {
            put("previousPeriod", JSONObject.NULL)
        }
    }

    fun statsReportFromJson(obj: JSONObject): StatsReport {
        val daysArr = obj.optJSONArray("daysList") ?: JSONArray()
        val daysList = buildList {
            for (i in 0 until daysArr.length()) {
                val d = daysArr.optJSONObject(i) ?: continue
                val key = d.optString("dayKey", "")
                if (key.isEmpty()) continue
                add(
                    DayStatsEntry(
                        dayKey = key,
                        totalSeconds = d.optInt("totalSeconds", 0),
                        byCategory = intMapFromJson(d.optJSONObject("byCategory")),
                        byDevice = intMapFromJson(d.optJSONObject("byDevice")),
                        byPackage = intMapFromJson(d.optJSONObject("byPackage"))
                    )
                )
            }
        }
        val byCat = mutableMapOf<String, CategoryStatsEntry>()
        obj.optJSONObject("byCategory")?.let { cObj ->
            val keys = cObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val c = cObj.optJSONObject(k) ?: continue
                byCat[k] = CategoryStatsEntry(
                    categoryId = c.optString("categoryId", k),
                    name = c.optString("name", k),
                    totalSeconds = c.optInt("totalSeconds", 0),
                    byDay = intMapFromJson(c.optJSONObject("byDay")),
                    byDevice = intMapFromJson(c.optJSONObject("byDevice")),
                    byPackage = intMapFromJson(c.optJSONObject("byPackage"))
                )
            }
        }
        val byDev = mutableMapOf<String, DeviceStatsEntry>()
        obj.optJSONObject("byDevice")?.let { dObj ->
            val keys = dObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val d = dObj.optJSONObject(k) ?: continue
                byDev[k] = DeviceStatsEntry(
                    deviceId = d.optString("deviceId", k),
                    deviceName = d.optString("deviceName", k),
                    totalSeconds = d.optInt("totalSeconds", 0),
                    byDay = intMapFromJson(d.optJSONObject("byDay")),
                    byCategory = intMapFromJson(d.optJSONObject("byCategory")),
                    byPackage = intMapFromJson(d.optJSONObject("byPackage"))
                )
            }
        }
        val byPkg = mutableMapOf<String, PackageStatsEntry>()
        obj.optJSONObject("byPackage")?.let { pObj ->
            val keys = pObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val p = pObj.optJSONObject(k) ?: continue
                val lastCat = if (p.has("lastCategoryId") && !p.isNull("lastCategoryId")) {
                    p.optString("lastCategoryId", "").ifBlank { null }
                } else null
                byPkg[k] = PackageStatsEntry(
                    packageName = p.optString("packageName", k),
                    lastCategoryId = lastCat,
                    totalSeconds = p.optInt("totalSeconds", 0),
                    byDay = intMapFromJson(p.optJSONObject("byDay")),
                    byDevice = intMapFromJson(p.optJSONObject("byDevice"))
                )
            }
        }
        val today = obj.optString("today", "")
        val fromKey = obj.optString("from", daysList.firstOrNull()?.dayKey ?: today)
        val toKey = obj.optString("to", daysList.lastOrNull()?.dayKey ?: today)
        val earliest = if (obj.has("earliestDay") && !obj.isNull("earliestDay")) {
            obj.optString("earliestDay", "").ifBlank { null }
        } else null
        val records = dailyRecordsFromJson(obj.optJSONArray("records"))
        val prevObj = obj.optJSONObject("previousPeriod")
        val previousPeriod = if (prevObj != null) {
            val dailyArr = prevObj.optJSONArray("dailyTotals") ?: JSONArray()
            val dailyTotals = buildList {
                for (i in 0 until dailyArr.length()) {
                    add(dailyArr.optInt(i, 0))
                }
            }
            PreviousPeriodStats(
                fromKey = prevObj.optString("from", ""),
                toKey = prevObj.optString("to", ""),
                days = prevObj.optInt("days", dailyTotals.size),
                totalSeconds = prevObj.optInt("totalSeconds", 0),
                byCategory = intMapFromJson(prevObj.optJSONObject("byCategory")),
                byDevice = intMapFromJson(prevObj.optJSONObject("byDevice")),
                byPackage = intMapFromJson(prevObj.optJSONObject("byPackage")),
                dailyTotals = dailyTotals
            )
        } else null

        return StatsReport(
            todayKey = today,
            days = obj.optInt("days", daysList.size),
            isLocalOnly = obj.optBoolean("isLocalOnly", false),
            totalSeconds = obj.optInt("totalSeconds", 0),
            daysList = daysList,
            byCategory = byCat,
            byDevice = byDev,
            byPackage = byPkg,
            fromKey = fromKey,
            toKey = toKey,
            allTime = obj.optBoolean("allTime", false),
            earliestDayKey = earliest,
            records = records,
            previousPeriod = previousPeriod
        )
    }

    fun remoteTotalsToJson(rt: RemoteTotals): JSONObject = JSONObject().apply {
        put("dayKey", rt.dayKey)
        put("resetVersion", rt.resetVersion)
        put("resetAtMs", rt.resetAtMs)
        put("totalSeconds", rt.totalSeconds)
        put("byPackageSeconds", JSONObject().apply {
            rt.byPackageSeconds.forEach { (k, v) -> put(k, v) }
        })
        put("byDeviceSeconds", JSONObject().apply {
            rt.byDeviceSeconds.forEach { (k, v) -> put(k, v) }
        })
        put("byDeviceCategorySeconds", JSONObject().apply {
            rt.byDeviceCategorySeconds.forEach { (devId, map) ->
                put(devId, JSONObject().apply {
                    map.forEach { (catId, secs) -> put(catId, secs) }
                })
            }
        })
        put("byDevicePackageSeconds", JSONObject().apply {
            rt.byDevicePackageSeconds.forEach { (devId, map) ->
                put(devId, JSONObject().apply {
                    map.forEach { (pkg, secs) -> put(pkg, secs) }
                })
            }
        })
    }

    fun remoteTotalsFromCacheJson(obj: JSONObject): RemoteTotals {
        val byPkg = mutableMapOf<String, Int>()
        obj.optJSONObject("byPackageSeconds")?.let { p ->
            val keys = p.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                byPkg[k] = p.optInt(k, 0)
            }
        }
        val byDev = mutableMapOf<String, Int>()
        obj.optJSONObject("byDeviceSeconds")?.let { d ->
            val keys = d.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                byDev[k] = d.optInt(k, 0)
            }
        }
        val byDevCat = mutableMapOf<String, Map<String, Int>>()
        obj.optJSONObject("byDeviceCategorySeconds")?.let { dc ->
            val keys = dc.keys()
            while (keys.hasNext()) {
                val devId = keys.next()
                val inner = dc.optJSONObject(devId) ?: continue
                val map = mutableMapOf<String, Int>()
                val ik = inner.keys()
                while (ik.hasNext()) {
                    val catId = ik.next()
                    map[catId] = inner.optInt(catId, 0)
                }
                byDevCat[devId] = map
            }
        }
        val byDevPkg = mutableMapOf<String, Map<String, Int>>()
        obj.optJSONObject("byDevicePackageSeconds")?.let { dp ->
            val keys = dp.keys()
            while (keys.hasNext()) {
                val devId = keys.next()
                val inner = dp.optJSONObject(devId) ?: continue
                val map = mutableMapOf<String, Int>()
                val ik = inner.keys()
                while (ik.hasNext()) {
                    val pkg = ik.next()
                    map[pkg] = inner.optInt(pkg, 0)
                }
                byDevPkg[devId] = map
            }
        }
        return RemoteTotals(
            dayKey = obj.optString("dayKey", ""),
            resetVersion = obj.optInt("resetVersion", 0),
            resetAtMs = obj.optLong("resetAtMs", 0L),
            totalSeconds = obj.optInt("totalSeconds", 0),
            byPackageSeconds = byPkg,
            byDeviceSeconds = byDev,
            byDeviceCategorySeconds = byDevCat,
            byDevicePackageSeconds = byDevPkg
        )
    }

    fun remoteTotalsFromServerJson(obj: JSONObject): RemoteTotals {
        val byPkg = mutableMapOf<String, Int>()
        obj.optJSONObject("byPackage")?.let { p ->
            val keys = p.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val entry = p.optJSONObject(k)
                byPkg[k] = entry?.optInt("usedSeconds", 0) ?: p.optInt(k, 0)
            }
        }
        val byDev = mutableMapOf<String, Int>()
        val byDevCat = mutableMapOf<String, Map<String, Int>>()
        val byDevPkg = mutableMapOf<String, Map<String, Int>>()
        obj.optJSONObject("byDevice")?.let { d ->
            val keys = d.keys()
            while (keys.hasNext()) {
                val devId = keys.next()
                val entry = d.optJSONObject(devId) ?: continue
                byDev[devId] = entry.optInt("usedSeconds", 0)
                val catObj = entry.optJSONObject("byCategory")
                if (catObj != null) {
                    val map = mutableMapOf<String, Int>()
                    val ck = catObj.keys()
                    while (ck.hasNext()) {
                        val cid = ck.next()
                        map[cid] = catObj.optInt(cid, 0)
                    }
                    byDevCat[devId] = map
                }
                val pkgObj = entry.optJSONObject("byPackage")
                if (pkgObj != null) {
                    val map = mutableMapOf<String, Int>()
                    val pk = pkgObj.keys()
                    while (pk.hasNext()) {
                        val pkgName = pk.next()
                        map[pkgName] = pkgObj.optInt(pkgName, 0)
                    }
                    byDevPkg[devId] = map
                }
            }
        }
        return RemoteTotals(
            dayKey = obj.optString("dayKey", ""),
            resetVersion = obj.optInt("resetVersion", 0),
            resetAtMs = obj.optLong("resetAtMs", 0L),
            totalSeconds = obj.optInt("totalSeconds", 0),
            byPackageSeconds = byPkg,
            byDeviceSeconds = byDev,
            byDeviceCategorySeconds = byDevCat,
            byDevicePackageSeconds = byDevPkg
        )
    }

    fun permissionsToJson(p: PermissionSnapshot): JSONObject = JSONObject().apply {
        put("usageStats", p.usageStats)
        put("overlay", p.overlay)
        put("accessibility", p.accessibility)
        put("notifications", p.notifications)
        put("batteryUnrestricted", p.batteryUnrestricted)
        put("deviceAdmin", p.deviceAdmin)
    }

    fun permissionsFromJson(obj: JSONObject?): PermissionSnapshot {
        if (obj == null) return PermissionSnapshot()
        return PermissionSnapshot(
            usageStats = obj.optBoolean("usageStats", false),
            overlay = obj.optBoolean("overlay", false),
            accessibility = obj.optBoolean("accessibility", false),
            notifications = obj.optBoolean("notifications", false),
            batteryUnrestricted = obj.optBoolean("batteryUnrestricted", false),
            deviceAdmin = obj.optBoolean("deviceAdmin", false)
        )
    }

    fun devicesFromServerJson(arr: JSONArray?): List<DeviceInfo> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val revokedArr = o.optJSONArray("revokedPermissions") ?: JSONArray()
                val revoked = buildList {
                    for (j in 0 until revokedArr.length()) {
                        val r = revokedArr.optString(j, "")
                        if (r.isNotEmpty()) add(r)
                    }
                }
                add(
                    DeviceInfo(
                        deviceId = o.optString("deviceId", ""),
                        deviceName = o.optString("deviceName", "Dispositivo"),
                        createdAtMs = o.optLong("createdAtMs", 0L),
                        lastSeenAtMs = o.optLong("lastSeenAtMs", 0L),
                        appVersion = o.optString("appVersion", ""),
                        permissions = permissionsFromJson(o.optJSONObject("permissions")),
                        revokedPermissions = revoked,
                        todaySeconds = o.optInt("todaySeconds", 0),
                        role = DeviceRole.fromStorageKey(o.optString("role", "child"))
                    )
                )
            }
        }
    }

    fun historyFromJson(arr: JSONArray?): List<HistoryDay> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val byCatObj = o.optJSONObject("byCategorySeconds")
                val byCat = mutableMapOf<String, Int>()
                if (byCatObj != null) {
                    val keys = byCatObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        byCat[k] = byCatObj.optInt(k, 0)
                    }
                }
                val dayKey = o.optString("dayKey", "")
                if (dayKey.isNotEmpty()) {
                    add(
                        HistoryDay(
                            dayKey = dayKey,
                            totalSeconds = o.optInt("totalSeconds", 0),
                            byCategorySeconds = byCat
                        )
                    )
                }
            }
        }
    }

    fun historyToJson(list: List<HistoryDay>): JSONArray = JSONArray().apply {
        list.forEach { day ->
            put(JSONObject().apply {
                put("dayKey", day.dayKey)
                put("totalSeconds", day.totalSeconds)
                put("byCategorySeconds", JSONObject().apply {
                    day.byCategorySeconds.forEach { (k, v) -> put(k, v) }
                })
            })
        }
    }

    fun devicesToJson(list: List<DeviceInfo>): JSONArray = JSONArray().apply {
        list.forEach { d ->
            put(JSONObject().apply {
                put("deviceId", d.deviceId)
                put("deviceName", d.deviceName)
                put("createdAtMs", d.createdAtMs)
                put("lastSeenAtMs", d.lastSeenAtMs)
                put("appVersion", d.appVersion)
                put("permissions", permissionsToJson(d.permissions))
                put("revokedPermissions", JSONArray().apply {
                    d.revokedPermissions.forEach { put(it) }
                })
                put("todaySeconds", d.todaySeconds)
                put("role", d.role.storageKey)
            })
        }
    }

    fun managedGroupsToJson(activeGroupId: String?, groups: List<ManagedGroup>): JSONObject = JSONObject().apply {
        if (activeGroupId != null) put("activeGroupId", activeGroupId) else put("activeGroupId", JSONObject.NULL)
        put("groups", JSONArray().apply {
            groups.forEach { g ->
                put(JSONObject().apply {
                    put("id", g.id)
                    put("label", g.label)
                    put("serverUrl", g.serverUrl)
                    put("familyId", g.familyId)
                    put("deviceId", g.deviceId)
                    put("encryptedToken", g.encryptedToken)
                    put("encryptedFamilyCode", g.encryptedFamilyCode)
                    put("lastSyncAtMs", g.lastSyncAtMs)
                    put("lastConfigPushedAtMs", g.lastConfigPushedAtMs)
                })
            }
        })
    }

    fun managedGroupsFromJson(obj: JSONObject): Pair<String?, List<ManagedGroup>> {
        val activeId = if (!obj.has("activeGroupId") || obj.isNull("activeGroupId")) null
        else obj.optString("activeGroupId", "").ifBlank { null }
        val arr = obj.optJSONArray("groups") ?: JSONArray()
        val list = buildList {
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val id = g.optString("id", "").trim()
                val serverUrl = g.optString("serverUrl", "").trim()
                val familyId = g.optString("familyId", "").trim()
                if (id.isEmpty() || serverUrl.isEmpty()) continue
                add(
                    ManagedGroup(
                        id = id,
                        label = g.optString("label", "Gruppo").trim().ifEmpty { "Gruppo" },
                        serverUrl = serverUrl,
                        familyId = familyId,
                        deviceId = g.optString("deviceId", ""),
                        encryptedToken = g.optString("encryptedToken", ""),
                        encryptedFamilyCode = g.optString("encryptedFamilyCode", ""),
                        lastSyncAtMs = g.optLong("lastSyncAtMs", 0L),
                        lastConfigPushedAtMs = g.optLong("lastConfigPushedAtMs", 0L)
                    )
                )
            }
        }
        return activeId to list
    }
}

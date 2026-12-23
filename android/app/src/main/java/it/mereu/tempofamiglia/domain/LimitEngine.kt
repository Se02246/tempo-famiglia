package it.mereu.tempofamiglia.domain

import kotlin.math.max

object LimitEngine {

    private val ALWAYS_EXEMPT_PREFIXES = listOf(
        "it.mereu.tempofamiglia",
        "com.android.systemui",
        "com.android.settings",
        "com.samsung.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.incallui",
        "com.android.dialer",
        "com.samsung.android.dialer",
        "com.google.android.dialer",
        "com.android.emergency",
        "com.google.android.apps.kids",
        "com.android.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.sec.android.app.launcher",
        "com.google.android.inputmethod",
        "com.samsung.android.honeyboard"
    )

    fun isExemptPackage(packageName: String, selfPackageName: String = "it.mereu.tempofamiglia"): Boolean {
        if (packageName.isBlank()) return true
        if (packageName == selfPackageName) return true
        return ALWAYS_EXEMPT_PREFIXES.any { packageName == it || packageName.startsWith("$it.") }
    }

    /**
     * Risolve la categoria effettiva + provenienza in quest'ordine:
     * 1) assegnazione esplicita a una categoria;
     * 2) package di sistema / app stessa -> nessuna;
     * 3) esenzione esplicita ("Nessuna") -> mai limitata dalla predefinita;
     * 4) defaultCategoryId (se impostata ed esistente).
     */
    fun resolveCategoryStatus(
        config: FamilyConfig,
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia"
    ): ResolvedCategory {
        val explicit = config.categories.firstOrNull { it.packages.contains(packageName) }
        if (explicit != null) return ResolvedCategory(explicit, CategoryAssignmentSource.EXPLICIT)
        if (isExemptPackage(packageName, selfPackageName)) return ResolvedCategory(null, CategoryAssignmentSource.NONE)
        if (config.exemptPackages.contains(packageName)) return ResolvedCategory(null, CategoryAssignmentSource.EXEMPT)
        val defId = config.defaultCategoryId
        if (!defId.isNullOrBlank()) {
            val defCat = config.categories.firstOrNull { it.id == defId }
            if (defCat != null) {
                return if (defCat.enabled) {
                    ResolvedCategory(defCat, CategoryAssignmentSource.DEFAULT)
                } else {
                    ResolvedCategory(defCat, CategoryAssignmentSource.DEFAULT_DISABLED)
                }
            }
        }
        return ResolvedCategory(null, CategoryAssignmentSource.NONE)
    }

    fun findCategoryForPackage(
        config: FamilyConfig,
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia"
    ): CategoryRule? {
        val resolved = resolveCategoryStatus(config, packageName, selfPackageName)
        return when (resolved.source) {
            CategoryAssignmentSource.EXPLICIT, CategoryAssignmentSource.DEFAULT -> resolved.category
            CategoryAssignmentSource.DEFAULT_DISABLED,
            CategoryAssignmentSource.EXEMPT,
            CategoryAssignmentSource.NONE -> null
        }
    }

    fun isManagedPackage(config: FamilyConfig, packageName: String): Boolean =
        findCategoryForPackage(config, packageName) != null || config.appOverrides.containsKey(packageName)

    fun effectiveCategoryLimitMinutes(
        category: CategoryRule,
        config: FamilyConfig,
        dayKey: String,
        dayOfWeek: Int
    ): Int? {
        if (!category.enabled) return null
        val base = if (category.perDayLimits.containsKey(dayOfWeek)) {
            category.perDayLimits[dayOfWeek]
        } else {
            category.dailyLimitMinutes
        } ?: return null
        val extra = config.dailyAdjustments[dayKey]?.extraByCategoryMinutes?.get(category.id) ?: 0
        return max(0, base + extra)
    }

    fun effectiveGlobalLimitMinutes(config: FamilyConfig, dayKey: String): Int? {
        val base = config.globalDailyLimitMinutes ?: return null
        val extra = config.dailyAdjustments[dayKey]?.extraGlobalMinutes ?: 0
        return max(0, base + extra)
    }

    /**
     * Limite giornaliero effettivo per un singolo dispositivo [deviceId]:
     * - chiave presente in [FamilyConfig.deviceLimitOverrides]: usa quel valore (null => illimitato);
     * - chiave assente: usa variante per giorno in [FamilyConfig.devicePerDayLimits] o [FamilyConfig.deviceDailyLimitMinutes].
     */
    fun effectiveDeviceLimitMinutes(
        config: FamilyConfig,
        deviceId: String,
        dayKey: String,
        dayOfWeek: Int
    ): Int? {
        val base: Int = (if (config.deviceLimitOverrides.containsKey(deviceId)) {
            config.deviceLimitOverrides[deviceId]
        } else if (config.devicePerDayLimits.containsKey(dayOfWeek)) {
            config.devicePerDayLimits[dayOfWeek]
        } else {
            config.deviceDailyLimitMinutes
        }) ?: return null
        val extra = config.dailyAdjustments[dayKey]?.extraByDeviceMinutes?.get(deviceId) ?: 0
        return max(0, base + extra)
    }

    /**
     * Checks whether [minuteOfDay] (0..1439) on ISO [dayOfWeek] (1=Mon..7=Sun)
     * falls inside [downtime], properly handling overnight windows (e.g. 21:00 -> 07:30).
     */
    fun isInDowntime(downtime: DowntimeRule, dayOfWeek: Int, minuteOfDay: Int): Boolean {
        if (!downtime.enabled) return false
        if (downtime.daysOfWeek.isEmpty()) return false
        val start = downtime.startMinutes.coerceIn(0, 1439)
        val end = downtime.endMinutes.coerceIn(0, 1439)
        val current = minuteOfDay.coerceIn(0, 1439)

        if (start == end) {
            return downtime.daysOfWeek.contains(dayOfWeek)
        }
        return if (start < end) {
            // Finestra nello stesso giorno (es. 14:00 -> 16:00)
            downtime.daysOfWeek.contains(dayOfWeek) && current >= start && current < end
        } else {
            // Finestra notturna (es. 21:00 -> 07:30)
            val prevDay = if (dayOfWeek == 1) 7 else dayOfWeek - 1
            (downtime.daysOfWeek.contains(dayOfWeek) && current >= start) ||
                (downtime.daysOfWeek.contains(prevDay) && current < end)
        }
    }

    /**
     * Computes today's effective totals by combining server totals for [dayKey]
     * with ONLY unsynced local deltas for [dayKey] (avoiding double counting).
     */
    fun computeEffectiveTotals(
        config: FamilyConfig,
        dayKey: String,
        dayOfWeek: Int,
        remoteTotals: RemoteTotals?,
        unsyncedLocalDeltas: List<UsageDelta>,
        localDeviceId: String = "local"
    ): DailySummary {
        val pkgToCategory = mutableMapOf<String, CategoryRule>()
        for (cat in config.categories) {
            for (pkg in cat.packages) {
                pkgToCategory.putIfAbsent(pkg, cat)
            }
        }

        val packageSeconds = mutableMapOf<String, Int>()
        val deviceSeconds = mutableMapOf<String, Int>()

        if (remoteTotals != null && remoteTotals.dayKey == dayKey) {
            for ((pkg, secs) in remoteTotals.byPackageSeconds) {
                if (secs > 0) packageSeconds[pkg] = (packageSeconds[pkg] ?: 0) + secs
            }
            for ((devId, secs) in remoteTotals.byDeviceSeconds) {
                if (secs > 0) deviceSeconds[devId] = (deviceSeconds[devId] ?: 0) + secs
            }
        }

        for (delta in unsyncedLocalDeltas) {
            if (delta.synced || delta.dayKey != dayKey || delta.seconds <= 0) continue
            packageSeconds[delta.packageName] = (packageSeconds[delta.packageName] ?: 0) + delta.seconds
            deviceSeconds[localDeviceId] = (deviceSeconds[localDeviceId] ?: 0) + delta.seconds
        }

        val totalSeconds = packageSeconds.values.sum()
        val categorySeconds = mutableMapOf<String, Int>()
        for (cat in config.categories) {
            categorySeconds[cat.id] = 0
        }
        for ((pkg, secs) in packageSeconds) {
            val cat = findCategoryForPackage(config, pkg)
            if (cat != null) {
                categorySeconds[cat.id] = (categorySeconds[cat.id] ?: 0) + secs
            }
        }

        val globalLimitMin = effectiveGlobalLimitMinutes(config, dayKey)
        val globalLimitSec = globalLimitMin?.times(60)
        val globalExtraSec = max(0, (config.dailyAdjustments[dayKey]?.extraGlobalMinutes ?: 0) * 60)
        val globalRemainingSec = globalLimitSec?.let { max(0, it - totalSeconds) }
        val globalBlocked = globalLimitSec != null && totalSeconds >= globalLimitSec

        val currentDeviceUsedSec = deviceSeconds[localDeviceId] ?: 0
        val currentDeviceLimitSec = effectiveDeviceLimitMinutes(config, localDeviceId, dayKey, dayOfWeek)?.times(60)
        val currentDeviceExtraSec = max(0, (config.dailyAdjustments[dayKey]?.extraByDeviceMinutes?.get(localDeviceId) ?: 0) * 60)
        val currentDeviceRemainingSec = currentDeviceLimitSec?.let { max(0, it - currentDeviceUsedSec) }
        val currentDeviceBlocked = currentDeviceLimitSec != null && currentDeviceUsedSec >= currentDeviceLimitSec

        val warningThresholdSec = max(1, config.warningThresholdMinutes) * 60
        val byCategory = linkedMapOf<String, CategoryTotal>()
        val blockedCategories = mutableSetOf<String>()
        val blockedPackages = mutableSetOf<String>()

        for (cat in config.categories) {
            val used = categorySeconds[cat.id] ?: 0
            val limitMin = effectiveCategoryLimitMinutes(cat, config, dayKey, dayOfWeek)
            val limitSec = limitMin?.times(60)
            val extraSec = max(0, (config.dailyAdjustments[dayKey]?.extraByCategoryMinutes?.get(cat.id) ?: 0) * 60)
            val remainingSec = limitSec?.let { max(0, it - used) }
            val blocked = cat.enabled && limitSec != null && used >= limitSec
            val warning = cat.enabled && limitSec != null && !blocked && remainingSec != null && remainingSec <= warningThresholdSec

            byCategory[cat.id] = CategoryTotal(
                categoryId = cat.id,
                name = cat.name,
                icon = cat.icon,
                colorHex = cat.colorHex,
                enabled = cat.enabled,
                usedSeconds = used,
                limitSeconds = limitSec,
                extraSeconds = extraSec,
                remainingSeconds = remainingSec,
                blocked = blocked,
                warning = warning
            )
            if (blocked) {
                blockedCategories.add(cat.id)
                blockedPackages.addAll(cat.packages)
            }
        }

        val allPackages = (packageSeconds.keys + config.appOverrides.keys + pkgToCategory.keys).toSet()
        val byPackage = mutableMapOf<String, PackageTotal>()
        for (pkg in allPackages) {
            val used = packageSeconds[pkg] ?: 0
            val overrideLimitSec = config.appOverrides[pkg]?.let { max(0, it * 60) }
            val cat = findCategoryForPackage(config, pkg)
            val catBlocked = cat != null && blockedCategories.contains(cat.id)
            val appBlocked = overrideLimitSec != null && used >= overrideLimitSec
            val managed = cat != null || overrideLimitSec != null
            val blocked = appBlocked || catBlocked || ((globalBlocked || currentDeviceBlocked) && managed)
            if (blocked) blockedPackages.add(pkg)
            byPackage[pkg] = PackageTotal(
                packageName = pkg,
                categoryId = cat?.id,
                usedSeconds = used,
                limitSeconds = overrideLimitSec,
                blocked = blocked
            )
        }

        return DailySummary(
            dayKey = dayKey,
            totalSeconds = totalSeconds,
            globalLimitSeconds = globalLimitSec,
            globalExtraSeconds = globalExtraSec,
            globalRemainingSeconds = globalRemainingSec,
            globalBlocked = globalBlocked,
            currentDeviceId = localDeviceId,
            currentDeviceUsedSeconds = currentDeviceUsedSec,
            currentDeviceLimitSeconds = currentDeviceLimitSec,
            currentDeviceExtraSeconds = currentDeviceExtraSec,
            currentDeviceRemainingSeconds = currentDeviceRemainingSec,
            currentDeviceBlocked = currentDeviceBlocked,
            byCategory = byCategory,
            byPackage = byPackage,
            byDeviceSeconds = deviceSeconds,
            blockedCategories = blockedCategories,
            blockedPackages = blockedPackages
        )
    }

    fun evaluatePackage(
        packageName: String,
        config: FamilyConfig,
        summary: DailySummary,
        dayOfWeek: Int,
        minuteOfDay: Int,
        selfPackageName: String = "it.mereu.tempofamiglia"
    ): BlockDecision {
        if (isExemptPackage(packageName, selfPackageName)) {
            return BlockDecision(blocked = false, packageName = packageName)
        }
        val category = findCategoryForPackage(config, packageName)
        val hasOverride = config.appOverrides.containsKey(packageName)

        // Downtime blocks non-exempt apps (if downtime is enabled)
        if (isInDowntime(config.downtime, dayOfWeek, minuteOfDay)) {
            val exempt = category != null && config.downtime.exemptCategoryIds.contains(category.id)
            if (!exempt) {
                return BlockDecision(
                    blocked = true,
                    reason = BlockReason.DOWNTIME,
                    title = "Orario di riposo",
                    message = "È l'orario di riposo (${formatMinutesOfDay(config.downtime.startMinutes)}–${formatMinutesOfDay(config.downtime.endMinutes)}). Riprendiamo più tardi!",
                    packageName = packageName,
                    categoryId = category?.id,
                    categoryName = category?.name
                )
            }
        }

        // Only managed apps (in a category or with an app override) are subject to time limits
        if (category == null && !hasOverride) {
            return BlockDecision(blocked = false, packageName = packageName)
        }

        val warningThresholdSec = max(1, config.warningThresholdMinutes) * 60

        // 1. Global daily limit (sum across all devices)
        if (summary.globalBlocked && summary.globalLimitSeconds != null) {
            return BlockDecision(
                blocked = true,
                reason = BlockReason.GLOBAL_LIMIT,
                title = "Limite totale raggiunto",
                message = "Hai usato tutto il tempo giornaliero totale condiviso su tutti i dispositivi.",
                packageName = packageName,
                categoryId = category?.id,
                categoryName = category?.name,
                usedSeconds = summary.totalSeconds,
                limitSeconds = summary.globalLimitSeconds,
                remainingSeconds = 0
            )
        }

        // 1b. Per-device daily limit (only blocks THIS device)
        if (summary.currentDeviceBlocked && summary.currentDeviceLimitSeconds != null) {
            return BlockDecision(
                blocked = true,
                reason = BlockReason.DEVICE_LIMIT,
                title = "Limite di questo dispositivo raggiunto",
                message = "Hai usato tutto il tempo giornaliero consentito su questo dispositivo.",
                packageName = packageName,
                categoryId = category?.id,
                categoryName = category?.name,
                usedSeconds = summary.currentDeviceUsedSeconds,
                limitSeconds = summary.currentDeviceLimitSeconds,
                remainingSeconds = 0
            )
        }

        // 2. Category limit
        if (category != null && category.enabled) {
            val catTotal = summary.byCategory[category.id]
            if (catTotal != null && catTotal.blocked && catTotal.limitSeconds != null) {
                return BlockDecision(
                    blocked = true,
                    reason = BlockReason.CATEGORY_LIMIT,
                    title = "Tempo ${category.name} finito",
                    message = "Hai raggiunto il limite giornaliero di ${category.name} condiviso tra tutti i dispositivi.",
                    packageName = packageName,
                    categoryId = category.id,
                    categoryName = category.name,
                    usedSeconds = catTotal.usedSeconds,
                    limitSeconds = catTotal.limitSeconds,
                    remainingSeconds = 0
                )
            }
        }

        // 3. Per-app override limit
        val pkgTotal = summary.byPackage[packageName]
        if (pkgTotal != null && pkgTotal.limitSeconds != null && pkgTotal.usedSeconds >= pkgTotal.limitSeconds) {
            return BlockDecision(
                blocked = true,
                reason = BlockReason.APP_LIMIT,
                title = "Limite app raggiunto",
                message = "Hai usato tutto il tempo disponibile per questa app oggi.",
                packageName = packageName,
                categoryId = category?.id,
                categoryName = category?.name,
                usedSeconds = pkgTotal.usedSeconds,
                limitSeconds = pkgTotal.limitSeconds,
                remainingSeconds = 0
            )
        }

        // Not blocked: compute tightest remaining & warning
        val catTotal = category?.let { summary.byCategory[it.id] }
        val candidates = listOfNotNull(
            summary.globalRemainingSeconds,
            summary.currentDeviceRemainingSeconds,
            catTotal?.remainingSeconds,
            pkgTotal?.limitSeconds?.let { max(0, it - pkgTotal.usedSeconds) }
        )
        val minRemaining = candidates.minOrNull()
        val warning = minRemaining != null && minRemaining <= warningThresholdSec
        return BlockDecision(
            blocked = false,
            packageName = packageName,
            categoryId = category?.id,
            categoryName = category?.name,
            usedSeconds = catTotal?.usedSeconds ?: (pkgTotal?.usedSeconds ?: 0),
            limitSeconds = catTotal?.limitSeconds ?: pkgTotal?.limitSeconds,
            remainingSeconds = minRemaining,
            warning = warning
        )
    }

    /**
     * Deterministic Last-Write-Wins conflict resolution matching the Node server.
     * Returns true if [incoming] should replace [current].
     */
    fun shouldAcceptIncomingConfig(current: FamilyConfig, incoming: FamilyConfig): Boolean {
        if (incoming.updatedAtMs > current.updatedAtMs) return true
        if (incoming.updatedAtMs < current.updatedAtMs) return false
        return incoming.updatedByDeviceId >= current.updatedByDeviceId
    }

    fun resolveConfigConflict(local: FamilyConfig, remote: FamilyConfig): FamilyConfig =
        if (shouldAcceptIncomingConfig(local, remote)) remote else local

    fun formatDuration(seconds: Int): String {
        val safe = max(0, seconds)
        val totalMin = safe / 60
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            totalMin > 0 -> "${totalMin}m"
            safe > 0 -> "<1m"
            else -> "0m"
        }
    }

    fun formatMinutesOfDay(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 1439)
        val h = clamped / 60
        val m = clamped % 60
        return "%02d:%02d".format(h, m)
    }

    fun dayShortLabel(isoDay: Int): String = when (isoDay) {
        1 -> "L"
        2 -> "M"
        3 -> "M"
        4 -> "G"
        5 -> "V"
        6 -> "S"
        7 -> "D"
        else -> "?"
    }

    fun dayFullLabel(isoDay: Int): String = when (isoDay) {
        1 -> "Lunedì"
        2 -> "Martedì"
        3 -> "Mercoledì"
        4 -> "Giovedì"
        5 -> "Venerdì"
        6 -> "Sabato"
        7 -> "Domenica"
        else -> ""
    }
}

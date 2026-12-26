package it.mereu.tempofamiglia.domain

import kotlin.math.max

object LimitEngine {

    private val KNOWN_LAUNCHER_PREFIXES = listOf(
        "com.android.launcher",
        "com.android.launcher2",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.sec.android.app.launcher",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.huawei.android.launcher",
        "com.hihonor.android.launcher",
        "com.oppo.launcher",
        "com.coloros.launcher",
        "com.oneplus.launcher",
        "net.oneplus.launcher",
        "com.motorola.launcher3",
        "com.nothing.launcher",
        "com.sonyericsson.home",
        "com.asus.launcher",
        "com.lge.launcher2",
        "com.lge.launcher3",
        "com.vivo.launcher",
        "com.bbk.launcher2",
        "com.realme.launcher",
        "com.transsion.XOSLauncher",
        "com.transsion.hilauncher",
        "org.lineageos.trebuchet",
        "com.teslacoilsw.launcher",
        "ch.deletescape.lawnchair",
        "app.lawnchair",
        "com.microsoft.launcher",
        "com.actionlauncher.playstore",
        "ginlemon.flowerfree",
        "com.niagara.launcher",
        "bitpit.launcher"
    )

    private val NON_INTERACTIVE_SYSTEM_UI_PREFIXES = listOf(
        "android",
        "com.android.systemui",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.inputmethod",
        "com.google.android.inputmethod",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey",
        "com.android.keyguard",
        "com.android.wallpaper"
    )

    private val SAFETY_NEVER_BLOCK_PREFIXES = listOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.android.incallui",
        "com.android.dialer",
        "com.samsung.android.dialer",
        "com.google.android.dialer",
        "com.android.emergency",
        "com.google.android.apps.kids"
    )

    private fun matchesPrefix(packageName: String, prefixes: List<String>): Boolean =
        prefixes.any { packageName == it || packageName.startsWith("$it.") }

    fun isLauncherPackage(packageName: String, launcherPackages: Set<String> = emptySet()): Boolean {
        if (packageName.isBlank()) return false
        if (packageName in launcherPackages) return true
        return matchesPrefix(packageName, KNOWN_LAUNCHER_PREFIXES)
    }

    fun isNonInteractiveSystemUi(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return matchesPrefix(packageName, NON_INTERACTIVE_SYSTEM_UI_PREFIXES)
    }

    /**
     * Determina se un'app in primo piano deve essere conteggiata nel tempo totale e dispositivo.
     * Include TUTTE le app (categorizzate, senza categoria, nuove e sempre libere), tranne:
     * Tempo Famiglia stessa, home/launcher e system UI non interattiva.
     */
    fun isUsageTrackedPackage(
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isBlank()) return false
        if (packageName == selfPackageName) return false
        if (isLauncherPackage(packageName, launcherPackages)) return false
        if (isNonInteractiveSystemUi(packageName)) return false
        return true
    }

    fun isExemptPackage(
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isBlank()) return true
        if (packageName == selfPackageName) return true
        if (isLauncherPackage(packageName, launcherPackages)) return true
        if (isNonInteractiveSystemUi(packageName)) return true
        return matchesPrefix(packageName, SAFETY_NEVER_BLOCK_PREFIXES)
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
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): ResolvedCategory {
        val explicit = config.categories.firstOrNull { it.packages.contains(packageName) }
        if (explicit != null) return ResolvedCategory(explicit, CategoryAssignmentSource.EXPLICIT)
        if (isExemptPackage(packageName, selfPackageName, launcherPackages)) return ResolvedCategory(null, CategoryAssignmentSource.NONE)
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
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): CategoryRule? {
        val resolved = resolveCategoryStatus(config, packageName, selfPackageName, launcherPackages)
        return when (resolved.source) {
            CategoryAssignmentSource.EXPLICIT, CategoryAssignmentSource.DEFAULT -> resolved.category
            CategoryAssignmentSource.DEFAULT_DISABLED,
            CategoryAssignmentSource.EXEMPT,
            CategoryAssignmentSource.NONE -> null
        }
    }

    fun isManagedPackage(config: FamilyConfig, packageName: String): Boolean =
        findCategoryForPackage(config, packageName) != null || config.appOverrides.containsKey(packageName)

    fun hasCustomDeviceExemptions(config: FamilyConfig, deviceId: String): Boolean =
        config.deviceExemptionsByDevice.containsKey(deviceId)

    fun effectiveDeviceExemptions(config: FamilyConfig, deviceId: String): LimitExemptions =
        config.deviceExemptionsByDevice[deviceId]
            ?: if (config.deviceExemptionsByDevice.containsKey(deviceId)) {
                LimitExemptions()
            } else {
                LimitExemptions(
                    categoryIds = config.deviceExemptCategoryIds,
                    packages = config.deviceExemptPackages
                )
            }

    fun isDeviceExemptFromGlobalLimit(config: FamilyConfig, deviceId: String): Boolean =
        deviceId.isNotBlank() && config.globalExemptDeviceIds.contains(deviceId)

    fun isPackageExemptFromCategoryLimit(
        config: FamilyConfig,
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): Boolean {
        if (isExemptPackage(packageName, selfPackageName, launcherPackages)) return true
        if (config.exemptPackages.contains(packageName)) return true
        return config.categoryExemptPackages.contains(packageName)
    }

    fun isPackageExemptFromGlobalLimit(
        config: FamilyConfig,
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): Boolean {
        if (isExemptPackage(packageName, selfPackageName, launcherPackages)) return true
        if (config.exemptPackages.contains(packageName)) return true
        if (config.globalExemptPackages.contains(packageName)) return true
        val cat = findCategoryForPackage(config, packageName, selfPackageName, launcherPackages)
        return cat != null && config.globalExemptCategoryIds.contains(cat.id)
    }

    fun isPackageExemptFromDeviceLimit(
        config: FamilyConfig,
        deviceId: String,
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): Boolean {
        if (isExemptPackage(packageName, selfPackageName, launcherPackages)) return true
        if (config.exemptPackages.contains(packageName)) return true
        val exemptions = effectiveDeviceExemptions(config, deviceId)
        if (exemptions.packages.contains(packageName)) return true
        val cat = findCategoryForPackage(config, packageName, selfPackageName, launcherPackages)
        return cat != null && exemptions.categoryIds.contains(cat.id)
    }

    fun isPackageExemptFromDowntime(
        config: FamilyConfig,
        packageName: String,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): Boolean {
        if (isExemptPackage(packageName, selfPackageName, launcherPackages)) return true
        if (config.exemptPackages.contains(packageName)) return true
        if (config.downtime.exemptPackages.contains(packageName)) return true
        val cat = findCategoryForPackage(config, packageName, selfPackageName, launcherPackages)
        return cat != null && config.downtime.exemptCategoryIds.contains(cat.id)
    }

    fun effectiveCategoryLimitMinutes(
        category: CategoryRule,
        config: FamilyConfig,
        dayKey: String,
        dayOfWeek: Int
    ): Int? {
        if (!category.enabled) return null
        val rawBase = if (category.perDayLimits.containsKey(dayOfWeek)) {
            category.perDayLimits[dayOfWeek]
        } else {
            category.dailyLimitMinutes
        }
        val base = LimitSliderPolicy.normalizeStoredLimit(rawBase) ?: return null
        val extra = config.dailyAdjustments[dayKey]?.extraByCategoryMinutes?.get(category.id) ?: 0
        return max(0, base + extra)
    }

    fun effectiveGlobalLimitMinutes(config: FamilyConfig, dayKey: String): Int? {
        val base = LimitSliderPolicy.normalizeStoredLimit(config.globalDailyLimitMinutes) ?: return null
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
        val rawBase = if (config.deviceLimitOverrides.containsKey(deviceId)) {
            config.deviceLimitOverrides[deviceId]
        } else if (config.devicePerDayLimits.containsKey(dayOfWeek)) {
            config.devicePerDayLimits[dayOfWeek]
        } else {
            config.deviceDailyLimitMinutes
        }
        val base = LimitSliderPolicy.normalizeStoredLimit(rawBase) ?: return null
        val extra = config.dailyAdjustments[dayKey]?.extraByDeviceMinutes?.get(deviceId) ?: 0
        return max(0, base + extra)
    }

    fun resolveDeviceLimit(
        config: FamilyConfig,
        deviceId: String,
        mode: DeviceLimitMode,
        dayKey: String,
        dayOfWeek: Int
    ): ResolvedDeviceLimit {
        val extra = config.dailyAdjustments[dayKey]?.extraByDeviceMinutes?.get(deviceId) ?: 0
        val effectiveGlobal = effectiveGlobalLimitMinutes(config, dayKey)
        return when (mode) {
            is DeviceLimitMode.Default -> {
                val hasPerDay = config.devicePerDayLimits.containsKey(dayOfWeek)
                val rawBase = if (hasPerDay) config.devicePerDayLimits[dayOfWeek] else config.deviceDailyLimitMinutes
                val base = LimitSliderPolicy.normalizeStoredLimit(rawBase)
                when {
                    base != null && hasPerDay -> ResolvedDeviceLimit(
                        effectiveDeviceMinutes = max(0, base + extra),
                        baseDeviceMinutes = base,
                        extraDeviceMinutes = extra,
                        effectiveGlobalMinutes = effectiveGlobal,
                        source = DeviceLimitSource.GENERAL_DEVICE_PER_DAY
                    )
                    base != null -> ResolvedDeviceLimit(
                        effectiveDeviceMinutes = max(0, base + extra),
                        baseDeviceMinutes = base,
                        extraDeviceMinutes = extra,
                        effectiveGlobalMinutes = effectiveGlobal,
                        source = DeviceLimitSource.GENERAL_DEVICE_DEFAULT
                    )
                    effectiveGlobal != null -> ResolvedDeviceLimit(
                        effectiveDeviceMinutes = null,
                        baseDeviceMinutes = null,
                        extraDeviceMinutes = extra,
                        effectiveGlobalMinutes = effectiveGlobal,
                        source = DeviceLimitSource.GENERAL_GLOBAL_FALLBACK
                    )
                    else -> ResolvedDeviceLimit(
                        effectiveDeviceMinutes = null,
                        baseDeviceMinutes = null,
                        extraDeviceMinutes = extra,
                        effectiveGlobalMinutes = null,
                        source = DeviceLimitSource.GENERAL_UNLIMITED
                    )
                }
            }
            is DeviceLimitMode.Minutes -> {
                val base = LimitSliderPolicy.normalizeStoredLimit(mode.minutes)
                if (base == null) {
                    ResolvedDeviceLimit(
                        effectiveDeviceMinutes = null,
                        baseDeviceMinutes = null,
                        extraDeviceMinutes = extra,
                        effectiveGlobalMinutes = effectiveGlobal,
                        source = DeviceLimitSource.UNLIMITED_DEVICE
                    )
                } else {
                    ResolvedDeviceLimit(
                        effectiveDeviceMinutes = max(0, base + extra),
                        baseDeviceMinutes = base,
                        extraDeviceMinutes = extra,
                        effectiveGlobalMinutes = effectiveGlobal,
                        source = DeviceLimitSource.CUSTOM_DEVICE
                    )
                }
            }
            is DeviceLimitMode.Unlimited -> ResolvedDeviceLimit(
                effectiveDeviceMinutes = null,
                baseDeviceMinutes = null,
                extraDeviceMinutes = extra,
                effectiveGlobalMinutes = effectiveGlobal,
                source = DeviceLimitSource.UNLIMITED_DEVICE
            )
        }
    }

    fun resolveDeviceLimit(
        config: FamilyConfig,
        deviceId: String,
        dayKey: String,
        dayOfWeek: Int
    ): ResolvedDeviceLimit {
        val overrideVal = config.deviceLimitOverrides[deviceId]
        val mode = when {
            !config.deviceLimitOverrides.containsKey(deviceId) -> DeviceLimitMode.Default
            LimitSliderPolicy.normalizeStoredLimit(overrideVal) == null -> DeviceLimitMode.Unlimited
            else -> DeviceLimitMode.Minutes(LimitSliderPolicy.normalizeStoredLimit(overrideVal)!!)
        }
        return resolveDeviceLimit(config, deviceId, mode, dayKey, dayOfWeek)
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
        localDeviceId: String = "local",
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): DailySummary {
        val pkgToCategory = mutableMapOf<String, CategoryRule>()
        for (cat in config.categories) {
            for (pkg in cat.packages) {
                pkgToCategory.putIfAbsent(pkg, cat)
            }
        }

        val packageSeconds = mutableMapOf<String, Int>()
        val deviceSeconds = mutableMapOf<String, Int>()
        val deviceCountedSeconds = mutableMapOf<String, Int>()

        if (remoteTotals != null && remoteTotals.dayKey == dayKey) {
            for ((pkg, secs) in remoteTotals.byPackageSeconds) {
                if (secs > 0) packageSeconds[pkg] = (packageSeconds[pkg] ?: 0) + secs
            }
            for ((devId, secs) in remoteTotals.byDeviceSeconds) {
                if (secs > 0) deviceSeconds[devId] = (deviceSeconds[devId] ?: 0) + secs
            }
            val remoteDeviceIds = remoteTotals.byDeviceSeconds.keys + remoteTotals.byDevicePackageSeconds.keys
            for (devId in remoteDeviceIds) {
                val counted = if (remoteTotals.byDevicePackageSeconds.containsKey(devId)) {
                    val pkgMap = remoteTotals.byDevicePackageSeconds[devId].orEmpty()
                    var sum = 0
                    for ((pkg, secs) in pkgMap) {
                        if (secs > 0 && !isPackageExemptFromDeviceLimit(config, devId, pkg, selfPackageName, launcherPackages)) {
                            sum += secs
                        }
                    }
                    sum
                } else {
                    val raw = max(0, remoteTotals.byDeviceSeconds[devId] ?: 0)
                    val catMap = remoteTotals.byDeviceCategorySeconds[devId]
                    if (catMap != null) {
                        val exemptCats = effectiveDeviceExemptions(config, devId).categoryIds
                        var excluded = 0
                        for ((catId, secs) in catMap) {
                            if (secs > 0 && exemptCats.contains(catId)) {
                                excluded += secs
                            }
                        }
                        max(0, raw - excluded)
                    } else {
                        raw
                    }
                }
                if (counted > 0 || remoteTotals.byDeviceSeconds.containsKey(devId)) {
                    deviceCountedSeconds[devId] = (deviceCountedSeconds[devId] ?: 0) + counted
                }
            }
        }

        for (delta in unsyncedLocalDeltas) {
            if (delta.synced || delta.dayKey != dayKey || delta.seconds <= 0) continue
            packageSeconds[delta.packageName] = (packageSeconds[delta.packageName] ?: 0) + delta.seconds
            deviceSeconds[localDeviceId] = (deviceSeconds[localDeviceId] ?: 0) + delta.seconds
            if (!isPackageExemptFromDeviceLimit(config, localDeviceId, delta.packageName, selfPackageName, launcherPackages)) {
                deviceCountedSeconds[localDeviceId] = (deviceCountedSeconds[localDeviceId] ?: 0) + delta.seconds
            }
        }

        val totalSeconds = packageSeconds.values.sum()
        var globalCountedSeconds = 0
        if (remoteTotals != null && remoteTotals.dayKey == dayKey) {
            if (remoteTotals.byDevicePackageSeconds.isNotEmpty()) {
                for ((devId, pkgMap) in remoteTotals.byDevicePackageSeconds) {
                    if (isDeviceExemptFromGlobalLimit(config, devId)) continue
                    for ((pkg, secs) in pkgMap) {
                        if (secs > 0 && !isPackageExemptFromGlobalLimit(config, pkg, selfPackageName, launcherPackages)) {
                            globalCountedSeconds += secs
                        }
                    }
                }
            } else {
                for ((pkg, secs) in remoteTotals.byPackageSeconds) {
                    if (secs > 0 && !isPackageExemptFromGlobalLimit(config, pkg, selfPackageName, launcherPackages)) {
                        globalCountedSeconds += secs
                    }
                }
                if (config.globalExemptDeviceIds.isNotEmpty() && remoteTotals.byDeviceSeconds.isNotEmpty()) {
                    var excludedDevSecs = 0
                    for (devId in config.globalExemptDeviceIds) {
                        excludedDevSecs += max(0, remoteTotals.byDeviceSeconds[devId] ?: 0)
                    }
                    globalCountedSeconds = max(0, globalCountedSeconds - excludedDevSecs)
                }
            }
        }
        for (delta in unsyncedLocalDeltas) {
            if (delta.synced || delta.dayKey != dayKey || delta.seconds <= 0) continue
            if (!isDeviceExemptFromGlobalLimit(config, localDeviceId) &&
                !isPackageExemptFromGlobalLimit(config, delta.packageName, selfPackageName, launcherPackages)
            ) {
                globalCountedSeconds += delta.seconds
            }
        }

        var uncategorizedSeconds = 0
        val categorySeconds = mutableMapOf<String, Int>()
        val categoryCountedSeconds = mutableMapOf<String, Int>()
        for (cat in config.categories) {
            categorySeconds[cat.id] = 0
            categoryCountedSeconds[cat.id] = 0
        }
        for ((pkg, secs) in packageSeconds) {
            val cat = findCategoryForPackage(config, pkg, selfPackageName, launcherPackages)
            if (cat != null) {
                categorySeconds[cat.id] = (categorySeconds[cat.id] ?: 0) + secs
                if (secs > 0 && !isPackageExemptFromCategoryLimit(config, pkg, selfPackageName, launcherPackages)) {
                    categoryCountedSeconds[cat.id] = (categoryCountedSeconds[cat.id] ?: 0) + secs
                }
            } else if (secs > 0) {
                uncategorizedSeconds += secs
            }
        }

        val globalLimitMin = effectiveGlobalLimitMinutes(config, dayKey)
        val globalLimitSec = globalLimitMin?.times(60)
        val globalExtraSec = max(0, (config.dailyAdjustments[dayKey]?.extraGlobalMinutes ?: 0) * 60)
        val globalRemainingSec = globalLimitSec?.let { max(0, it - globalCountedSeconds) }
        val globalBlocked = globalLimitSec != null && globalCountedSeconds >= globalLimitSec

        val currentDeviceUsedSec = deviceSeconds[localDeviceId] ?: 0
        val currentDeviceCountedSec = deviceCountedSeconds[localDeviceId] ?: 0
        val currentDeviceLimitSec = effectiveDeviceLimitMinutes(config, localDeviceId, dayKey, dayOfWeek)?.times(60)
        val currentDeviceExtraSec = max(0, (config.dailyAdjustments[dayKey]?.extraByDeviceMinutes?.get(localDeviceId) ?: 0) * 60)
        val currentDeviceRemainingSec = currentDeviceLimitSec?.let { max(0, it - currentDeviceCountedSec) }
        val currentDeviceBlocked = currentDeviceLimitSec != null && currentDeviceCountedSec >= currentDeviceLimitSec

        val warningThresholdSec = max(1, config.warningThresholdMinutes) * 60
        val byCategory = linkedMapOf<String, CategoryTotal>()
        val blockedCategories = mutableSetOf<String>()
        val blockedPackages = mutableSetOf<String>()

        for (cat in config.categories) {
            val used = categorySeconds[cat.id] ?: 0
            val counted = categoryCountedSeconds[cat.id] ?: 0
            val limitMin = effectiveCategoryLimitMinutes(cat, config, dayKey, dayOfWeek)
            val limitSec = limitMin?.times(60)
            val extraSec = max(0, (config.dailyAdjustments[dayKey]?.extraByCategoryMinutes?.get(cat.id) ?: 0) * 60)
            val remainingSec = limitSec?.let { max(0, it - counted) }
            val blocked = cat.enabled && limitSec != null && counted >= limitSec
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
                warning = warning,
                countedSeconds = counted
            )
            if (blocked) {
                blockedCategories.add(cat.id)
                blockedPackages.addAll(
                    cat.packages.filterNot { isPackageExemptFromCategoryLimit(config, it, selfPackageName, launcherPackages) }
                )
            }
        }

        val allPackages = (packageSeconds.keys + config.appOverrides.keys + pkgToCategory.keys).toSet()
        val byPackage = mutableMapOf<String, PackageTotal>()
        for (pkg in allPackages) {
            val used = packageSeconds[pkg] ?: 0
            val overrideLimitSec = LimitSliderPolicy.normalizeStoredLimit(config.appOverrides[pkg])?.times(60)
            val cat = findCategoryForPackage(config, pkg, selfPackageName, launcherPackages)
            val catBlocked = cat != null && blockedCategories.contains(cat.id)
            val appBlocked = overrideLimitSec != null && used >= overrideLimitSec
            val systemExempt = isExemptPackage(pkg, selfPackageName, launcherPackages)
            val exemptFromCategory = isPackageExemptFromCategoryLimit(config, pkg, selfPackageName, launcherPackages)
            val exemptFromGlobal = isDeviceExemptFromGlobalLimit(config, localDeviceId) ||
                isPackageExemptFromGlobalLimit(config, pkg, selfPackageName, launcherPackages)
            val exemptFromDevice = isPackageExemptFromDeviceLimit(config, localDeviceId, pkg, selfPackageName, launcherPackages)
            val blocked = !systemExempt && (
                appBlocked ||
                    (catBlocked && !exemptFromCategory) ||
                    (globalBlocked && !exemptFromGlobal) ||
                    (currentDeviceBlocked && !exemptFromDevice)
                )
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
            blockedPackages = blockedPackages,
            globalCountedSeconds = globalCountedSeconds,
            currentDeviceCountedSeconds = currentDeviceCountedSec,
            byDeviceCountedSeconds = deviceCountedSeconds,
            uncategorizedSeconds = uncategorizedSeconds
        )
    }

    fun evaluatePackage(
        packageName: String,
        config: FamilyConfig,
        summary: DailySummary,
        dayOfWeek: Int,
        minuteOfDay: Int,
        selfPackageName: String = "it.mereu.tempofamiglia",
        launcherPackages: Set<String> = emptySet()
    ): BlockDecision {
        if (isExemptPackage(packageName, selfPackageName, launcherPackages)) {
            return BlockDecision(blocked = false, packageName = packageName)
        }
        val category = findCategoryForPackage(config, packageName, selfPackageName, launcherPackages)

        // Downtime blocks non-exempt apps (if downtime is enabled)
        if (isInDowntime(config.downtime, dayOfWeek, minuteOfDay)) {
            if (!isPackageExemptFromDowntime(config, packageName, selfPackageName, launcherPackages)) {
                return BlockDecision(
                    blocked = true,
                    reason = BlockReason.DOWNTIME,
                    title = "Orario di riposo",
                    message = "È l'orario di riposo (${formatMinutesOfDay(config.downtime.startMinutes)}–${formatMinutesOfDay(config.downtime.endMinutes)}). Riprendiamo più tardi!",
                    packageName = packageName,
                    categoryId = category?.id,
                    categoryName = category?.name,
                    downtimeStartMinutes = config.downtime.startMinutes,
                    downtimeEndMinutes = config.downtime.endMinutes
                )
            }
        }

        val exemptFromGlobal = isDeviceExemptFromGlobalLimit(config, summary.currentDeviceId) ||
            isPackageExemptFromGlobalLimit(config, packageName, selfPackageName, launcherPackages)
        val exemptFromDevice = isPackageExemptFromDeviceLimit(config, summary.currentDeviceId, packageName, selfPackageName, launcherPackages)
        val exemptFromCategory = isPackageExemptFromCategoryLimit(config, packageName, selfPackageName, launcherPackages)
        val warningThresholdSec = max(1, config.warningThresholdMinutes) * 60

        // 1. Global daily limit (sum across all devices)
        if (!exemptFromGlobal && summary.globalBlocked && summary.globalLimitSeconds != null) {
            return BlockDecision(
                blocked = true,
                reason = BlockReason.GLOBAL_LIMIT,
                title = "Limite totale raggiunto",
                message = "Hai usato tutto il tempo giornaliero totale condiviso su tutti i dispositivi.",
                packageName = packageName,
                categoryId = category?.id,
                categoryName = category?.name,
                usedSeconds = summary.globalCountedSeconds,
                limitSeconds = summary.globalLimitSeconds,
                remainingSeconds = 0
            )
        }

        // 1b. Per-device daily limit (only blocks THIS device)
        if (!exemptFromDevice && summary.currentDeviceBlocked && summary.currentDeviceLimitSeconds != null) {
            return BlockDecision(
                blocked = true,
                reason = BlockReason.DEVICE_LIMIT,
                title = "Limite di questo dispositivo raggiunto",
                message = "Hai usato tutto il tempo giornaliero consentito su questo dispositivo.",
                packageName = packageName,
                categoryId = category?.id,
                categoryName = category?.name,
                usedSeconds = summary.currentDeviceCountedSeconds,
                limitSeconds = summary.currentDeviceLimitSeconds,
                remainingSeconds = 0
            )
        }

        // 2. Category limit
        if (category != null && category.enabled && !exemptFromCategory) {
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
                    usedSeconds = catTotal.countedSeconds,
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
            if (!exemptFromGlobal) summary.globalRemainingSeconds else null,
            if (!exemptFromDevice) summary.currentDeviceRemainingSeconds else null,
            if (!exemptFromCategory) catTotal?.remainingSeconds else null,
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

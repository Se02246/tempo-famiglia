package it.mereu.tempofamiglia.domain

import kotlin.math.max

object ConfigMutations {

    private fun touch(config: FamilyConfig, nowMs: Long, deviceId: String): FamilyConfig =
        config.copy(
            updatedAtMs = max(nowMs, config.updatedAtMs + 1L),
            updatedByDeviceId = deviceId
        )

    fun upsertCategory(
        config: FamilyConfig,
        category: CategoryRule,
        nowMs: Long,
        deviceId: String,
        exemptFromGlobal: Boolean? = null,
        exemptFromDevice: Boolean? = null
    ): FamilyConfig {
        val cleanedPkgs = category.packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cleaned = category.copy(
            name = category.name.trim().ifEmpty { "Categoria" },
            dailyLimitMinutes = LimitSliderPolicy.normalizeStoredLimit(category.dailyLimitMinutes),
            perDayLimits = category.perDayLimits
                .filterKeys { it in 1..7 }
                .mapValues { (_, v) -> LimitSliderPolicy.normalizeStoredLimit(v) },
            packages = cleanedPkgs
        )
        // Enforce 1 app in max 1 category: strip these packages from any other category
        val pkgSet = cleanedPkgs.toSet()
        val others = config.categories
            .filter { it.id != cleaned.id }
            .map { other -> other.copy(packages = other.packages.filterNot { it in pkgSet }) }

        val idx = config.categories.indexOfFirst { it.id == cleaned.id }
        val nextList = if (idx >= 0) {
            val mutable = others.toMutableList()
            mutable.add(idx.coerceAtMost(mutable.size), cleaned)
            mutable
        } else {
            others + cleaned
        }
        val nextExemptPackages = config.exemptPackages - pkgSet
        val nextGlobalExemptCats = when (exemptFromGlobal) {
            true -> config.globalExemptCategoryIds + cleaned.id
            false -> config.globalExemptCategoryIds - cleaned.id
            null -> config.globalExemptCategoryIds
        }
        val nextDeviceExemptCats = when (exemptFromDevice) {
            true -> config.deviceExemptCategoryIds + cleaned.id
            false -> config.deviceExemptCategoryIds - cleaned.id
            null -> config.deviceExemptCategoryIds
        }
        return touch(
            config.copy(
                categories = nextList,
                exemptPackages = nextExemptPackages,
                globalExemptCategoryIds = nextGlobalExemptCats,
                deviceExemptCategoryIds = nextDeviceExemptCats
            ),
            nowMs,
            deviceId
        )
    }

    fun deleteCategory(
        config: FamilyConfig,
        categoryId: String,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val nextCategories = config.categories.filterNot { it.id == categoryId }
        val nextExempt = config.downtime.exemptCategoryIds - categoryId
        val nextDefault = if (config.defaultCategoryId == categoryId) null else config.defaultCategoryId
        val nextGlobalExemptCats = config.globalExemptCategoryIds - categoryId
        val nextDeviceExemptCats = config.deviceExemptCategoryIds - categoryId
        val nextByDeviceExemptions = config.deviceExemptionsByDevice.mapValues { (_, ex) ->
            if (categoryId in ex.categoryIds) ex.copy(categoryIds = ex.categoryIds - categoryId) else ex
        }
        return touch(
            config.copy(
                categories = nextCategories,
                defaultCategoryId = nextDefault,
                globalExemptCategoryIds = nextGlobalExemptCats,
                deviceExemptCategoryIds = nextDeviceExemptCats,
                deviceExemptionsByDevice = nextByDeviceExemptions,
                downtime = config.downtime.copy(exemptCategoryIds = nextExempt)
            ),
            nowMs,
            deviceId
        )
    }

    fun setDefaultCategory(
        config: FamilyConfig,
        categoryId: String?,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val valid = categoryId?.takeIf { id -> config.categories.any { it.id == id } }
        return touch(config.copy(defaultCategoryId = valid), nowMs, deviceId)
    }

    fun setAppAssignment(
        config: FamilyConfig,
        packageName: String,
        mode: AppAssignmentMode,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return config
        val strippedCats = config.categories.map { cat ->
            cat.copy(packages = cat.packages.filterNot { it == pkg })
        }
        return when (mode) {
            is AppAssignmentMode.Default -> touch(
                config.copy(
                    categories = strippedCats,
                    exemptPackages = config.exemptPackages - pkg
                ),
                nowMs,
                deviceId
            )
            is AppAssignmentMode.Exempt -> touch(
                config.copy(
                    categories = strippedCats,
                    exemptPackages = config.exemptPackages + pkg
                ),
                nowMs,
                deviceId
            )
            is AppAssignmentMode.Category -> {
                val updatedCats = strippedCats.map { cat ->
                    if (cat.id == mode.categoryId) cat.copy(packages = cat.packages + pkg) else cat
                }
                touch(
                    config.copy(
                        categories = updatedCats,
                        exemptPackages = config.exemptPackages - pkg
                    ),
                    nowMs,
                    deviceId
                )
            }
        }
    }

    fun toggleCategory(
        config: FamilyConfig,
        categoryId: String,
        enabled: Boolean,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val next = config.categories.map {
            if (it.id == categoryId) it.copy(enabled = enabled) else it
        }
        return touch(config.copy(categories = next), nowMs, deviceId)
    }

    /**
     * Assigns [packageName] to [categoryId], removing it from any previous category.
     * Pass null for [categoryId] to unassign from all categories.
     */
    fun assignAppToCategory(
        config: FamilyConfig,
        packageName: String,
        categoryId: String?,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return config
        val next = config.categories.map { cat ->
            val without = cat.packages.filterNot { it == pkg }
            if (cat.id == categoryId) {
                cat.copy(packages = without + pkg)
            } else {
                cat.copy(packages = without)
            }
        }
        val nextExempt = if (categoryId != null) config.exemptPackages - pkg else config.exemptPackages
        return touch(config.copy(categories = next, exemptPackages = nextExempt), nowMs, deviceId)
    }

    fun setAppOverride(
        config: FamilyConfig,
        packageName: String,
        limitMinutes: Int?,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return config
        val next = config.appOverrides.toMutableMap()
        val normalized = LimitSliderPolicy.normalizeStoredLimit(limitMinutes)
        if (normalized == null) {
            next.remove(pkg)
        } else {
            next[pkg] = normalized
        }
        return touch(config.copy(appOverrides = next), nowMs, deviceId)
    }

    /**
     * Rimuove completamente l'assegnazione esplicita di [packageName] (da tutte le categorie,
     * da [FamilyConfig.exemptPackages] e, se [clearOverride] è true, da [FamilyConfig.appOverrides]).
     * Se il package non era configurato esplicitamente, non modifica [config].
     */
    fun removeAppAssignment(
        config: FamilyConfig,
        packageName: String,
        clearOverride: Boolean = true,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return config
        val inAnyCategory = config.categories.any { it.packages.contains(pkg) }
        val inExempt = config.exemptPackages.contains(pkg)
        val inOverrides = clearOverride && config.appOverrides.containsKey(pkg)
        val inGlobalExempt = config.globalExemptPackages.contains(pkg)
        val inDeviceExempt = config.deviceExemptPackages.contains(pkg)
        val inCategoryExempt = config.categoryExemptPackages.contains(pkg)
        val inByDeviceExempt = config.deviceExemptionsByDevice.values.any { pkg in it.packages }
        val inDowntimeExempt = config.downtime.exemptPackages.contains(pkg)
        if (!inAnyCategory && !inExempt && !inOverrides && !inGlobalExempt && !inDeviceExempt && !inCategoryExempt && !inByDeviceExempt && !inDowntimeExempt) return config
        val nextCategories = if (inAnyCategory) {
            config.categories.map { cat ->
                if (cat.packages.contains(pkg)) cat.copy(packages = cat.packages.filterNot { it == pkg }) else cat
            }
        } else {
            config.categories
        }
        val nextExempt = if (inExempt) config.exemptPackages - pkg else config.exemptPackages
        val nextOverrides = if (inOverrides) config.appOverrides - pkg else config.appOverrides
        val nextGlobalExemptPkgs = if (inGlobalExempt) config.globalExemptPackages - pkg else config.globalExemptPackages
        val nextDeviceExemptPkgs = if (inDeviceExempt) config.deviceExemptPackages - pkg else config.deviceExemptPackages
        val nextCategoryExemptPkgs = if (inCategoryExempt) config.categoryExemptPackages - pkg else config.categoryExemptPackages
        val nextByDeviceExemptions = if (inByDeviceExempt) {
            config.deviceExemptionsByDevice.mapValues { (_, ex) ->
                if (pkg in ex.packages) ex.copy(packages = ex.packages - pkg) else ex
            }
        } else {
            config.deviceExemptionsByDevice
        }
        val nextDowntime = if (inDowntimeExempt) {
            config.downtime.copy(exemptPackages = config.downtime.exemptPackages - pkg)
        } else {
            config.downtime
        }
        return touch(
            config.copy(
                categories = nextCategories,
                exemptPackages = nextExempt,
                appOverrides = nextOverrides,
                globalExemptPackages = nextGlobalExemptPkgs,
                deviceExemptPackages = nextDeviceExemptPkgs,
                categoryExemptPackages = nextCategoryExemptPkgs,
                deviceExemptionsByDevice = nextByDeviceExemptions,
                downtime = nextDowntime
            ),
            nowMs,
            deviceId
        )
    }

    fun grantExtraTime(
        config: FamilyConfig,
        dayKey: String,
        categoryId: String?,
        minutes: Int,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val add = minutes.coerceAtLeast(0)
        if (add == 0) return config
        val prev = config.dailyAdjustments[dayKey] ?: DailyAdjustment()
        val updated = if (categoryId == null) {
            prev.copy(extraGlobalMinutes = prev.extraGlobalMinutes + add)
        } else {
            val map = prev.extraByCategoryMinutes.toMutableMap()
            map[categoryId] = (map[categoryId] ?: 0) + add
            prev.copy(extraByCategoryMinutes = map)
        }
        val adjMap = config.dailyAdjustments.toMutableMap()
        adjMap[dayKey] = updated
        return touch(config.copy(dailyAdjustments = adjMap), nowMs, deviceId)
    }

    fun clearTodayAdjustments(
        config: FamilyConfig,
        dayKey: String,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        if (!config.dailyAdjustments.containsKey(dayKey)) return config
        val adjMap = config.dailyAdjustments.toMutableMap()
        adjMap.remove(dayKey)
        return touch(config.copy(dailyAdjustments = adjMap), nowMs, deviceId)
    }

    fun updateGlobalLimit(
        config: FamilyConfig,
        limitMinutes: Int?,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig =
        touch(config.copy(globalDailyLimitMinutes = LimitSliderPolicy.normalizeStoredLimit(limitMinutes)), nowMs, deviceId)

    private fun normalizeExemptions(config: FamilyConfig, categoryIds: Set<String>, packages: Set<String>): LimitExemptions {
        val validIds = config.categories.map { it.id }.toSet()
        val cleanCats = categoryIds.filter { it in validIds }.toSet()
        val cleanPkgs = packages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return LimitExemptions(categoryIds = cleanCats, packages = cleanPkgs)
    }

    fun updateGlobalExemptions(
        config: FamilyConfig,
        categoryIds: Set<String>,
        packages: Set<String>,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val clean = normalizeExemptions(config, categoryIds, packages)
        return touch(
            config.copy(
                globalExemptCategoryIds = clean.categoryIds,
                globalExemptPackages = clean.packages
            ),
            nowMs,
            deviceId
        )
    }

    fun updateDeviceDefaultExemptions(
        config: FamilyConfig,
        categoryIds: Set<String>,
        packages: Set<String>,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val clean = normalizeExemptions(config, categoryIds, packages)
        return touch(
            config.copy(
                deviceExemptCategoryIds = clean.categoryIds,
                deviceExemptPackages = clean.packages
            ),
            nowMs,
            deviceId
        )
    }

    fun setDeviceExemptionsOverride(
        config: FamilyConfig,
        targetDeviceId: String,
        exemptions: LimitExemptions?,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val key = targetDeviceId.trim()
        if (key.isEmpty()) return config
        val next = config.deviceExemptionsByDevice.toMutableMap()
        if (exemptions == null) {
            next.remove(key)
        } else {
            next[key] = normalizeExemptions(config, exemptions.categoryIds, exemptions.packages)
        }
        return touch(config.copy(deviceExemptionsByDevice = next), nowMs, deviceId)
    }

    fun setAppExemptions(
        config: FamilyConfig,
        packageName: String,
        exemptFromGlobal: Boolean? = null,
        exemptFromDevice: Boolean? = null,
        exemptFromCategory: Boolean? = null,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return config
        val nextGlobal = when (exemptFromGlobal) {
            true -> config.globalExemptPackages + pkg
            false -> config.globalExemptPackages - pkg
            null -> config.globalExemptPackages
        }
        val nextDevice = when (exemptFromDevice) {
            true -> config.deviceExemptPackages + pkg
            false -> config.deviceExemptPackages - pkg
            null -> config.deviceExemptPackages
        }
        val nextCategory = when (exemptFromCategory) {
            true -> config.categoryExemptPackages + pkg
            false -> config.categoryExemptPackages - pkg
            null -> config.categoryExemptPackages
        }
        if (nextGlobal == config.globalExemptPackages &&
            nextDevice == config.deviceExemptPackages &&
            nextCategory == config.categoryExemptPackages
        ) {
            return config
        }
        return touch(
            config.copy(
                globalExemptPackages = nextGlobal,
                deviceExemptPackages = nextDevice,
                categoryExemptPackages = nextCategory
            ),
            nowMs,
            deviceId
        )
    }

    fun setDeviceGlobalExempt(
        config: FamilyConfig,
        targetDeviceId: String,
        exempt: Boolean,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val key = targetDeviceId.trim()
        if (key.isEmpty()) return config
        val currently = config.globalExemptDeviceIds.contains(key)
        if (currently == exempt) return config
        val next = if (exempt) config.globalExemptDeviceIds + key else config.globalExemptDeviceIds - key
        return touch(config.copy(globalExemptDeviceIds = next), nowMs, deviceId)
    }

    fun setDeviceOverride(
        config: FamilyConfig,
        targetDeviceId: String,
        mode: DeviceLimitMode,
        exemptions: LimitExemptions?,
        nowMs: Long,
        deviceId: String,
        exemptFromGlobal: Boolean? = null
    ): FamilyConfig {
        val key = targetDeviceId.trim()
        if (key.isEmpty()) return config
        val nextLimits = config.deviceLimitOverrides.toMutableMap()
        when (mode) {
            is DeviceLimitMode.Default -> nextLimits.remove(key)
            is DeviceLimitMode.Unlimited -> nextLimits[key] = null
            is DeviceLimitMode.Minutes -> nextLimits[key] = LimitSliderPolicy.normalizeStoredLimit(mode.minutes)
        }
        val nextExemptions = config.deviceExemptionsByDevice.toMutableMap()
        if (exemptions == null) {
            nextExemptions.remove(key)
        } else {
            nextExemptions[key] = normalizeExemptions(config, exemptions.categoryIds, exemptions.packages)
        }
        val nextGlobalExemptDevices = when (exemptFromGlobal) {
            true -> config.globalExemptDeviceIds + key
            false -> config.globalExemptDeviceIds - key
            null -> config.globalExemptDeviceIds
        }
        return touch(
            config.copy(
                deviceLimitOverrides = nextLimits,
                deviceExemptionsByDevice = nextExemptions,
                globalExemptDeviceIds = nextGlobalExemptDevices
            ),
            nowMs,
            deviceId
        )
    }

    fun updateDeviceDefaultLimit(
        config: FamilyConfig,
        limitMinutes: Int?,
        perDayLimits: Map<Int, Int?>,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val cleanPerDay = perDayLimits
            .filterKeys { it in 1..7 }
            .mapValues { (_, v) -> LimitSliderPolicy.normalizeStoredLimit(v) }
        return touch(
            config.copy(
                deviceDailyLimitMinutes = LimitSliderPolicy.normalizeStoredLimit(limitMinutes),
                devicePerDayLimits = cleanPerDay
            ),
            nowMs,
            deviceId
        )
    }

    fun setDeviceLimitOverride(
        config: FamilyConfig,
        targetDeviceId: String,
        mode: DeviceLimitMode,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val key = targetDeviceId.trim()
        if (key.isEmpty()) return config
        val next = config.deviceLimitOverrides.toMutableMap()
        when (mode) {
            is DeviceLimitMode.Default -> next.remove(key)
            is DeviceLimitMode.Unlimited -> next[key] = null
            is DeviceLimitMode.Minutes -> next[key] = LimitSliderPolicy.normalizeStoredLimit(mode.minutes)
        }
        return touch(config.copy(deviceLimitOverrides = next), nowMs, deviceId)
    }

    fun grantDeviceExtraTime(
        config: FamilyConfig,
        dayKey: String,
        targetDeviceId: String,
        minutes: Int,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val add = minutes.coerceAtLeast(0)
        if (add == 0 || targetDeviceId.isBlank()) return config
        val prev = config.dailyAdjustments[dayKey] ?: DailyAdjustment()
        val map = prev.extraByDeviceMinutes.toMutableMap()
        map[targetDeviceId] = (map[targetDeviceId] ?: 0) + add
        val adjMap = config.dailyAdjustments.toMutableMap()
        adjMap[dayKey] = prev.copy(extraByDeviceMinutes = map)
        return touch(config.copy(dailyAdjustments = adjMap), nowMs, deviceId)
    }

    fun updateDowntime(
        config: FamilyConfig,
        downtime: DowntimeRule,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val clean = normalizeExemptions(config, downtime.exemptCategoryIds, downtime.exemptPackages)
        return touch(
            config.copy(
                downtime = downtime.copy(
                    exemptCategoryIds = clean.categoryIds,
                    exemptPackages = clean.packages
                )
            ),
            nowMs,
            deviceId
        )
    }

    fun setAppDowntimeExempt(
        config: FamilyConfig,
        packageName: String,
        exempt: Boolean,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return config
        val currentlyExempt = config.downtime.exemptPackages.contains(pkg)
        if (currentlyExempt == exempt) return config
        val nextPackages = if (exempt) {
            config.downtime.exemptPackages + pkg
        } else {
            config.downtime.exemptPackages - pkg
        }
        return touch(
            config.copy(downtime = config.downtime.copy(exemptPackages = nextPackages)),
            nowMs,
            deviceId
        )
    }

    fun updateProfile(
        config: FamilyConfig,
        childName: String,
        avatarColorHex: String,
        warningThresholdMinutes: Int,
        nowMs: Long,
        deviceId: String,
        fallbackName: String = "Profilo"
    ): FamilyConfig = touch(
        config.copy(
            childName = childName.trim().ifEmpty { fallbackName }.take(48),
            avatarColorHex = avatarColorHex.ifBlank { "#1A73E8" },
            warningThresholdMinutes = warningThresholdMinutes.coerceIn(1, 120)
        ),
        nowMs,
        deviceId
    )
}

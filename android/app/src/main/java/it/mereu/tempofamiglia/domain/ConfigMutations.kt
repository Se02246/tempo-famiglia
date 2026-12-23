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
        deviceId: String
    ): FamilyConfig {
        val cleanedPkgs = category.packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val cleaned = category.copy(
            name = category.name.trim().ifEmpty { "Categoria" },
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
        return touch(config.copy(categories = nextList, exemptPackages = nextExemptPackages), nowMs, deviceId)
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
        return touch(
            config.copy(
                categories = nextCategories,
                defaultCategoryId = nextDefault,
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
        if (limitMinutes == null) {
            next.remove(pkg)
        } else {
            next[pkg] = limitMinutes.coerceIn(0, 1440)
        }
        return touch(config.copy(appOverrides = next), nowMs, deviceId)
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
        touch(config.copy(globalDailyLimitMinutes = limitMinutes?.coerceIn(0, 1440)), nowMs, deviceId)

    fun updateDeviceDefaultLimit(
        config: FamilyConfig,
        limitMinutes: Int?,
        perDayLimits: Map<Int, Int?>,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig {
        val cleanPerDay = perDayLimits
            .filterKeys { it in 1..7 }
            .mapValues { (_, v) -> v?.coerceIn(0, 1440) }
        return touch(
            config.copy(
                deviceDailyLimitMinutes = limitMinutes?.coerceIn(0, 1440),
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
            is DeviceLimitMode.Minutes -> next[key] = mode.minutes.coerceIn(0, 1440)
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
    ): FamilyConfig = touch(config.copy(downtime = downtime), nowMs, deviceId)

    fun updateProfile(
        config: FamilyConfig,
        childName: String,
        avatarColorHex: String,
        warningThresholdMinutes: Int,
        nowMs: Long,
        deviceId: String
    ): FamilyConfig = touch(
        config.copy(
            childName = childName.trim().ifEmpty { "Bambina" }.take(48),
            avatarColorHex = avatarColorHex.ifBlank { "#1A73E8" },
            warningThresholdMinutes = warningThresholdMinutes.coerceIn(1, 120)
        ),
        nowMs,
        deviceId
    )
}

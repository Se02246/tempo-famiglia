package it.mereu.tempofamiglia.domain

data class AppUnlimitedCountingState(
    val isUnlimited: Boolean,
    val isAlwaysFree: Boolean,
    val assignedCategory: CategoryRule?,
    val countsInGlobal: Boolean,
    val globalExemptViaCategory: Boolean,
    val countsInDevice: Boolean,
    val deviceExemptViaCategory: Boolean,
    val countsInCategory: Boolean
)

data class CategoryUnlimitedCountingState(
    val isUnlimited: Boolean,
    val countsInGlobal: Boolean,
    val countsInDevice: Boolean
)

data class DeviceUnlimitedCountingState(
    val isUnlimited: Boolean,
    val countsInGlobal: Boolean
)

/**
 * Mappa le esenzioni esistenti (più `globalExemptDeviceIds` e `categoryExemptPackages`)
 * sugli interruttori positivi "Conta nel tempo totale / dispositivo / categoria"
 * mostrati quando un'app, una categoria o un dispositivo è impostato su Illimitato.
 */
object UnlimitedCountingPolicy {

    fun resolveApp(
        config: FamilyConfig,
        packageName: String,
        overrideMinutes: Int?,
        mode: AppAssignmentMode,
        defaultCategory: CategoryRule? = config.defaultCategoryId?.let { id ->
            config.categories.firstOrNull { it.id == id }
        }
    ): AppUnlimitedCountingState {
        val isUnlimited = LimitSliderPolicy.normalizeStoredLimit(overrideMinutes) == null
        val isAlwaysFree = mode is AppAssignmentMode.Exempt
        val assignedCategory = when (mode) {
            is AppAssignmentMode.Category -> config.categories.firstOrNull { it.id == mode.categoryId }
            is AppAssignmentMode.Default -> defaultCategory?.takeIf { it.enabled }
            is AppAssignmentMode.Exempt -> null
        }
        val globalExemptViaCategory = !isAlwaysFree &&
            assignedCategory != null &&
            config.globalExemptCategoryIds.contains(assignedCategory.id)
        val deviceExemptViaCategory = !isAlwaysFree &&
            assignedCategory != null &&
            config.deviceExemptCategoryIds.contains(assignedCategory.id)
        val countsInGlobal = !isAlwaysFree &&
            !globalExemptViaCategory &&
            !config.globalExemptPackages.contains(packageName)
        val countsInDevice = !isAlwaysFree &&
            !deviceExemptViaCategory &&
            !config.deviceExemptPackages.contains(packageName)
        val countsInCategory = !isAlwaysFree &&
            assignedCategory != null &&
            !config.categoryExemptPackages.contains(packageName)
        return AppUnlimitedCountingState(
            isUnlimited = isUnlimited,
            isAlwaysFree = isAlwaysFree,
            assignedCategory = assignedCategory,
            countsInGlobal = countsInGlobal,
            globalExemptViaCategory = globalExemptViaCategory,
            countsInDevice = countsInDevice,
            deviceExemptViaCategory = deviceExemptViaCategory,
            countsInCategory = countsInCategory
        )
    }

    fun resolveApp(config: FamilyConfig, packageName: String): AppUnlimitedCountingState {
        val explicitCat = config.categories.firstOrNull { it.packages.contains(packageName) }
        val mode = when {
            explicitCat != null -> AppAssignmentMode.Category(explicitCat.id)
            config.exemptPackages.contains(packageName) -> AppAssignmentMode.Exempt
            else -> AppAssignmentMode.Default
        }
        return resolveApp(
            config = config,
            packageName = packageName,
            overrideMinutes = config.appOverrides[packageName],
            mode = mode
        )
    }

    fun resolveCategory(
        config: FamilyConfig,
        category: CategoryRule,
        dayKey: String? = null,
        dayOfWeek: Int? = null
    ): CategoryUnlimitedCountingState {
        val effectiveLimit = if (dayKey != null && dayOfWeek != null) {
            LimitEngine.effectiveCategoryLimitMinutes(category, config, dayKey, dayOfWeek)
        } else {
            LimitSliderPolicy.normalizeStoredLimit(category.dailyLimitMinutes)
        }
        return CategoryUnlimitedCountingState(
            isUnlimited = effectiveLimit == null,
            countsInGlobal = !config.globalExemptCategoryIds.contains(category.id),
            countsInDevice = !config.deviceExemptCategoryIds.contains(category.id)
        )
    }

    fun resolveDevice(
        config: FamilyConfig,
        deviceId: String,
        mode: DeviceLimitMode,
        dayKey: String,
        dayOfWeek: Int,
        exemptFromGlobalOverride: Boolean? = null
    ): DeviceUnlimitedCountingState {
        val resolved = LimitEngine.resolveDeviceLimit(config, deviceId, mode, dayKey, dayOfWeek)
        val isExemptFromGlobal = exemptFromGlobalOverride ?: config.globalExemptDeviceIds.contains(deviceId)
        return DeviceUnlimitedCountingState(
            isUnlimited = resolved.effectiveDeviceMinutes == null,
            countsInGlobal = !isExemptFromGlobal
        )
    }

    fun resolveDevice(
        config: FamilyConfig,
        deviceId: String,
        dayKey: String,
        dayOfWeek: Int
    ): DeviceUnlimitedCountingState {
        val resolved = LimitEngine.resolveDeviceLimit(config, deviceId, dayKey, dayOfWeek)
        return DeviceUnlimitedCountingState(
            isUnlimited = resolved.effectiveDeviceMinutes == null,
            countsInGlobal = !config.globalExemptDeviceIds.contains(deviceId)
        )
    }
}

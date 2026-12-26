package it.mereu.tempofamiglia.domain

import java.util.UUID
import kotlin.math.max

enum class BlockReason {
    NONE,
    DOWNTIME,
    GLOBAL_LIMIT,
    DEVICE_LIMIT,
    CATEGORY_LIMIT,
    APP_LIMIT
}

sealed class DeviceLimitMode {
    object Default : DeviceLimitMode()
    object Unlimited : DeviceLimitMode()
    data class Minutes(val minutes: Int) : DeviceLimitMode()
}

enum class DeviceLimitSource {
    GENERAL_DEVICE_DEFAULT,
    GENERAL_DEVICE_PER_DAY,
    GENERAL_GLOBAL_FALLBACK,
    GENERAL_UNLIMITED,
    CUSTOM_DEVICE,
    UNLIMITED_DEVICE
}

data class ResolvedDeviceLimit(
    /** Limite effettivo di questo dispositivo in minuti (incluso extra di oggi); null se nessun limite per singolo dispositivo. */
    val effectiveDeviceMinutes: Int?,
    /** Base giornaliera prima degli extra di oggi per questo dispositivo; null se illimitato sul dispositivo. */
    val baseDeviceMinutes: Int?,
    /** Minuti extra concessi oggi a questo dispositivo. */
    val extraDeviceMinutes: Int,
    /** Limite giornaliero totale effettivo (somma tutti i dispositivi) oggi, se impostato. */
    val effectiveGlobalMinutes: Int?,
    /** Provenienza del valore effettivo risultante. */
    val source: DeviceLimitSource
)

sealed class ExtraTimeTarget {
    object Global : ExtraTimeTarget()
    data class Category(val categoryId: String) : ExtraTimeTarget()
    data class Device(val deviceId: String) : ExtraTimeTarget()
}

enum class CategoryAssignmentSource {
    EXPLICIT,
    EXEMPT,
    DEFAULT,
    DEFAULT_DISABLED,
    NONE
}

data class ResolvedCategory(
    val category: CategoryRule?,
    val source: CategoryAssignmentSource
)

sealed class AppAssignmentMode {
    object Default : AppAssignmentMode()
    object Exempt : AppAssignmentMode()
    data class Category(val categoryId: String) : AppAssignmentMode()
}

data class CategoryRule(
    val id: String,
    val name: String,
    val icon: String = "other",
    val colorHex: String = "#1A73E8",
    val enabled: Boolean = true,
    /** null = illimitato */
    val dailyLimitMinutes: Int? = 60,
    /** key = ISO day of week 1 (Lun) .. 7 (Dom); value = minuti o null (illimitato) */
    val perDayLimits: Map<Int, Int?> = emptyMap(),
    val packages: List<String> = emptyList()
)

data class DowntimeRule(
    val enabled: Boolean = false,
    /** minuti dalla mezzanotte (0..1439) */
    val startMinutes: Int = 21 * 60,
    val endMinutes: Int = 7 * 60 + 30,
    /** ISO days 1..7 */
    val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val exemptCategoryIds: Set<String> = emptySet(),
    val exemptPackages: Set<String> = emptySet()
)

data class DailyAdjustment(
    val extraGlobalMinutes: Int = 0,
    val extraByCategoryMinutes: Map<String, Int> = emptyMap(),
    val extraByDeviceMinutes: Map<String, Int> = emptyMap()
)

data class LimitExemptions(
    val categoryIds: Set<String> = emptySet(),
    val packages: Set<String> = emptySet()
) {
    val isEmpty: Boolean
        get() = categoryIds.isEmpty() && packages.isEmpty()
}

data class FamilyConfig(
    val childName: String = "Profilo",
    val avatarColorHex: String = "#1A73E8",
    val warningThresholdMinutes: Int = 10,
    /** null = illimitato (somma tra tutti i dispositivi) */
    val globalDailyLimitMinutes: Int? = null,
    /** categorie esenti dal limite giornaliero totale */
    val globalExemptCategoryIds: Set<String> = emptySet(),
    /** singole app esenti dal limite giornaliero totale */
    val globalExemptPackages: Set<String> = emptySet(),
    /** dispositivi esenti dal limite giornaliero totale */
    val globalExemptDeviceIds: Set<String> = emptySet(),
    /** null = illimitato (limite predefinito uguale per ogni singolo dispositivo) */
    val deviceDailyLimitMinutes: Int? = null,
    /** varianti per giorno della settimana (ISO 1..7) del limite predefinito per dispositivo */
    val devicePerDayLimits: Map<Int, Int?> = emptyMap(),
    /** chiave assente = usa predefinito; chiave con null = questo dispositivo illimitato; chiave con Int = minuti */
    val deviceLimitOverrides: Map<String, Int?> = emptyMap(),
    /** categorie esenti dal limite generale per dispositivo */
    val deviceExemptCategoryIds: Set<String> = emptySet(),
    /** singole app esenti dal limite generale per dispositivo */
    val deviceExemptPackages: Set<String> = emptySet(),
    /** chiave assente = eredita esenzioni generali dispositivo; chiave presente = override esplicito per quel dispositivo (anche vuoto) */
    val deviceExemptionsByDevice: Map<String, LimitExemptions> = emptyMap(),
    /** null = Nessuna (comportamento predefinito per le app nuove o senza categoria) */
    val defaultCategoryId: String? = null,
    /** package esplicitamente impostati su "Nessuna" (sempre liberi dalla predefinita) */
    val exemptPackages: Set<String> = emptySet(),
    /** singole app esenti dal limite della categoria assegnata */
    val categoryExemptPackages: Set<String> = emptySet(),
    val categories: List<CategoryRule> = SeedDefaults.defaultCategories(),
    /** packageName -> limite giornaliero opzionale in minuti */
    val appOverrides: Map<String, Int> = emptyMap(),
    val downtime: DowntimeRule = DowntimeRule(),
    /** dayKey (YYYY-MM-DD) -> extra concessi quel giorno */
    val dailyAdjustments: Map<String, DailyAdjustment> = emptyMap(),
    val updatedAtMs: Long = 0L,
    val updatedByDeviceId: String = "local"
)

data class UsageDelta(
    val eventId: String = UUID.randomUUID().toString(),
    val dayKey: String,
    val packageName: String,
    val seconds: Int,
    val recordedAtMs: Long,
    val synced: Boolean = false,
    val categoryId: String? = null
)

data class DailyUsageRecord(
    val dayKey: String,
    val deviceId: String,
    val packageName: String,
    val categoryId: String?,
    val seconds: Int
)

data class DeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val createdAtMs: Long = 0L,
    val lastSeenAtMs: Long = 0L,
    val appVersion: String = "",
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val revokedPermissions: List<String> = emptyList(),
    val todaySeconds: Int = 0,
    val role: DeviceRole = DeviceRole.CHILD
)

data class PermissionSnapshot(
    val usageStats: Boolean = false,
    val overlay: Boolean = false,
    val accessibility: Boolean = false,
    val notifications: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val deviceAdmin: Boolean = false
) {
    val allCoreGranted: Boolean
        get() = usageStats && overlay && notifications && batteryUnrestricted

    val missingCoreLabels: List<String>
        get() = buildList {
            if (!usageStats) add("Dati di utilizzo")
            if (!overlay) add("Sovrapposizione")
            if (!notifications) add("Notifiche")
            if (!batteryUnrestricted) add("Batteria senza restrizioni")
        }
}

data class CategoryTotal(
    val categoryId: String,
    val name: String,
    val icon: String,
    val colorHex: String,
    val enabled: Boolean,
    val usedSeconds: Int,
    val limitSeconds: Int?,
    val extraSeconds: Int,
    val remainingSeconds: Int?,
    val blocked: Boolean,
    val warning: Boolean,
    val countedSeconds: Int = usedSeconds
)

data class PackageTotal(
    val packageName: String,
    val categoryId: String?,
    val usedSeconds: Int,
    val limitSeconds: Int?,
    val blocked: Boolean
)

data class RemoteTotals(
    val dayKey: String,
    val resetVersion: Int = 0,
    val resetAtMs: Long = 0L,
    val totalSeconds: Int = 0,
    val byPackageSeconds: Map<String, Int> = emptyMap(),
    val byDeviceSeconds: Map<String, Int> = emptyMap(),
    val byDeviceCategorySeconds: Map<String, Map<String, Int>> = emptyMap(),
    val byDevicePackageSeconds: Map<String, Map<String, Int>> = emptyMap()
)

data class DailySummary(
    val dayKey: String,
    val totalSeconds: Int,
    val globalLimitSeconds: Int?,
    val globalExtraSeconds: Int,
    val globalRemainingSeconds: Int?,
    val globalBlocked: Boolean,
    val currentDeviceId: String = "local",
    val currentDeviceUsedSeconds: Int = 0,
    val currentDeviceLimitSeconds: Int? = null,
    val currentDeviceExtraSeconds: Int = 0,
    val currentDeviceRemainingSeconds: Int? = null,
    val currentDeviceBlocked: Boolean = false,
    val byCategory: Map<String, CategoryTotal>,
    val byPackage: Map<String, PackageTotal>,
    val byDeviceSeconds: Map<String, Int>,
    val blockedCategories: Set<String>,
    val blockedPackages: Set<String>,
    val globalCountedSeconds: Int = totalSeconds,
    val currentDeviceCountedSeconds: Int = currentDeviceUsedSeconds,
    val byDeviceCountedSeconds: Map<String, Int> = byDeviceSeconds,
    val uncategorizedSeconds: Int = 0
)

data class HistoryDay(
    val dayKey: String,
    val totalSeconds: Int,
    val byCategorySeconds: Map<String, Int> = emptyMap()
)

data class BlockDecision(
    val blocked: Boolean,
    val reason: BlockReason = BlockReason.NONE,
    val title: String = "",
    val message: String = "",
    val packageName: String = "",
    val categoryId: String? = null,
    val categoryName: String? = null,
    val usedSeconds: Int = 0,
    val limitSeconds: Int? = null,
    val remainingSeconds: Int? = null,
    val warning: Boolean = false,
    val downtimeStartMinutes: Int? = null,
    val downtimeEndMinutes: Int? = null
)

object SeedDefaults {
    val CATEGORY_COLORS = listOf(
        "#1A73E8", // Blu
        "#E37400", // Arancione
        "#1E8E3E", // Verde
        "#9334E6", // Viola
        "#D93025", // Rosso
        "#00897B", // Verde acqua
        "#E91E63", // Rosa
        "#5F6368"  // Grigio
    )

    val CATEGORY_ICONS = listOf(
        "games" to "Giochi",
        "film" to "Intrattenimento",
        "video" to "Video",
        "music" to "Musica",
        "book" to "Lettura",
        "study" to "Studio",
        "social" to "Social",
        "utility" to "Utility",
        "other" to "Altro"
    )

    private val LEGACY_FILM_PACKAGES = listOf(
        "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient"
    )

    val SEED_PACKAGES_BY_CATEGORY: Map<String, List<String>> = mapOf(
        "giochi" to listOf(
            "com.epicgames.fortnite",
            "com.mojang.minecraftpe",
            "com.roblox.client"
        ),
        "intrattenimento" to listOf(
            "com.google.android.youtube",
            "com.netflix.mediaclient",
            "com.amazon.avod.thirdpartyclient",
            "com.disney.disneyplus"
        ),
        "social" to listOf(
            "com.instagram.android",
            "com.facebook.katana",
            "com.instagram.barcelona",
            "com.zhiliaoapp.musically",
            "com.twitter.android"
        ),
        "utility" to listOf(
            "com.whatsapp",
            "com.google.android.calculator",
            "com.sec.android.app.popupcalculator",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.settings",
            "com.samsung.android.settings",
            "com.google.android.deskclock",
            "com.sec.android.app.clockpackage",
            "com.google.android.GoogleCamera",
            "com.sec.android.app.camera",
            "com.android.camera2"
        )
    )

    fun knownSeedCategoryId(packageName: String): String? =
        SEED_PACKAGES_BY_CATEGORY.entries.firstOrNull { (_, pkgs) -> packageName in pkgs }?.key

    fun isSeedPackageForCategory(categoryId: String, packageName: String): Boolean =
        SEED_PACKAGES_BY_CATEGORY[categoryId]?.contains(packageName) == true ||
            (categoryId == "film" && LEGACY_FILM_PACKAGES.contains(packageName))

    fun defaultCategories(
        useEnglishNames: Boolean = false,
        installedPackages: Set<String>? = null
    ): List<CategoryRule> {
        fun pkgsFor(catId: String): List<String> {
            val all = SEED_PACKAGES_BY_CATEGORY[catId].orEmpty()
            return if (installedPackages == null) all else all.filter { it in installedPackages }
        }
        return listOf(
            CategoryRule(
                id = "giochi",
                name = if (useEnglishNames) "Games" else "Giochi",
                icon = "games",
                colorHex = "#1A73E8",
                enabled = true,
                dailyLimitMinutes = null,
                packages = pkgsFor("giochi")
            ),
            CategoryRule(
                id = "intrattenimento",
                name = if (useEnglishNames) "Entertainment" else "Intrattenimento",
                icon = "film",
                colorHex = "#E37400",
                enabled = true,
                dailyLimitMinutes = null,
                packages = pkgsFor("intrattenimento")
            ),
            CategoryRule(
                id = "social",
                name = "Social",
                icon = "social",
                colorHex = "#9334E6",
                enabled = true,
                dailyLimitMinutes = null,
                packages = pkgsFor("social")
            ),
            CategoryRule(
                id = "utility",
                name = "Utility",
                icon = "utility",
                colorHex = "#1E8E3E",
                enabled = true,
                dailyLimitMinutes = null,
                packages = pkgsFor("utility")
            )
        )
    }

    /**
     * Rimuove in modo sicuro le voci seed fantasma non installate e mai modificate dall'utente.
     * Preserva sempre package installati, aggiunte manuali, package spostati in altre categorie,
     * package con override per app e package con utilizzo registrato.
     */
    fun cleanupGhostSeedPackages(
        config: FamilyConfig,
        installedPackages: Set<String>,
        knownUsedPackages: Set<String> = emptySet(),
        nowMs: Long = config.updatedAtMs,
        deviceId: String = config.updatedByDeviceId
    ): FamilyConfig {
        if (installedPackages.isEmpty()) return config
        var changed = false
        val nextCategories = config.categories.map { cat ->
            val filtered = cat.packages.filterNot { pkg ->
                isSeedPackageForCategory(cat.id, pkg) &&
                    pkg !in installedPackages &&
                    !config.appOverrides.containsKey(pkg) &&
                    pkg !in knownUsedPackages
            }
            if (filtered.size != cat.packages.size) {
                changed = true
                cat.copy(packages = filtered)
            } else {
                cat
            }
        }
        if (!changed) return config
        return config.copy(
            categories = nextCategories,
            updatedAtMs = max(nowMs, config.updatedAtMs + 1L),
            updatedByDeviceId = deviceId
        )
    }

    fun suggestedSeedCategory(
        config: FamilyConfig,
        packageName: String,
        dismissedPackages: Set<String> = emptySet()
    ): CategoryRule? {
        if (packageName.isBlank()) return null
        if (packageName in dismissedPackages) return null
        if (config.categories.any { it.packages.contains(packageName) }) return null
        if (config.exemptPackages.contains(packageName)) return null
        val catId = knownSeedCategoryId(packageName) ?: return null
        return config.categories.firstOrNull { it.id == catId }
    }

    fun isExplicitlyConfiguredPackage(config: FamilyConfig, packageName: String): Boolean =
        config.categories.any { it.packages.contains(packageName) } ||
            config.exemptPackages.contains(packageName) ||
            config.appOverrides.containsKey(packageName)

    fun uninstalledConfiguredPackages(
        config: FamilyConfig,
        installedPackages: Set<String>
    ): List<String> =
        (config.categories.flatMap { it.packages } +
            config.appOverrides.keys +
            config.exemptPackages)
            .distinct()
            .filterNot { it in installedPackages }

    /**
     * Migra `film` -> `intrattenimento` SOLO se corrisponde esattamente al vecchio seed
     * non modificato. Non sovrascrive mai scelte, limiti, icone o app personalizzate.
     */
    fun migrateLegacyFilmCategory(
        config: FamilyConfig,
        useEnglishNames: Boolean = false
    ): FamilyConfig {
        if (config.categories.any { it.id == "intrattenimento" }) return config
        if (config.defaultCategoryId == "film") return config
        if (config.downtime.exemptCategoryIds.contains("film")) return config
        if (config.globalExemptCategoryIds.contains("film")) return config
        if (config.deviceExemptCategoryIds.contains("film")) return config
        if (config.deviceExemptionsByDevice.values.any { it.categoryIds.contains("film") }) return config

        val legacyIdx = config.categories.indexOfFirst { it.id == "film" }
        if (legacyIdx < 0) return config

        val cat = config.categories[legacyIdx]
        val isUnmodifiedSeed =
            cat.name == "Film" &&
                cat.icon == "film" &&
                cat.colorHex.equals("#E37400", ignoreCase = true) &&
                cat.enabled &&
                cat.dailyLimitMinutes == 180 &&
                cat.perDayLimits.isEmpty() &&
                cat.packages == LEGACY_FILM_PACKAGES

        if (!isUnmodifiedSeed) return config

        val migrated = cat.copy(
            id = "intrattenimento",
            name = if (useEnglishNames) "Entertainment" else "Intrattenimento"
        )
        val nextCategories = config.categories.toMutableList().apply { set(legacyIdx, migrated) }
        return config.copy(categories = nextCategories)
    }

    fun defaultConfig(
        nowMs: Long = System.currentTimeMillis(),
        deviceId: String = "local",
        useEnglishNames: Boolean = false,
        installedPackages: Set<String>? = null
    ): FamilyConfig =
        FamilyConfig(
            childName = if (useEnglishNames) "Profile" else "Profilo",
            avatarColorHex = "#1A73E8",
            warningThresholdMinutes = 10,
            globalDailyLimitMinutes = null,
            categories = defaultCategories(
                useEnglishNames = useEnglishNames,
                installedPackages = installedPackages
            ),
            appOverrides = emptyMap(),
            downtime = DowntimeRule(),
            dailyAdjustments = emptyMap(),
            updatedAtMs = nowMs,
            updatedByDeviceId = deviceId
        )
}

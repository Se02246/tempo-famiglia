package it.mereu.tempofamiglia.domain

import java.util.UUID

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
    val exemptCategoryIds: Set<String> = emptySet()
)

data class DailyAdjustment(
    val extraGlobalMinutes: Int = 0,
    val extraByCategoryMinutes: Map<String, Int> = emptyMap(),
    val extraByDeviceMinutes: Map<String, Int> = emptyMap()
)

data class FamilyConfig(
    val childName: String = "Bambina",
    val avatarColorHex: String = "#1A73E8",
    val warningThresholdMinutes: Int = 10,
    /** null = illimitato (somma tra tutti i dispositivi) */
    val globalDailyLimitMinutes: Int? = null,
    /** null = illimitato (limite predefinito uguale per ogni singolo dispositivo) */
    val deviceDailyLimitMinutes: Int? = null,
    /** varianti per giorno della settimana (ISO 1..7) del limite predefinito per dispositivo */
    val devicePerDayLimits: Map<Int, Int?> = emptyMap(),
    /** chiave assente = usa predefinito; chiave con null = questo dispositivo illimitato; chiave con Int = minuti */
    val deviceLimitOverrides: Map<String, Int?> = emptyMap(),
    /** null = Nessuna (comportamento predefinito per le app nuove o senza categoria) */
    val defaultCategoryId: String? = null,
    /** package esplicitamente impostati su "Nessuna" (sempre liberi dalla predefinita) */
    val exemptPackages: Set<String> = emptySet(),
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
    val todaySeconds: Int = 0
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
    val warning: Boolean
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
    val byDeviceCategorySeconds: Map<String, Map<String, Int>> = emptyMap()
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
    val blockedPackages: Set<String>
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
    val warning: Boolean = false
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
        "film" to "Film",
        "video" to "Video",
        "music" to "Musica",
        "book" to "Lettura",
        "study" to "Studio",
        "social" to "Social",
        "other" to "Altro"
    )

    fun defaultCategories(): List<CategoryRule> = listOf(
        CategoryRule(
            id = "giochi",
            name = "Giochi",
            icon = "games",
            colorHex = "#1A73E8",
            enabled = true,
            dailyLimitMinutes = 60,
            packages = listOf(
                "com.epicgames.fortnite",
                "com.mojang.minecraftpe",
                "com.roblox.client"
            )
        ),
        CategoryRule(
            id = "film",
            name = "Film",
            icon = "film",
            colorHex = "#E37400",
            enabled = true,
            dailyLimitMinutes = 180,
            packages = listOf(
                "com.netflix.mediaclient",
                "com.amazon.avod.thirdpartyclient"
            )
        )
    )

    fun defaultConfig(nowMs: Long = System.currentTimeMillis(), deviceId: String = "local"): FamilyConfig =
        FamilyConfig(
            childName = "Bambina",
            avatarColorHex = "#1A73E8",
            warningThresholdMinutes = 10,
            globalDailyLimitMinutes = null,
            categories = defaultCategories(),
            appOverrides = emptyMap(),
            downtime = DowntimeRule(),
            dailyAdjustments = emptyMap(),
            updatedAtMs = nowMs,
            updatedByDeviceId = deviceId
        )
}

package it.mereu.tempofamiglia.domain

import kotlin.math.max

enum class WidgetStatus {
    CONFIG_REQUIRED,
    LOCAL,
    UNPAIRED,
    OFFLINE,
    SYNCED
}

enum class WidgetSizeTier {
    SMALL,
    MEDIUM,
    LARGE
}

data class WidgetTotalSection(
    val title: String,
    val valueLabel: String,
    val detailLabel: String,
    val progressPercent: Int,
    val isBlocked: Boolean,
    val isWarning: Boolean
)

data class WidgetDeviceRow(
    val deviceId: String,
    val name: String,
    val isCurrentDevice: Boolean,
    val timeLabel: String,
    val progressPercent: Int,
    val isBlocked: Boolean,
    val isWarning: Boolean
)

data class WidgetStrings(
    val appName: String = "Tempo Famiglia",
    val statusConfigure: String = "Configura",
    val configureSummary: String = "Tocca per completare la configurazione iniziale.",
    val waitingSetup: String = "In attesa di configurazione",
    val statusUnpaired: String = "Non collegato",
    val statusLocal: String = "Locale",
    val statusOffline: String = "Offline",
    val statusSynced: String = "Sincronizzato",
    val totalSummary: (String, String) -> String = { used, limit -> "Totale $used / $limit" },
    val deviceSummary: (String, String) -> String = { used, limit -> "Dispositivo $used / $limit" },
    val finishedLabel: (String, String) -> String = { used, limit -> "Finito ($used/$limit)" },
    val remainingLabel: (String) -> String = { rem -> "Restano $rem" },
    val updatedPrefix: (String) -> String = { hm -> "Agg. $hm" },
    val footerOffline: String = "ultimi dati noti",
    val footerParent: String = "modalità genitore",
    val footerLocal: String = "solo questo dispositivo",
    val totalSectionLabel: String = "Tempo totale",
    val devicesSectionLabel: String = "Dispositivi",
    val categoriesSectionLabel: String = "Categorie",
    val allDevicesNote: String = "Tutti i dispositivi",
    val blockedLabel: String = "Bloccato (0m)",
    val unlimitedShort: String = "Illimitato",
    val thisDeviceLabel: (String) -> String = { name -> "$name (questo)" },
    val totalReachedLabel: String = "Limite totale raggiunto",
    val deviceFallbackName: String = "Questo dispositivo"
)

data class WidgetCategoryRow(
    val name: String,
    val timeLabel: String,
    val progressPercent: Int,
    val isBlocked: Boolean,
    val isWarning: Boolean
)

data class WidgetDisplayModel(
    val headerTitle: String,
    val statusLabel: String,
    val limitsSummary: String,
    val rows: List<WidgetCategoryRow>,
    val overflowCount: Int,
    val footerText: String,
    val isConfigured: Boolean,
    val status: WidgetStatus = WidgetStatus.LOCAL,
    val sizeTier: WidgetSizeTier = WidgetSizeTier.LARGE,
    val showDevicesSection: Boolean = false,
    val showCategoriesSection: Boolean = true,
    val totalSection: WidgetTotalSection = WidgetTotalSection("", "", "", 0, false, false),
    val deviceRows: List<WidgetDeviceRow> = emptyList(),
    val deviceOverflowCount: Int = 0
)

/**
 * Formatta i dati del widget home in modo puro e testabile su JVM.
 */
object WidgetFormatter {
    const val MAX_ROWS = 4
    const val MAX_DEVICE_ROWS = 3

    fun resolveSizeTier(minWidthDp: Int, minHeightDp: Int): WidgetSizeTier = when {
        minWidthDp < 180 || minHeightDp < 120 -> WidgetSizeTier.SMALL
        minHeightDp < 220 -> WidgetSizeTier.MEDIUM
        else -> WidgetSizeTier.LARGE
    }

    fun buildModel(
        childName: String,
        config: FamilyConfig,
        summary: DailySummary,
        isFirstRunCompleted: Boolean,
        isPaired: Boolean,
        isOffline: Boolean,
        updatedTimeHm: String,
        deviceRole: DeviceRole = DeviceRole.CHILD,
        strings: WidgetStrings = WidgetStrings(),
        devices: List<DeviceInfo> = emptyList(),
        currentDeviceId: String = summary.currentDeviceId,
        currentDeviceName: String = "",
        dayKey: String = summary.dayKey,
        dayOfWeek: Int = 1,
        sizeTier: WidgetSizeTier = WidgetSizeTier.LARGE
    ): WidgetDisplayModel {
        if (!isFirstRunCompleted) {
            return WidgetDisplayModel(
                headerTitle = strings.appName,
                statusLabel = strings.statusConfigure,
                limitsSummary = strings.configureSummary,
                rows = emptyList(),
                overflowCount = 0,
                footerText = strings.waitingSetup,
                isConfigured = false,
                status = WidgetStatus.CONFIG_REQUIRED,
                sizeTier = sizeTier,
                showDevicesSection = false,
                showCategoriesSection = false,
                totalSection = WidgetTotalSection(
                    title = strings.totalSectionLabel,
                    valueLabel = "",
                    detailLabel = strings.configureSummary,
                    progressPercent = 0,
                    isBlocked = false,
                    isWarning = false
                )
            )
        }

        val isParent = deviceRole == DeviceRole.PARENT
        val status = when {
            !isPaired -> if (isParent) WidgetStatus.UNPAIRED else WidgetStatus.LOCAL
            isOffline -> WidgetStatus.OFFLINE
            else -> WidgetStatus.SYNCED
        }
        val statusLabel = when (status) {
            WidgetStatus.CONFIG_REQUIRED -> strings.statusConfigure
            WidgetStatus.UNPAIRED -> strings.statusUnpaired
            WidgetStatus.LOCAL -> strings.statusLocal
            WidgetStatus.OFFLINE -> strings.statusOffline
            WidgetStatus.SYNCED -> strings.statusSynced
        }

        val warningThresholdSec = max(1, config.warningThresholdMinutes) * 60

        val totalLimitSec = summary.globalLimitSeconds
        val totalUsedSec = if (totalLimitSec != null) summary.globalCountedSeconds else summary.totalSeconds
        val totalProgress = UsageProgressPolicy.compute(
            usedSeconds = totalUsedSec,
            limitSeconds = totalLimitSec,
            warningThresholdSeconds = warningThresholdSec
        )
        val totalWarning = totalProgress.status == UsageProgressStatus.WARNING
        val totalBlocked = totalProgress.status == UsageProgressStatus.BLOCKED
        val totalValueLabel = when {
            totalLimitSec == null -> "${LimitEngine.formatDuration(totalUsedSec)} · ${strings.unlimitedShort}"
            totalLimitSec <= 0 -> strings.blockedLabel
            else -> "${LimitEngine.formatDuration(totalUsedSec)} / ${LimitEngine.formatDuration(totalLimitSec)}"
        }
        val totalDetailLabel = when {
            totalLimitSec == null -> strings.allDevicesNote
            totalLimitSec <= 0 -> strings.blockedLabel
            totalBlocked -> strings.totalReachedLabel
            else -> strings.remainingLabel(LimitEngine.formatDuration(totalProgress.remainingSeconds ?: 0))
        }
        val totalSection = WidgetTotalSection(
            title = strings.totalSectionLabel,
            valueLabel = totalValueLabel,
            detailLabel = totalDetailLabel,
            progressPercent = totalProgress.percent,
            isBlocked = totalBlocked,
            isWarning = totalWarning
        )

        val limitsParts = buildList {
            if (summary.globalLimitSeconds != null) {
                add(
                    strings.totalSummary(
                        LimitEngine.formatDuration(summary.totalSeconds),
                        LimitEngine.formatDuration(summary.globalLimitSeconds)
                    )
                )
            }
            if (!isParent && summary.currentDeviceLimitSeconds != null) {
                add(
                    strings.deviceSummary(
                        LimitEngine.formatDuration(summary.currentDeviceUsedSeconds),
                        LimitEngine.formatDuration(summary.currentDeviceLimitSeconds)
                    )
                )
            }
        }
        val limitsSummary = limitsParts.joinToString(" · ")

        // Build ordered devices list: current device first (if controlled), then other child devices, then any extra ids in summary
        val devicesById = devices.associateBy { it.deviceId }
        val orderedDeviceIds = LinkedHashSet<String>()
        if (!isParent && currentDeviceId.isNotBlank()) {
            orderedDeviceIds.add(currentDeviceId)
        }
        devices
            .filter { it.role == DeviceRole.CHILD && it.deviceId.isNotBlank() && it.deviceId != currentDeviceId }
            .forEach { orderedDeviceIds.add(it.deviceId) }
        summary.byDeviceSeconds.keys
            .filter { devId ->
                devId.isNotBlank() &&
                    !(isParent && devId == currentDeviceId) &&
                    devicesById[devId]?.role != DeviceRole.PARENT
            }
            .forEach { orderedDeviceIds.add(it) }

        val allDeviceRows = orderedDeviceIds.map { devId ->
            val isCurrent = !isParent && devId == currentDeviceId
            val info = devicesById[devId]
            val rawName = when {
                isCurrent && currentDeviceName.isNotBlank() -> currentDeviceName
                info != null && info.deviceName.isNotBlank() -> info.deviceName
                isCurrent -> strings.deviceFallbackName
                else -> devId
            }
            val displayName = if (isCurrent) strings.thisDeviceLabel(rawName) else rawName
            val rawUsedSec = summary.byDeviceSeconds[devId] ?: if (isCurrent) summary.currentDeviceUsedSeconds else 0
            val countedUsedSec = summary.byDeviceCountedSeconds[devId] ?: if (isCurrent) summary.currentDeviceCountedSeconds else rawUsedSec
            val limitSec = if (isCurrent) {
                summary.currentDeviceLimitSeconds
            } else {
                LimitEngine.effectiveDeviceLimitMinutes(config, devId, dayKey, dayOfWeek)?.times(60)
            }
            val usedSec = if (limitSec != null) countedUsedSec else rawUsedSec
            val devProgress = UsageProgressPolicy.compute(
                usedSeconds = usedSec,
                limitSeconds = limitSec,
                warningThresholdSeconds = warningThresholdSec
            )
            val blocked = devProgress.status == UsageProgressStatus.BLOCKED
            val warning = devProgress.status == UsageProgressStatus.WARNING
            val label = when {
                limitSec == null -> "${LimitEngine.formatDuration(usedSec)} · ∞"
                limitSec <= 0 -> strings.blockedLabel
                blocked -> strings.finishedLabel(
                    LimitEngine.formatDuration(usedSec),
                    LimitEngine.formatDuration(limitSec)
                )
                else -> "${LimitEngine.formatDuration(usedSec)} / ${LimitEngine.formatDuration(limitSec)}"
            }
            WidgetDeviceRow(
                deviceId = devId,
                name = displayName,
                isCurrentDevice = isCurrent,
                timeLabel = label,
                progressPercent = devProgress.percent,
                isBlocked = blocked,
                isWarning = warning
            )
        }
        val deviceRows = allDeviceRows.take(MAX_DEVICE_ROWS)
        val deviceOverflow = (allDeviceRows.size - MAX_DEVICE_ROWS).coerceAtLeast(0)

        val enabledCats = summary.byCategory.values
            .filter { it.enabled }
            .sortedWith(
                compareByDescending<CategoryTotal> { it.blocked }
                    .thenBy { it.remainingSeconds ?: Int.MAX_VALUE }
                    .thenByDescending { it.usedSeconds }
            )

        val rows = enabledCats.take(MAX_ROWS).map { cat ->
            val displayUsed = if (cat.limitSeconds != null) cat.countedSeconds else cat.usedSeconds
            val catProgress = UsageProgressPolicy.compute(
                usedSeconds = displayUsed,
                limitSeconds = cat.limitSeconds,
                warningThresholdSeconds = warningThresholdSec,
                enabled = cat.enabled
            )
            val blocked = catProgress.status == UsageProgressStatus.BLOCKED
            val warning = catProgress.status == UsageProgressStatus.WARNING
            val label = when {
                cat.limitSeconds == null -> "${LimitEngine.formatDuration(displayUsed)} · ∞"
                cat.limitSeconds <= 0 -> strings.blockedLabel
                blocked -> strings.finishedLabel(
                    LimitEngine.formatDuration(displayUsed),
                    LimitEngine.formatDuration(cat.limitSeconds)
                )
                else -> "${LimitEngine.formatDuration(displayUsed)} / ${LimitEngine.formatDuration(cat.limitSeconds)}"
            }
            WidgetCategoryRow(
                name = cat.name,
                timeLabel = label,
                progressPercent = catProgress.percent,
                isBlocked = blocked,
                isWarning = warning
            )
        }

        val overflow = (enabledCats.size - MAX_ROWS).coerceAtLeast(0)
        val footer = buildString {
            append(strings.updatedPrefix(updatedTimeHm))
            when {
                isOffline && isPaired -> append(" · ${strings.footerOffline}")
                isParent -> append(" · ${strings.footerParent}")
                !isPaired -> append(" · ${strings.footerLocal}")
            }
        }

        val showDevices = sizeTier == WidgetSizeTier.MEDIUM || sizeTier == WidgetSizeTier.LARGE
        val showCategories = sizeTier == WidgetSizeTier.LARGE

        return WidgetDisplayModel(
            headerTitle = childName.ifBlank { config.childName },
            statusLabel = statusLabel,
            limitsSummary = limitsSummary,
            rows = rows,
            overflowCount = overflow,
            footerText = footer,
            isConfigured = true,
            status = status,
            sizeTier = sizeTier,
            showDevicesSection = showDevices,
            showCategoriesSection = showCategories,
            totalSection = totalSection,
            deviceRows = deviceRows,
            deviceOverflowCount = deviceOverflow
        )
    }
}

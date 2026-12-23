package it.mereu.tempofamiglia.domain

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
    val isConfigured: Boolean
)

/**
 * Formatta i dati del widget home in modo puro e testabile su JVM.
 */
object WidgetFormatter {
    const val MAX_ROWS = 4

    fun buildModel(
        childName: String,
        config: FamilyConfig,
        summary: DailySummary,
        isFirstRunCompleted: Boolean,
        isPaired: Boolean,
        isOffline: Boolean,
        updatedTimeHm: String
    ): WidgetDisplayModel {
        if (!isFirstRunCompleted) {
            return WidgetDisplayModel(
                headerTitle = "Tempo Famiglia",
                statusLabel = "Configura",
                limitsSummary = "Tocca per completare la configurazione iniziale.",
                rows = emptyList(),
                overflowCount = 0,
                footerText = "In attesa di configurazione",
                isConfigured = false
            )
        }

        val statusLabel = when {
            !isPaired -> "Locale"
            isOffline -> "Offline"
            else -> "Sincronizzato"
        }

        val limitsParts = buildList {
            if (summary.globalLimitSeconds != null) {
                add("Totale ${LimitEngine.formatDuration(summary.totalSeconds)} / ${LimitEngine.formatDuration(summary.globalLimitSeconds)}")
            }
            if (summary.currentDeviceLimitSeconds != null) {
                add("Dispositivo ${LimitEngine.formatDuration(summary.currentDeviceUsedSeconds)} / ${LimitEngine.formatDuration(summary.currentDeviceLimitSeconds)}")
            }
        }
        val limitsSummary = limitsParts.joinToString(" · ")

        val enabledCats = summary.byCategory.values
            .filter { it.enabled }
            .sortedWith(
                compareByDescending<CategoryTotal> { it.blocked }
                    .thenBy { it.remainingSeconds ?: Int.MAX_VALUE }
                    .thenByDescending { it.usedSeconds }
            )

        val rows = enabledCats.take(MAX_ROWS).map { cat ->
            val label = when {
                cat.limitSeconds == null -> "${LimitEngine.formatDuration(cat.usedSeconds)} · ∞"
                cat.blocked -> "Finito (${LimitEngine.formatDuration(cat.usedSeconds)}/${LimitEngine.formatDuration(cat.limitSeconds)})"
                else -> "Restano ${LimitEngine.formatDuration(cat.remainingSeconds ?: 0)}"
            }
            val pct = when {
                cat.limitSeconds == null -> if (cat.usedSeconds > 0) 15 else 0
                cat.limitSeconds <= 0 -> 100
                else -> ((cat.usedSeconds.toFloat() / cat.limitSeconds.toFloat()) * 100f).toInt().coerceIn(0, 100)
            }
            WidgetCategoryRow(
                name = cat.name,
                timeLabel = label,
                progressPercent = pct,
                isBlocked = cat.blocked,
                isWarning = cat.warning
            )
        }

        val overflow = (enabledCats.size - MAX_ROWS).coerceAtLeast(0)
        val footer = buildString {
            append("Agg. $updatedTimeHm")
            if (isOffline && isPaired) append(" · ultimi dati noti")
            else if (!isPaired) append(" · solo questo dispositivo")
        }

        return WidgetDisplayModel(
            headerTitle = childName.ifBlank { config.childName },
            statusLabel = statusLabel,
            limitsSummary = limitsSummary,
            rows = rows,
            overflowCount = overflow,
            footerText = footer,
            isConfigured = true
        )
    }
}

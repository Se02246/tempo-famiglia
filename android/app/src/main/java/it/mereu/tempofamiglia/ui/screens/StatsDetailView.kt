package it.mereu.tempofamiglia.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.BreakdownBarReference
import it.mereu.tempofamiglia.domain.CategoryAssignmentSource
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsPeriod
import it.mereu.tempofamiglia.domain.UsageProgressPolicy
import it.mereu.tempofamiglia.domain.UsageProgressStatus
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.DetailPageHeader
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.InteractiveStatsChart
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatsPeriodSelector
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

sealed class StatsDestination {
    data class Category(val categoryId: String) : StatsDestination()
    data class Device(val deviceId: String) : StatsDestination()
    data class Day(val dayKey: String) : StatsDestination()
    data class App(val packageName: String) : StatsDestination()
    data class History(val initialFromKey: String? = null, val initialToKey: String? = null) : StatsDestination()
}

private enum class HistoryPreset {
    D7, D30, D90, Y1, ALL, CUSTOM
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsDetailView(
    destination: StatsDestination,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    requireFreshPin: (() -> Unit) -> Unit = { it() },
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    onNavigate: (StatsDestination) -> Unit
) {
    val context = LocalContext.current
    var statsPeriod by remember { mutableStateOf(StatsPeriod.DAYS_7) }
    var compareEnabled by remember { mutableStateOf(false) }

    val report = remember(
        snapshot.cachedStatsReport,
        snapshot.remoteTotals,
        snapshot.localRecords,
        snapshot.deltas,
        snapshot.pendingDelta,
        statsPeriod,
        snapshot.todayDayKey,
        snapshot.activeGroupId
    ) {
        repo.currentStatsReport(statsPeriod, snapshot)
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val uncategorizedLabel = stringResource(R.string.stats_uncategorized)
    val uncategorizedColor = Color(0xFF607D8B)
    val categoryColors = remember(snapshot.config.categories, primaryColor, uncategorizedColor) {
        buildMap {
            snapshot.config.categories.forEach { put(it.id, parseHexColor(it.colorHex, primaryColor)) }
            put(StatsEngine.UNCATEGORIZED_CATEGORY_ID, uncategorizedColor)
        }
    }
    val categoryNames = remember(snapshot.config.categories, report.byCategory, uncategorizedLabel) {
        buildMap {
            report.byCategory.forEach { (id, c) -> put(id, c.name) }
            snapshot.config.categories.forEach { put(it.id, it.name) }
            put(StatsEngine.UNCATEGORIZED_CATEGORY_ID, uncategorizedLabel)
        }
    }
    val deviceNames = remember(snapshot.devices, report.byDevice, snapshot.deviceId, snapshot.deviceName) {
        buildMap {
            report.byDevice.forEach { (id, d) -> put(id, d.deviceName) }
            snapshot.devices.forEach { put(it.deviceId, it.deviceName) }
            put(snapshot.deviceId, snapshot.deviceName)
        }
    }

    val periodDisplayLabel = when (statsPeriod) {
        StatsPeriod.DAYS_7 -> stringResource(R.string.common_days_range_7)
        StatsPeriod.DAYS_30 -> stringResource(R.string.common_days_range_30)
        StatsPeriod.DAYS_90 -> stringResource(R.string.common_days_range_90)
        StatsPeriod.ALL -> stringResource(R.string.common_period_all)
    }

    val topBarTitle = when (destination) {
        is StatsDestination.Category -> if (destination.categoryId == StatsEngine.UNCATEGORIZED_CATEGORY_ID) {
            uncategorizedLabel
        } else {
            summary.byCategory[destination.categoryId]?.name
                ?: snapshot.config.categories.firstOrNull { it.id == destination.categoryId }?.name
                ?: report.byCategory[destination.categoryId]?.name
                ?: stringResource(R.string.common_category)
        }
        is StatsDestination.Device -> report.byDevice[destination.deviceId]?.deviceName
            ?: snapshot.devices.firstOrNull { it.deviceId == destination.deviceId }?.deviceName
            ?: if (destination.deviceId == snapshot.deviceId) snapshot.deviceName else stringResource(R.string.common_device)
        is StatsDestination.Day -> UiStrings.formatDayLabel(context, destination.dayKey, report.todayKey)
        is StatsDestination.App -> remember(destination.packageName) { repo.getAppLabel(destination.packageName) }
        is StatsDestination.History -> stringResource(R.string.history_title)
    }
    val topBarBreadcrumb = when (destination) {
        is StatsDestination.Category -> stringResource(R.string.breadcrumb_categories, topBarTitle)
        is StatsDestination.Device -> stringResource(R.string.breadcrumb_devices, topBarTitle)
        is StatsDestination.Day -> stringResource(R.string.breadcrumb_stats_day, topBarTitle)
        is StatsDestination.App -> stringResource(R.string.breadcrumb_apps, topBarTitle)
        is StatsDestination.History -> stringResource(R.string.breadcrumb_stats_history)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = topBarBreadcrumb,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = topBarTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back)
                        )
                    }
                },
                actions = {
                    if (report.isLocalOnly && destination !is StatsDestination.History) {
                        StatusBadge(
                            text = stringResource(R.string.stats_local_badge),
                            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (destination is StatsDestination.Category ||
                destination is StatsDestination.Device ||
                destination is StatsDestination.App
            ) {
                StatsPeriodSelector(
                    selected = statsPeriod,
                    onSelect = { statsPeriod = it }
                )
            }

            when (destination) {
                is StatsDestination.Category -> {
                    val isUncategorized = destination.categoryId == StatsEngine.UNCATEGORIZED_CATEGORY_ID
                    val catTotal = if (isUncategorized) null else summary.byCategory[destination.categoryId]
                    val catRule = if (isUncategorized) null else snapshot.config.categories.firstOrNull { it.id == destination.categoryId }
                    val catStats = report.byCategory[destination.categoryId]
                    val title = if (isUncategorized) {
                        uncategorizedLabel
                    } else {
                        catTotal?.name ?: catRule?.name ?: catStats?.name ?: destination.categoryId
                    }
                    val catColor = if (isUncategorized) uncategorizedColor else parseHexColor(catRule?.colorHex, primaryColor)
                    val todayUsedSecs = if (isUncategorized) summary.uncategorizedSeconds else (catTotal?.usedSeconds ?: 0)

                    ElevatedHeroCard {
                        val todayText = if (!isUncategorized && catTotal?.limitSeconds != null) {
                            if (catTotal.limitSeconds <= 0) {
                                "${stringResource(R.string.stats_today_no_limit, LimitEngine.formatDuration(todayUsedSecs))} · ${stringResource(R.string.controls_blocked_badge)}"
                            } else {
                                stringResource(
                                    R.string.stats_today_with_limit,
                                    LimitEngine.formatDuration(todayUsedSecs),
                                    LimitEngine.formatDuration(catTotal.limitSeconds)
                                )
                            }
                        } else {
                            stringResource(
                                R.string.stats_today_no_limit,
                                LimitEngine.formatDuration(todayUsedSecs)
                            )
                        }
                        DetailPageHeader(
                            breadcrumb = stringResource(R.string.breadcrumb_categories, title),
                            title = title,
                            subtitle = if (isUncategorized) {
                                stringResource(R.string.detail_subtitle_stats_uncategorized)
                            } else {
                                stringResource(R.string.detail_subtitle_stats_category, title)
                            },
                            icon = {
                                CategoryIconBadge(
                                    iconKey = if (isUncategorized) "other" else (catRule?.icon ?: "other"),
                                    colorHex = if (isUncategorized) "#607D8B" else (catRule?.colorHex ?: "#1A73E8"),
                                    size = 56.dp
                                )
                            },
                            scopeBadge = stringResource(R.string.scope_all_devices),
                            modifier = Modifier.padding(20.dp),
                            extraContent = {
                                Text(
                                    todayText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    stringResource(
                                        R.string.stats_period_total_label,
                                        periodDisplayLabel,
                                        LimitEngine.formatDuration(catStats?.totalSeconds ?: 0)
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (!isUncategorized && catTotal != null && catTotal.enabled) {
                                    val catDisplayed = if (catTotal.limitSeconds != null) catTotal.countedSeconds else catTotal.usedSeconds
                                    val catProgress = UsageProgressPolicy.compute(
                                        usedSeconds = catDisplayed,
                                        limitSeconds = catTotal.limitSeconds,
                                        warningThresholdSeconds = snapshot.config.warningThresholdMinutes * 60,
                                        enabled = catTotal.enabled
                                    )
                                    val catBarColor = when (catProgress.status) {
                                        UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                        UsageProgressStatus.WARNING -> TempoTheme.extended.warning
                                        else -> catColor
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    HorizontalUsageBar(
                                        progress = catProgress.fraction,
                                        color = catBarColor,
                                        height = 6.dp
                                    )
                                }
                            }
                        )
                    }

                    SectionHeader(title = stringResource(R.string.stats_trend_period, periodDisplayLabel))
                    SurfaceCard {
                        val chartPoints = remember(report, destination.categoryId) {
                            StatsEngine.buildCategoryChartPoints(report, destination.categoryId)
                        }
                        val comparison = remember(report, destination.categoryId, catStats) {
                            report.previousPeriod?.let { prev ->
                                StatsEngine.computeComparison(
                                    currentSeconds = catStats?.totalSeconds ?: 0,
                                    previousSeconds = prev.byCategory[destination.categoryId] ?: 0,
                                    previousFromKey = prev.fromKey,
                                    previousToKey = prev.toKey
                                )
                            }
                        }
                        Column(modifier = Modifier.padding(16.dp)) {
                            InteractiveStatsChart(
                                points = chartPoints,
                                todayKey = report.todayKey,
                                comparison = comparison,
                                compareEnabled = compareEnabled && comparison != null,
                                onCompareToggle = if (comparison != null) {
                                    { compareEnabled = it }
                                } else null,
                                barColor = catColor,
                                categoryColors = categoryColors,
                                categoryNames = categoryNames,
                                deviceNames = deviceNames,
                                stackedByCategory = false,
                                showLegend = true,
                                onOpenDay = { onNavigate(StatsDestination.Day(it)) },
                                onOpenPeriodRange = { from, to -> onNavigate(StatsDestination.History(from, to)) },
                                onOpenDevice = { onNavigate(StatsDestination.Device(it)) }
                            )
                        }
                    }

                    val devEntries = (catStats?.byDevice ?: emptyMap()).entries.sortedByDescending { it.value }
                    if (devEntries.isNotEmpty()) {
                        val periodDayKeys = remember(report.daysList) { report.daysList.map { it.dayKey } }
                        val catPeriodLimitSummary = remember(catRule, snapshot.config, periodDayKeys, isUncategorized) {
                            if (isUncategorized) null
                            else StatsEngine.computeCategoryPeriodLimitSummary(catRule, snapshot.config, periodDayKeys)
                        }
                        val catPeriodTotal = (catStats?.totalSeconds ?: devEntries.sumOf { it.value }).coerceAtLeast(0)
                        SectionHeader(title = stringResource(R.string.stats_by_device_label, periodDisplayLabel))
                        SurfaceCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                devEntries.forEach { (devId, secs) ->
                                    val devName = deviceNames[devId] ?: devId
                                    val devPeriodLimitSummary = StatsEngine.computeDevicePeriodLimitSummary(
                                        devId,
                                        snapshot.config,
                                        periodDayKeys
                                    )
                                    val devPeriodTotalSec = report.byDevice[devId]?.totalSeconds ?: secs
                                    val barMetrics = StatsEngine.computeCategoryDeviceBar(
                                        deviceCategorySeconds = secs,
                                        categoryPeriodTotalSeconds = catPeriodTotal,
                                        deviceCount = devEntries.size,
                                        categoryPeriodLimitSeconds = catPeriodLimitSummary?.totalLimitSeconds,
                                        devicePeriodLimitSeconds = devPeriodLimitSummary?.totalLimitSeconds,
                                        devicePeriodTotalSeconds = devPeriodTotalSec,
                                        periodDays = catPeriodLimitSummary?.periodDays ?: periodDayKeys.size.coerceAtLeast(1),
                                        uniformDailyLimitSeconds = catPeriodLimitSummary?.uniformDailyLimitSeconds,
                                        devicePeriodDays = devPeriodLimitSummary?.periodDays ?: periodDayKeys.size.coerceAtLeast(1),
                                        deviceUniformDailyLimitSeconds = devPeriodLimitSummary?.uniformDailyLimitSeconds
                                    )
                                    val barLabel = when (barMetrics.referenceType) {
                                        BreakdownBarReference.PERIOD_LIMIT -> {
                                            val ref = barMetrics.referenceSeconds ?: 0
                                            when {
                                                ref <= 0 -> stringResource(R.string.stats_bar_ref_cat_limit_blocked)
                                                barMetrics.periodDays <= 1 -> stringResource(
                                                    R.string.stats_bar_ref_cat_limit_1d,
                                                    barMetrics.percent ?: 0,
                                                    LimitEngine.formatDuration(ref)
                                                )
                                                barMetrics.uniformDailyLimitSeconds != null -> stringResource(
                                                    R.string.stats_bar_ref_cat_limit_daily,
                                                    barMetrics.percent ?: 0,
                                                    barMetrics.periodDays,
                                                    LimitEngine.formatDuration(ref),
                                                    LimitEngine.formatDuration(barMetrics.uniformDailyLimitSeconds)
                                                )
                                                else -> stringResource(
                                                    R.string.stats_bar_ref_cat_limit,
                                                    barMetrics.percent ?: 0,
                                                    barMetrics.periodDays,
                                                    LimitEngine.formatDuration(ref)
                                                )
                                            }
                                        }
                                        BreakdownBarReference.DEVICE_PERIOD_LIMIT -> {
                                            val ref = barMetrics.referenceSeconds ?: 0
                                            when {
                                                ref <= 0 -> stringResource(R.string.stats_bar_ref_dev_limit_blocked)
                                                barMetrics.periodDays <= 1 -> stringResource(
                                                    R.string.stats_bar_ref_dev_limit_1d,
                                                    barMetrics.percent ?: 0,
                                                    LimitEngine.formatDuration(ref)
                                                )
                                                barMetrics.uniformDailyLimitSeconds != null -> stringResource(
                                                    R.string.stats_bar_ref_dev_limit_daily,
                                                    barMetrics.percent ?: 0,
                                                    barMetrics.periodDays,
                                                    LimitEngine.formatDuration(ref),
                                                    LimitEngine.formatDuration(barMetrics.uniformDailyLimitSeconds)
                                                )
                                                else -> stringResource(
                                                    R.string.stats_bar_ref_dev_limit,
                                                    barMetrics.percent ?: 0,
                                                    barMetrics.periodDays,
                                                    LimitEngine.formatDuration(ref)
                                                )
                                            }
                                        }
                                        BreakdownBarReference.CATEGORY_SHARE -> stringResource(
                                            R.string.stats_bar_ref_cat_share,
                                            barMetrics.percent ?: 0,
                                            LimitEngine.formatDuration(barMetrics.referenceSeconds ?: 0)
                                        )
                                        BreakdownBarReference.DEVICE_TOTAL_SHARE -> stringResource(
                                            R.string.stats_bar_ref_dev_total_share,
                                            barMetrics.percent ?: 0,
                                            devName,
                                            LimitEngine.formatDuration(barMetrics.referenceSeconds ?: 0)
                                        )
                                        BreakdownBarReference.UNLIMITED_NO_LIMIT ->
                                            stringResource(R.string.stats_bar_ref_unlimited_cat_only)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onNavigate(StatsDestination.Device(devId)) },
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                devName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    LimitEngine.formatDuration(secs),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = stringResource(R.string.today_open_device_cd),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        HorizontalUsageBar(
                                            barMetrics.fraction,
                                            catColor,
                                            6.dp
                                        )
                                        Text(
                                            text = barLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val pkgs = if (isUncategorized) {
                        ((catStats?.byPackage?.keys ?: emptySet()) +
                            summary.byPackage.values.filter { it.categoryId == null && it.usedSeconds > 0 }.map { it.packageName })
                            .distinct()
                    } else {
                        ((catStats?.byPackage?.keys ?: emptySet()) + (catRule?.packages ?: emptyList())).distinct()
                    }
                    SectionHeader(title = stringResource(R.string.stats_apps_in_category, title))
                    SurfaceCard {
                        if (pkgs.isEmpty()) {
                            Text(
                                stringResource(R.string.stats_no_apps_in_category),
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val sortedPkgs = pkgs.sortedByDescending { catStats?.byPackage?.get(it) ?: 0 }
                            sortedPkgs.forEachIndexed { idx, pkg ->
                                val label = remember(pkg) { repo.getAppLabel(pkg) }
                                val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                val todayApp = summary.byPackage[pkg]?.usedSeconds ?: 0
                                val periodApp = catStats?.byPackage?.get(pkg) ?: 0
                                ListItem(
                                    modifier = Modifier.clickable { onNavigate(StatsDestination.App(pkg)) },
                                    leadingContent = { AppIconImage(icon, label, 38.dp) },
                                    headlineContent = {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            stringResource(R.string.stats_today_no_limit, LimitEngine.formatDuration(todayApp)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                LimitEngine.formatDuration(periodApp),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = MaterialTheme.colorScheme.onSurface,
                                        supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                                if (idx < sortedPkgs.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }

                is StatsDestination.Device -> {
                    val devStats = report.byDevice[destination.deviceId]
                    val devName = deviceNames[destination.deviceId] ?: destination.deviceId
                    val isThisDevice = destination.deviceId == snapshot.deviceId
                    val todayUsed = summary.byDeviceSeconds[destination.deviceId] ?: 0

                    ElevatedHeroCard {
                        DetailPageHeader(
                            breadcrumb = stringResource(R.string.breadcrumb_devices, devName),
                            title = devName,
                            subtitle = if (isThisDevice) {
                                stringResource(R.string.detail_subtitle_stats_device_this)
                            } else {
                                stringResource(R.string.detail_subtitle_stats_device_other, devName)
                            },
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Phone,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            },
                            scopeBadge = if (isThisDevice) {
                                stringResource(R.string.scope_this_device_only)
                            } else {
                                stringResource(R.string.scope_named_device_only, devName)
                            },
                            modifier = Modifier.padding(20.dp),
                            extraContent = {
                                val devCountedToday = summary.byDeviceCountedSeconds[destination.deviceId] ?: todayUsed
                                val devLimitSec = LimitEngine.effectiveDeviceLimitMinutes(
                                    config = snapshot.config,
                                    deviceId = destination.deviceId,
                                    dayKey = LocalStore.currentRomeDayKey(),
                                    dayOfWeek = LocalStore.currentRomeDayOfWeek()
                                )?.times(60)
                                Text(
                                    stringResource(R.string.stats_today_no_limit, LimitEngine.formatDuration(todayUsed)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    stringResource(
                                        R.string.stats_period_total_label,
                                        periodDisplayLabel,
                                        LimitEngine.formatDuration(devStats?.totalSeconds ?: 0)
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val devDisplayed = if (devLimitSec != null) devCountedToday else todayUsed
                                val devProgress = UsageProgressPolicy.compute(
                                    usedSeconds = devDisplayed,
                                    limitSeconds = devLimitSec,
                                    warningThresholdSeconds = snapshot.config.warningThresholdMinutes * 60
                                )
                                val devBarColor = when (devProgress.status) {
                                    UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                    UsageProgressStatus.WARNING -> TempoTheme.extended.warning
                                    else -> primaryColor
                                }
                                Spacer(Modifier.height(6.dp))
                                HorizontalUsageBar(
                                    progress = devProgress.fraction,
                                    color = devBarColor,
                                    height = 6.dp
                                )
                            }
                        )
                    }

                    SectionHeader(title = stringResource(R.string.stats_daily_history_label, periodDisplayLabel))
                    SurfaceCard {
                        val chartPoints = remember(report, destination.deviceId) {
                            StatsEngine.buildDeviceChartPoints(report, destination.deviceId)
                        }
                        val comparison = remember(report, destination.deviceId, devStats) {
                            report.previousPeriod?.let { prev ->
                                StatsEngine.computeComparison(
                                    currentSeconds = devStats?.totalSeconds ?: 0,
                                    previousSeconds = prev.byDevice[destination.deviceId] ?: 0,
                                    previousFromKey = prev.fromKey,
                                    previousToKey = prev.toKey
                                )
                            }
                        }
                        Column(modifier = Modifier.padding(16.dp)) {
                            InteractiveStatsChart(
                                points = chartPoints,
                                todayKey = report.todayKey,
                                comparison = comparison,
                                compareEnabled = compareEnabled && comparison != null,
                                onCompareToggle = if (comparison != null) {
                                    { compareEnabled = it }
                                } else null,
                                barColor = primaryColor,
                                categoryColors = categoryColors,
                                categoryNames = categoryNames,
                                deviceNames = deviceNames,
                                stackedByCategory = report.records.isNotEmpty(),
                                showLegend = true,
                                onOpenDay = { onNavigate(StatsDestination.Day(it)) },
                                onOpenPeriodRange = { from, to -> onNavigate(StatsDestination.History(from, to)) },
                                onOpenCategory = { onNavigate(StatsDestination.Category(it)) }
                            )
                        }
                    }

                    val catEntries = (devStats?.byCategory ?: emptyMap()).entries.sortedByDescending { it.value }
                    if (catEntries.isNotEmpty()) {
                        val periodDayKeys = remember(report.daysList) { report.daysList.map { it.dayKey } }
                        val devPeriodTotal = (devStats?.totalSeconds ?: catEntries.sumOf { it.value }).coerceAtLeast(0)
                        SectionHeader(title = stringResource(R.string.stats_categories_on_device_label, periodDisplayLabel))
                        SurfaceCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                catEntries.forEach { (catId, secs) ->
                                    val isUncat = catId == StatsEngine.UNCATEGORIZED_CATEGORY_ID
                                    val cRule = if (isUncat) null else snapshot.config.categories.firstOrNull { it.id == catId }
                                    val col = if (isUncat) uncategorizedColor else parseHexColor(cRule?.colorHex, primaryColor)
                                    val catPeriodLimitSummary = if (isUncat) null
                                        else StatsEngine.computeCategoryPeriodLimitSummary(
                                            cRule,
                                            snapshot.config,
                                            periodDayKeys
                                        )
                                    val barMetrics = StatsEngine.computeDeviceCategoryBar(
                                        categoryDeviceSeconds = secs,
                                        devicePeriodTotalSeconds = devPeriodTotal,
                                        categoryCount = catEntries.size,
                                        categoryPeriodLimitSeconds = catPeriodLimitSummary?.totalLimitSeconds,
                                        periodDays = catPeriodLimitSummary?.periodDays ?: periodDayKeys.size.coerceAtLeast(1),
                                        uniformDailyLimitSeconds = catPeriodLimitSummary?.uniformDailyLimitSeconds
                                    )
                                    val barLabel = when (barMetrics.referenceType) {
                                        BreakdownBarReference.PERIOD_LIMIT -> {
                                            val ref = barMetrics.referenceSeconds ?: 0
                                            when {
                                                ref <= 0 -> stringResource(R.string.stats_bar_ref_cat_limit_blocked)
                                                barMetrics.periodDays <= 1 -> stringResource(
                                                    R.string.stats_bar_ref_cat_limit_1d,
                                                    barMetrics.percent ?: 0,
                                                    LimitEngine.formatDuration(ref)
                                                )
                                                barMetrics.uniformDailyLimitSeconds != null -> stringResource(
                                                    R.string.stats_bar_ref_cat_limit_daily,
                                                    barMetrics.percent ?: 0,
                                                    barMetrics.periodDays,
                                                    LimitEngine.formatDuration(ref),
                                                    LimitEngine.formatDuration(barMetrics.uniformDailyLimitSeconds)
                                                )
                                                else -> stringResource(
                                                    R.string.stats_bar_ref_cat_limit,
                                                    barMetrics.percent ?: 0,
                                                    barMetrics.periodDays,
                                                    LimitEngine.formatDuration(ref)
                                                )
                                            }
                                        }
                                        BreakdownBarReference.DEVICE_TOTAL_SHARE -> stringResource(
                                            R.string.stats_bar_ref_dev_cat_share,
                                            barMetrics.percent ?: 0,
                                            LimitEngine.formatDuration(barMetrics.referenceSeconds ?: 0)
                                        )
                                        else -> stringResource(R.string.stats_bar_ref_unlimited_dev_only)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onNavigate(StatsDestination.Category(catId)) },
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                categoryNames[catId] ?: catId,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    LimitEngine.formatDuration(secs),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = stringResource(R.string.today_open_category_cd),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        HorizontalUsageBar(barMetrics.fraction, col, 6.dp)
                                        Text(
                                            text = barLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val pkgEntries = (devStats?.byPackage ?: emptyMap()).entries.sortedByDescending { it.value }.take(12)
                    if (pkgEntries.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.stats_top_apps_label, periodDisplayLabel))
                        SurfaceCard {
                            pkgEntries.forEachIndexed { idx, (pkg, secs) ->
                                val label = remember(pkg) { repo.getAppLabel(pkg) }
                                val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                ListItem(
                                    modifier = Modifier.clickable { onNavigate(StatsDestination.App(pkg)) },
                                    leadingContent = { AppIconImage(icon, label, 36.dp) },
                                    headlineContent = {
                                        Text(
                                            label,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                LimitEngine.formatDuration(secs),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = MaterialTheme.colorScheme.onSurface,
                                        supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                                if (idx < pkgEntries.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }

                is StatsDestination.Day -> {
                    val fullReport = remember(
                        snapshot.cachedStatsReport,
                        snapshot.remoteTotals,
                        snapshot.localRecords,
                        snapshot.deltas,
                        snapshot.pendingDelta,
                        snapshot.todayDayKey,
                        snapshot.activeGroupId
                    ) {
                        repo.currentStatsReport(StatsPeriod.ALL, snapshot)
                    }
                    val dayEntry = fullReport.daysList.firstOrNull { it.dayKey == destination.dayKey }
                    val dayLabel = UiStrings.formatDayLabel(context, destination.dayKey, fullReport.todayKey)
                    val dayTitle = "$dayLabel (${destination.dayKey})"

                    ElevatedHeroCard {
                        DetailPageHeader(
                            breadcrumb = stringResource(R.string.breadcrumb_stats_day, dayLabel),
                            title = dayTitle,
                            subtitle = stringResource(R.string.detail_subtitle_stats_day, dayLabel),
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DateRange,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            },
                            scopeBadge = stringResource(R.string.scope_all_devices),
                            modifier = Modifier.padding(20.dp),
                            extraContent = {
                                Text(
                                    stringResource(R.string.stats_day_total, LimitEngine.formatDuration(dayEntry?.totalSeconds ?: 0)),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )
                    }

                    if (dayEntry == null || dayEntry.totalSeconds == 0) {
                        SurfaceCard {
                            Text(
                                stringResource(R.string.stats_day_empty),
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        if (dayEntry.byCategory.isNotEmpty()) {
                            SectionHeader(title = stringResource(R.string.stats_section_categories))
                            SurfaceCard {
                                val cats = dayEntry.byCategory.entries.sortedByDescending { it.value }
                                cats.forEachIndexed { idx, (catId, secs) ->
                                    val cName = if (catId == StatsEngine.UNCATEGORIZED_CATEGORY_ID) {
                                        uncategorizedLabel
                                    } else {
                                        snapshot.config.categories.firstOrNull { it.id == catId }?.name
                                            ?: fullReport.byCategory[catId]?.name ?: catId
                                    }
                                    ListItem(
                                        modifier = Modifier.clickable { onNavigate(StatsDestination.Category(catId)) },
                                        headlineContent = { Text(cName, color = MaterialTheme.colorScheme.onSurface) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        colors = ListItemDefaults.colors(
                                            containerColor = Color.Transparent,
                                            headlineColor = MaterialTheme.colorScheme.onSurface,
                                            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    if (idx < cats.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (dayEntry.byDevice.isNotEmpty()) {
                            SectionHeader(title = stringResource(R.string.stats_section_devices))
                            SurfaceCard {
                                val devs = dayEntry.byDevice.entries.sortedByDescending { it.value }
                                devs.forEachIndexed { idx, (devId, secs) ->
                                    val dName = fullReport.byDevice[devId]?.deviceName
                                        ?: snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName
                                        ?: if (devId == snapshot.deviceId) snapshot.deviceName else devId
                                    ListItem(
                                        modifier = Modifier.clickable { onNavigate(StatsDestination.Device(devId)) },
                                        headlineContent = { Text(dName, color = MaterialTheme.colorScheme.onSurface) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        colors = ListItemDefaults.colors(
                                            containerColor = Color.Transparent,
                                            headlineColor = MaterialTheme.colorScheme.onSurface,
                                            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    if (idx < devs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (dayEntry.byPackage.isNotEmpty()) {
                            SectionHeader(title = stringResource(R.string.stats_section_apps))
                            SurfaceCard {
                                val pkgs = dayEntry.byPackage.entries.sortedByDescending { it.value }
                                pkgs.forEachIndexed { idx, (pkg, secs) ->
                                    val label = remember(pkg) { repo.getAppLabel(pkg) }
                                    val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                    ListItem(
                                        modifier = Modifier.clickable { onNavigate(StatsDestination.App(pkg)) },
                                        leadingContent = { AppIconImage(icon, label, 36.dp) },
                                        headlineContent = { Text(label, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        colors = ListItemDefaults.colors(
                                            containerColor = Color.Transparent,
                                            headlineColor = MaterialTheme.colorScheme.onSurface,
                                            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    if (idx < pkgs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is StatsDestination.App -> {
                    val pkg = destination.packageName
                    val label = remember(pkg) { repo.getAppLabel(pkg) }
                    val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                    val pkgStats = report.byPackage[pkg]
                    val todayUsed = summary.byPackage[pkg]?.usedSeconds ?: 0
                    val resolved = LimitEngine.resolveCategoryStatus(snapshot.config, pkg)
                    val appColor = resolved.category?.let { parseHexColor(it.colorHex, primaryColor) } ?: primaryColor

                    ElevatedHeroCard {
                        DetailPageHeader(
                            breadcrumb = stringResource(R.string.breadcrumb_apps, label),
                            title = label,
                            subtitle = stringResource(R.string.detail_subtitle_stats_app, label),
                            icon = { AppIconImage(icon, label, 56.dp) },
                            scopeBadge = stringResource(R.string.scope_all_devices),
                            modifier = Modifier.padding(20.dp),
                            extraContent = {
                                Text(
                                    pkg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    stringResource(
                                        R.string.stats_app_summary_label,
                                        LimitEngine.formatDuration(todayUsed),
                                        periodDisplayLabel,
                                        LimitEngine.formatDuration(pkgStats?.totalSeconds ?: 0)
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val appLimitSec = summary.byPackage[pkg]?.limitSeconds
                                if (appLimitSec != null) {
                                    val appProgress = UsageProgressPolicy.compute(
                                        usedSeconds = todayUsed,
                                        limitSeconds = appLimitSec,
                                        warningThresholdSeconds = snapshot.config.warningThresholdMinutes * 60
                                    )
                                    val appBarColor = when (appProgress.status) {
                                        UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                        UsageProgressStatus.WARNING -> TempoTheme.extended.warning
                                        else -> appColor
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    HorizontalUsageBar(
                                        progress = appProgress.fraction,
                                        color = appBarColor,
                                        height = 6.dp
                                    )
                                }
                            }
                        )
                    }

                    if (resolved.category != null) {
                        val catAccent = parseHexColor(resolved.category.colorHex, primaryColor)
                        StatusBadge(
                            text = stringResource(R.string.stats_app_category_badge, resolved.category.name),
                            textColor = catAccent,
                            backgroundColor = harmonizedCategoryContainer(catAccent, TempoTheme.extended.isDark)
                        )
                    } else {
                        val badgeText = stringResource(
                            if (resolved.source == CategoryAssignmentSource.EXEMPT) R.string.stats_app_always_free_badge
                            else R.string.stats_app_uncategorized_badge
                        )
                        StatusBadge(
                            text = badgeText,
                            textColor = uncategorizedColor,
                            backgroundColor = harmonizedCategoryContainer(uncategorizedColor, TempoTheme.extended.isDark)
                        )
                    }

                    SectionHeader(title = stringResource(R.string.stats_trend_period, periodDisplayLabel))
                    SurfaceCard {
                        val chartPoints = remember(report, pkg) {
                            StatsEngine.buildAppChartPoints(report, pkg)
                        }
                        val comparison = remember(report, pkg, pkgStats) {
                            report.previousPeriod?.let { prev ->
                                StatsEngine.computeComparison(
                                    currentSeconds = pkgStats?.totalSeconds ?: 0,
                                    previousSeconds = prev.byPackage[pkg] ?: 0,
                                    previousFromKey = prev.fromKey,
                                    previousToKey = prev.toKey
                                )
                            }
                        }
                        Column(modifier = Modifier.padding(16.dp)) {
                            InteractiveStatsChart(
                                points = chartPoints,
                                todayKey = report.todayKey,
                                comparison = comparison,
                                compareEnabled = compareEnabled && comparison != null,
                                onCompareToggle = if (comparison != null) {
                                    { compareEnabled = it }
                                } else null,
                                barColor = appColor,
                                categoryColors = categoryColors,
                                categoryNames = categoryNames,
                                deviceNames = deviceNames,
                                stackedByCategory = false,
                                showLegend = true,
                                onOpenDay = { onNavigate(StatsDestination.Day(it)) },
                                onOpenPeriodRange = { from, to -> onNavigate(StatsDestination.History(from, to)) },
                                onOpenDevice = { onNavigate(StatsDestination.Device(it)) }
                            )
                        }
                    }

                    val devEntries = (pkgStats?.byDevice ?: emptyMap()).entries.sortedByDescending { it.value }
                    if (devEntries.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.stats_by_device_label, periodDisplayLabel))
                        SurfaceCard {
                            devEntries.forEachIndexed { idx, (devId, secs) ->
                                val dName = deviceNames[devId] ?: devId
                                ListItem(
                                    modifier = Modifier.clickable { onNavigate(StatsDestination.Device(devId)) },
                                    headlineContent = { Text(dName, color = MaterialTheme.colorScheme.onSurface) },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                LimitEngine.formatDuration(secs),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = MaterialTheme.colorScheme.onSurface,
                                        supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                                if (idx < devEntries.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }

                is StatsDestination.History -> {
                    FullHistoryContent(
                        initialFromKey = destination.initialFromKey,
                        initialToKey = destination.initialToKey,
                        repo = repo,
                        snapshot = snapshot,
                        requireFreshPin = requireFreshPin,
                        onShowMessage = onShowMessage,
                        onOpenDay = { onNavigate(StatsDestination.Day(it)) },
                        onOpenCategory = { onNavigate(StatsDestination.Category(it)) },
                        onOpenDevice = { onNavigate(StatsDestination.Device(it)) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullHistoryContent(
    initialFromKey: String?,
    initialToKey: String?,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    requireFreshPin: (() -> Unit) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenDay: (String) -> Unit,
    onOpenCategory: (String) -> Unit,
    onOpenDevice: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val todayKey = remember(snapshot.todayDayKey) { LocalStore.currentRomeDayKey() }

    LaunchedEffect(snapshot.isPaired, snapshot.activeGroupId) {
        if (snapshot.isPaired) {
            repo.refreshStats(all = true)
        }
    }

    var preset by remember(initialFromKey, initialToKey) {
        mutableStateOf(
            if (!initialFromKey.isNullOrBlank() && !initialToKey.isNullOrBlank()) HistoryPreset.CUSTOM
            else HistoryPreset.D30
        )
    }
    var customFrom by remember(initialFromKey, todayKey) {
        mutableStateOf(initialFromKey?.takeIf { StatsEngine.isValidDayKey(it) } ?: StatsEngine.shiftDayKey(todayKey, -29))
    }
    var customTo by remember(initialToKey, todayKey) {
        mutableStateOf(initialToKey?.takeIf { StatsEngine.isValidDayKey(it) } ?: todayKey)
    }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedDeviceId by remember { mutableStateOf<String?>(null) }
    var compareEnabled by remember { mutableStateOf(false) }
    var visibleDaysCount by remember(preset, customFrom, customTo, selectedCategoryId, selectedDeviceId) {
        mutableIntStateOf(30)
    }
    var pendingExportFormat by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteAllSelected by remember { mutableStateOf(true) }

    val allReport = remember(
        snapshot.cachedStatsReport,
        snapshot.remoteTotals,
        snapshot.localRecords,
        snapshot.deltas,
        snapshot.pendingDelta,
        snapshot.todayDayKey,
        snapshot.activeGroupId
    ) {
        repo.currentStatsReport(StatsPeriod.ALL, snapshot)
    }

    val effectiveRange: Pair<String?, String?> = when (preset) {
        HistoryPreset.D7 -> StatsEngine.shiftDayKey(todayKey, -6) to todayKey
        HistoryPreset.D30 -> StatsEngine.shiftDayKey(todayKey, -29) to todayKey
        HistoryPreset.D90 -> StatsEngine.shiftDayKey(todayKey, -89) to todayKey
        HistoryPreset.Y1 -> StatsEngine.shiftDayKey(todayKey, -364) to todayKey
        HistoryPreset.ALL -> null to null
        HistoryPreset.CUSTOM -> {
            val safeFrom = if (customFrom <= customTo) customFrom else customTo
            val safeTo = if (customFrom <= customTo) customTo else customFrom
            safeFrom to safeTo
        }
    }

    val rangeReport = remember(allReport, effectiveRange, snapshot.config, snapshot.todayDayKey) {
        val (f, t) = effectiveRange
        if (f == null || t == null) allReport
        else repo.currentStatsReportForRange(f, t, snapshot)
    }

    val filteredReport = remember(rangeReport, selectedCategoryId, selectedDeviceId) {
        StatsEngine.filterReport(rangeReport, selectedCategoryId, selectedDeviceId)
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val uncategorizedLabel = stringResource(R.string.stats_uncategorized)
    val uncategorizedColor = Color(0xFF607D8B)
    val categoryColors = remember(snapshot.config.categories, primaryColor, uncategorizedColor) {
        buildMap {
            snapshot.config.categories.forEach { put(it.id, parseHexColor(it.colorHex, primaryColor)) }
            put(StatsEngine.UNCATEGORIZED_CATEGORY_ID, uncategorizedColor)
        }
    }
    val categoryNames = remember(snapshot.config.categories, allReport.byCategory, uncategorizedLabel) {
        buildMap {
            allReport.byCategory.forEach { (id, c) -> put(id, c.name) }
            snapshot.config.categories.forEach { put(it.id, it.name) }
            if (allReport.byCategory.containsKey(StatsEngine.UNCATEGORIZED_CATEGORY_ID)) {
                put(StatsEngine.UNCATEGORIZED_CATEGORY_ID, uncategorizedLabel)
            }
        }
    }
    val deviceNames = remember(snapshot.devices, allReport.byDevice, snapshot.deviceId, snapshot.deviceName) {
        buildMap {
            allReport.byDevice.forEach { (id, d) -> put(id, d.deviceName) }
            snapshot.devices.forEach { put(it.deviceId, it.deviceName) }
            put(snapshot.deviceId, snapshot.deviceName)
        }
    }

    val totalRecordedDays = remember(allReport) {
        allReport.daysList.count { it.totalSeconds > 0 }
    }
    val storageSizeText = remember(allReport, snapshot.localRecords) {
        val count = if (allReport.records.isNotEmpty()) allReport.records.size else snapshot.localRecords.size
        StatsEngine.formatStorageSize(StatsEngine.estimateStorageBytes(count))
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            try {
                val (content, fromServer) = repo.exportHistory(
                    format = "csv",
                    fromKey = effectiveRange.first,
                    toKey = effectiveRange.second,
                    categoryIdFilter = selectedCategoryId,
                    deviceIdFilter = selectedDeviceId
                )
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(content)
                    } ?: error("OutputStream null")
                }
                onShowMessage(
                    context.getString(
                        if (fromServer) R.string.history_export_success_server
                        else R.string.history_export_success_local,
                        "CSV"
                    )
                )
            } catch (t: Throwable) {
                onShowMessage(context.getString(R.string.history_export_error, t.message ?: t.javaClass.simpleName))
            } finally {
                exporting = false
                pendingExportFormat = null
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            try {
                val (content, fromServer) = repo.exportHistory(
                    format = "json",
                    fromKey = effectiveRange.first,
                    toKey = effectiveRange.second,
                    categoryIdFilter = selectedCategoryId,
                    deviceIdFilter = selectedDeviceId
                )
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(content)
                    } ?: error("OutputStream null")
                }
                onShowMessage(
                    context.getString(
                        if (fromServer) R.string.history_export_success_server
                        else R.string.history_export_success_local,
                        "JSON"
                    )
                )
            } catch (t: Throwable) {
                onShowMessage(context.getString(R.string.history_export_error, t.message ?: t.javaClass.simpleName))
            } finally {
                exporting = false
                pendingExportFormat = null
            }
        }
    }

    fun pickDate(currentKey: String, onPicked: (String) -> Unit) {
        val parsed = runCatching { LocalDate.parse(currentKey) }.getOrNull() ?: LocalDate.parse(todayKey)
        DatePickerDialog(
            context,
            { _, y, m, d ->
                onPicked(LocalDate.of(y, m + 1, d).toString())
            },
            parsed.year,
            parsed.monthValue - 1,
            parsed.dayOfMonth
        ).show()
    }

    ElevatedHeroCard {
        DetailPageHeader(
            breadcrumb = stringResource(R.string.breadcrumb_stats_history),
            title = stringResource(R.string.history_title),
            subtitle = stringResource(R.string.history_permanent_note),
            icon = {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DateRange,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            },
            scopeBadge = stringResource(R.string.history_storage_badge, totalRecordedDays, storageSizeText),
            modifier = Modifier.padding(20.dp)
        )
    }

    // Period search and filters
    SectionHeader(title = stringResource(R.string.history_filter_header))
    SurfaceCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val presetItems = listOf(
                    HistoryPreset.D7 to stringResource(R.string.common_days_range_7),
                    HistoryPreset.D30 to stringResource(R.string.common_days_range_30),
                    HistoryPreset.D90 to stringResource(R.string.common_days_range_90),
                    HistoryPreset.Y1 to stringResource(R.string.history_preset_1y),
                    HistoryPreset.ALL to stringResource(R.string.common_period_all),
                    HistoryPreset.CUSTOM to stringResource(R.string.history_preset_custom)
                )
                presetItems.forEach { (p, lbl) ->
                    FilterChip(
                        selected = preset == p,
                        onClick = { preset = p },
                        label = { Text(lbl) }
                    )
                }
            }

            if (preset == HistoryPreset.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            pickDate(customFrom) { picked ->
                                customFrom = picked
                                if (customFrom > customTo) customTo = picked
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            stringResource(R.string.history_from_date, customFrom),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            pickDate(customTo) { picked ->
                                customTo = picked
                                if (customTo < customFrom) customFrom = picked
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            stringResource(R.string.history_to_date, customTo),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Category filter
            val availableCats = categoryNames.entries
                .sortedWith(
                    compareBy<Map.Entry<String, String>> { it.key == StatsEngine.UNCATEGORIZED_CATEGORY_ID }
                        .thenBy { it.value.lowercase() }
                )
            if (availableCats.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text(stringResource(R.string.history_filter_all_categories)) }
                    )
                    availableCats.forEach { (catId, name) ->
                        FilterChip(
                            selected = selectedCategoryId == catId,
                            onClick = { selectedCategoryId = if (selectedCategoryId == catId) null else catId },
                            label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }

            // Device filter (when multiple devices exist)
            val availableDevs = deviceNames.entries.sortedBy { it.value.lowercase() }
            if (availableDevs.size > 1) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FilterChip(
                        selected = selectedDeviceId == null,
                        onClick = { selectedDeviceId = null },
                        label = { Text(stringResource(R.string.history_filter_all_devices)) }
                    )
                    availableDevs.forEach { (devId, name) ->
                        FilterChip(
                            selected = selectedDeviceId == devId,
                            onClick = { selectedDeviceId = if (selectedDeviceId == devId) null else devId },
                            label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }
    }

    // Interactive chart for filtered period
    SurfaceCard {
        val chartPoints = remember(filteredReport) {
            StatsEngine.buildChartPoints(
                daysList = filteredReport.daysList,
                previousDailyTotals = filteredReport.previousPeriod?.dailyTotals
            )
        }
        val periodComparison = remember(filteredReport) {
            filteredReport.previousPeriod?.let { prev ->
                StatsEngine.computeComparison(
                    currentSeconds = filteredReport.totalSeconds,
                    previousSeconds = prev.totalSeconds,
                    previousFromKey = prev.fromKey,
                    previousToKey = prev.toKey
                )
            }
        }
        Column(modifier = Modifier.padding(16.dp)) {
            InteractiveStatsChart(
                points = chartPoints,
                todayKey = filteredReport.todayKey,
                comparison = periodComparison,
                compareEnabled = compareEnabled && periodComparison != null,
                onCompareToggle = if (periodComparison != null) {
                    { compareEnabled = it }
                } else null,
                barColor = selectedCategoryId?.let { categoryColors[it] } ?: primaryColor,
                categoryColors = categoryColors,
                categoryNames = categoryNames,
                deviceNames = deviceNames,
                stackedByCategory = selectedCategoryId == null,
                showLegend = true,
                onOpenDay = onOpenDay,
                onOpenPeriodRange = { from, to ->
                    preset = HistoryPreset.CUSTOM
                    customFrom = from
                    customTo = to
                },
                onOpenCategory = onOpenCategory,
                onOpenDevice = onOpenDevice
            )
        }
    }

    // Export CSV / JSON
    SectionHeader(title = stringResource(R.string.history_export_header))
    SurfaceCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.history_export_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        pendingExportFormat = "csv"
                        exportCsvLauncher.launch("tempo-famiglia-history-$todayKey.csv")
                    },
                    enabled = !exporting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.history_export_csv))
                }
                FilledTonalButton(
                    onClick = {
                        pendingExportFormat = "json"
                        exportJsonLauncher.launch("tempo-famiglia-history-$todayKey.json")
                    },
                    enabled = !exporting,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.history_export_json))
                }
            }
        }
    }

    // Paginated daily rows
    val nonZeroDays = remember(filteredReport) {
        filteredReport.daysList.filter { it.totalSeconds > 0 }.reversed()
    }
    SectionHeader(title = stringResource(R.string.history_days_header, nonZeroDays.size))
    SurfaceCard {
        if (nonZeroDays.isEmpty()) {
            Text(
                text = stringResource(R.string.history_days_empty),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val shown = nonZeroDays.take(visibleDaysCount)
            val maxDaySec = nonZeroDays.maxOfOrNull { it.totalSeconds }?.coerceAtLeast(1) ?: 1
            shown.forEachIndexed { idx, d ->
                val dayLabel = UiStrings.formatDayLabel(context, d.dayKey, todayKey)
                val barCol = selectedCategoryId?.let { categoryColors[it] } ?: primaryColor
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDay(d.dayKey) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (dayLabel == d.dayKey) dayLabel else "$dayLabel · ${d.dayKey}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val catCount = d.byCategory.count { it.value > 0 }
                            val devCount = d.byDevice.count { it.value > 0 }
                            Text(
                                text = stringResource(R.string.history_day_meta, catCount, devCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = LimitEngine.formatDuration(d.totalSeconds),
                                style = MaterialTheme.typography.labelLarge,
                                color = primaryColor
                            )
                            Icon(
                                Icons.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.today_open_day_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalUsageBar(d.totalSeconds.toFloat() / maxDaySec.toFloat(), barCol, 5.dp)
                }
                if (idx < shown.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
            if (nonZeroDays.size > visibleDaysCount) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                TextButton(
                    onClick = { visibleDaysCount += 30 },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.history_show_more))
                }
            }
        }
    }

    // Delete history (behind PIN)
    SectionHeader(title = stringResource(R.string.history_delete_header))
    SurfaceCard(
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (snapshot.hasPin) Icons.Rounded.Lock else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = stringResource(
                        if (snapshot.hasPin) R.string.history_delete_desc_pin
                        else R.string.history_delete_desc_no_pin
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (effectiveRange.first != null && effectiveRange.second != null) {
                OutlinedButton(
                    onClick = {
                        requireFreshPin {
                            deleteAllSelected = false
                            showDeleteConfirm = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            R.string.history_delete_range_btn,
                            effectiveRange.first!!,
                            effectiveRange.second!!
                        ),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Button(
                onClick = {
                    requireFreshPin {
                        deleteAllSelected = true
                        showDeleteConfirm = true
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.history_delete_all_btn))
            }
        }
    }

    if (showDeleteConfirm) {
        val fromArg = if (deleteAllSelected) null else effectiveRange.first
        val toArg = if (deleteAllSelected) null else effectiveRange.second
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = {
                Text(
                    stringResource(
                        if (deleteAllSelected) R.string.history_delete_all_confirm_title
                        else R.string.history_delete_range_confirm_title
                    )
                )
            },
            text = {
                Text(
                    if (deleteAllSelected) {
                        stringResource(R.string.history_delete_all_confirm_msg)
                    } else {
                        stringResource(R.string.history_delete_range_confirm_msg, fromArg ?: "", toArg ?: "")
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        scope.launch {
                            val err = repo.deleteHistory(fromArg, toArg)
                            onShowMessage(err ?: context.getString(R.string.history_delete_done))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

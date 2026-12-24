package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.DetailPageHeader
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.PeriodBarChart
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor

sealed class StatsDestination {
    data class Category(val categoryId: String) : StatsDestination()
    data class Device(val deviceId: String) : StatsDestination()
    data class Day(val dayKey: String) : StatsDestination()
    data class App(val packageName: String) : StatsDestination()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsDetailView(
    destination: StatsDestination,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    onBack: () -> Unit,
    onNavigate: (StatsDestination) -> Unit
) {
    val context = LocalContext.current
    var rangeDays by remember { mutableIntStateOf(7) }
    val report = remember(
        snapshot.cachedStatsReport,
        snapshot.localRecords,
        snapshot.deltas,
        rangeDays,
        snapshot.todayDayKey,
        snapshot.activeGroupId
    ) {
        repo.currentStatsReport(rangeDays, snapshot)
    }

    val topBarTitle = when (destination) {
        is StatsDestination.Category -> summary.byCategory[destination.categoryId]?.name
            ?: snapshot.config.categories.firstOrNull { it.id == destination.categoryId }?.name
            ?: report.byCategory[destination.categoryId]?.name
            ?: stringResource(R.string.common_category)
        is StatsDestination.Device -> report.byDevice[destination.deviceId]?.deviceName
            ?: snapshot.devices.firstOrNull { it.deviceId == destination.deviceId }?.deviceName
            ?: if (destination.deviceId == snapshot.deviceId) snapshot.deviceName else stringResource(R.string.common_device)
        is StatsDestination.Day -> UiStrings.formatDayLabel(context, destination.dayKey, report.todayKey)
        is StatsDestination.App -> remember(destination.packageName) { repo.getAppLabel(destination.packageName) }
    }
    val topBarBreadcrumb = when (destination) {
        is StatsDestination.Category -> stringResource(R.string.breadcrumb_categories, topBarTitle)
        is StatsDestination.Device -> stringResource(R.string.breadcrumb_devices, topBarTitle)
        is StatsDestination.Day -> stringResource(R.string.breadcrumb_stats_day, topBarTitle)
        is StatsDestination.App -> stringResource(R.string.breadcrumb_apps, topBarTitle)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                    if (report.isLocalOnly) {
                        StatusBadge(
                            text = stringResource(R.string.stats_local_badge),
                            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (destination !is StatsDestination.Day) {
                val options = listOf(
                    7 to stringResource(R.string.common_days_full_7),
                    30 to stringResource(R.string.common_days_full_30)
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (days, label) ->
                        SegmentedButton(
                            selected = rangeDays == days,
                            onClick = { rangeDays = days },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            colors = SegmentedButtonDefaults.colors(
                                inactiveContainerColor = TempoTheme.extended.cardContainer
                            ),
                            label = { Text(label) }
                        )
                    }
                }
            }

            when (destination) {
                is StatsDestination.Category -> {
                    val catTotal = summary.byCategory[destination.categoryId]
                    val catRule = snapshot.config.categories.firstOrNull { it.id == destination.categoryId }
                    val catStats = report.byCategory[destination.categoryId]
                    val title = catTotal?.name ?: catRule?.name ?: catStats?.name ?: destination.categoryId

                    ElevatedHeroCard {
                        val todayText = if (catTotal?.limitSeconds != null) {
                            if (catTotal.limitSeconds <= 0) {
                                "${stringResource(R.string.stats_today_no_limit, LimitEngine.formatDuration(catTotal.usedSeconds))} · ${stringResource(R.string.controls_blocked_badge)}"
                            } else {
                                stringResource(
                                    R.string.stats_today_with_limit,
                                    LimitEngine.formatDuration(catTotal.usedSeconds),
                                    LimitEngine.formatDuration(catTotal.limitSeconds)
                                )
                            }
                        } else {
                            stringResource(
                                R.string.stats_today_no_limit,
                                LimitEngine.formatDuration(catTotal?.usedSeconds ?: 0)
                            )
                        }
                        DetailPageHeader(
                            breadcrumb = stringResource(R.string.breadcrumb_categories, title),
                            title = title,
                            subtitle = stringResource(R.string.detail_subtitle_stats_category, title),
                            icon = {
                                CategoryIconBadge(
                                    iconKey = catRule?.icon ?: "other",
                                    colorHex = catRule?.colorHex ?: "#1A73E8",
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
                                        R.string.stats_period_total,
                                        rangeDays,
                                        LimitEngine.formatDuration(catStats?.totalSeconds ?: 0)
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )
                    }

                    SectionHeader(title = stringResource(R.string.stats_trend_days, rangeDays))
                    SurfaceCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val chartData = report.daysList.map { d ->
                                val lbl = UiStrings.formatChartDayLabel(context, d.dayKey, report.todayKey)
                                lbl to (catStats?.byDay?.get(d.dayKey) ?: d.byCategory[destination.categoryId] ?: 0)
                            }
                            PeriodBarChart(entries = chartData)
                        }
                    }

                    val devEntries = (catStats?.byDevice ?: emptyMap()).entries.sortedByDescending { it.value }
                    if (devEntries.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.stats_by_device_period, rangeDays))
                        SurfaceCard {
                            val maxDev = devEntries.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                devEntries.forEach { (devId, secs) ->
                                    val devName = report.byDevice[devId]?.deviceName
                                        ?: snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName
                                        ?: if (devId == snapshot.deviceId) snapshot.deviceName else devId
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
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = stringResource(R.string.today_open_device_cd),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        HorizontalUsageBar(
                                            secs.toFloat() / maxDev.toFloat(),
                                            MaterialTheme.colorScheme.primary,
                                            6.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val pkgs = ((catStats?.byPackage?.keys ?: emptySet()) + (catRule?.packages ?: emptyList())).distinct()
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
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            stringResource(R.string.stats_today_no_limit, LimitEngine.formatDuration(todayApp)),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                LimitEngine.formatDuration(periodApp),
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            Icon(
                                                Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
                    val devName = devStats?.deviceName
                        ?: snapshot.devices.firstOrNull { it.deviceId == destination.deviceId }?.deviceName
                        ?: if (destination.deviceId == snapshot.deviceId) snapshot.deviceName else destination.deviceId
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
                                Text(
                                    stringResource(R.string.stats_today_no_limit, LimitEngine.formatDuration(todayUsed)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    stringResource(
                                        R.string.stats_period_total,
                                        rangeDays,
                                        LimitEngine.formatDuration(devStats?.totalSeconds ?: 0)
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )
                    }

                    SectionHeader(title = stringResource(R.string.stats_daily_history_period, rangeDays))
                    SurfaceCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val chartData = report.daysList.map { d ->
                                val lbl = UiStrings.formatChartDayLabel(context, d.dayKey, report.todayKey)
                                lbl to (devStats?.byDay?.get(d.dayKey) ?: d.byDevice[destination.deviceId] ?: 0)
                            }
                            PeriodBarChart(entries = chartData)
                        }
                    }

                    val catEntries = (devStats?.byCategory ?: emptyMap()).entries.sortedByDescending { it.value }
                    if (catEntries.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.stats_categories_on_device, rangeDays))
                        SurfaceCard {
                            val maxC = catEntries.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                catEntries.forEach { (catId, secs) ->
                                    val cRule = snapshot.config.categories.firstOrNull { it.id == catId }
                                    val col = parseHexColor(cRule?.colorHex, MaterialTheme.colorScheme.primary)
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
                                                cRule?.name ?: report.byCategory[catId]?.name ?: catId,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    LimitEngine.formatDuration(secs),
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = stringResource(R.string.today_open_category_cd),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        HorizontalUsageBar(secs.toFloat() / maxC.toFloat(), col, 6.dp)
                                    }
                                }
                            }
                        }
                    }

                    val pkgEntries = (devStats?.byPackage ?: emptyMap()).entries.sortedByDescending { it.value }.take(12)
                    if (pkgEntries.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.stats_top_apps_period, rangeDays))
                        SurfaceCard {
                            pkgEntries.forEachIndexed { idx, (pkg, secs) ->
                                val label = remember(pkg) { repo.getAppLabel(pkg) }
                                val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                ListItem(
                                    modifier = Modifier.clickable { onNavigate(StatsDestination.App(pkg)) },
                                    leadingContent = { AppIconImage(icon, label, 36.dp) },
                                    headlineContent = {
                                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                LimitEngine.formatDuration(secs),
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            Icon(
                                                Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
                        snapshot.localRecords,
                        snapshot.deltas,
                        snapshot.todayDayKey,
                        snapshot.activeGroupId
                    ) {
                        repo.currentStatsReport(30, snapshot)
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
                                    val cName = snapshot.config.categories.firstOrNull { it.id == catId }?.name
                                        ?: fullReport.byCategory[catId]?.name ?: catId
                                    ListItem(
                                        modifier = Modifier.clickable { onNavigate(StatsDestination.Category(catId)) },
                                        headlineContent = { Text(cName) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
                                        headlineContent = { Text(dName) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
                                        headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        trailingContent = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge)
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
                                        R.string.stats_app_summary,
                                        LimitEngine.formatDuration(todayUsed),
                                        rangeDays,
                                        LimitEngine.formatDuration(pkgStats?.totalSeconds ?: 0)
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )
                    }

                    if (resolved.category != null) {
                        val catAccent = parseHexColor(resolved.category.colorHex, MaterialTheme.colorScheme.primary)
                        StatusBadge(
                            text = stringResource(R.string.stats_app_category_badge, resolved.category.name),
                            textColor = catAccent,
                            backgroundColor = harmonizedCategoryContainer(catAccent, TempoTheme.extended.isDark)
                        )
                    }

                    SectionHeader(title = stringResource(R.string.stats_trend_days, rangeDays))
                    SurfaceCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val chartData = report.daysList.map { d ->
                                val lbl = UiStrings.formatChartDayLabel(context, d.dayKey, report.todayKey)
                                lbl to (pkgStats?.byDay?.get(d.dayKey) ?: d.byPackage[pkg] ?: 0)
                            }
                            PeriodBarChart(entries = chartData)
                        }
                    }

                    val devEntries = (pkgStats?.byDevice ?: emptyMap()).entries.sortedByDescending { it.value }
                    if (devEntries.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.stats_by_device_period, rangeDays))
                        SurfaceCard {
                            devEntries.forEachIndexed { idx, (devId, secs) ->
                                val dName = report.byDevice[devId]?.deviceName
                                    ?: snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName
                                    ?: if (devId == snapshot.deviceId) snapshot.deviceName else devId
                                ListItem(
                                    modifier = Modifier.clickable { onNavigate(StatsDestination.Device(devId)) },
                                    headlineContent = { Text(dName) },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(LimitEngine.formatDuration(secs), style = MaterialTheme.typography.labelLarge)
                                            Icon(
                                                Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

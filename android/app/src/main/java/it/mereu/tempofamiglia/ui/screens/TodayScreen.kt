package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceLimitSource
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsPeriod
import it.mereu.tempofamiglia.domain.UnlimitedCountingPolicy
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.domain.UsageProgressPolicy
import it.mereu.tempofamiglia.domain.UsageProgressStatus
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.HierarchyRuleBanner
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.InteractiveStatsChart
import it.mereu.tempofamiglia.ui.components.OutlinedSectionCard
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatsPeriodSelector
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    permissions: PermissionSnapshot,
    parentUnlocked: Boolean,
    onToggleParentLock: () -> Unit,
    onOpenGroupSwitcher: () -> Unit,
    onOpenPermissions: () -> Unit,
    onRequestExtraTime: (ExtraTimeTarget, String) -> Unit,
    onOpenDetail: (StatsDestination) -> Unit,
    onNavigateDevices: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = snapshot.config
    val ext = TempoTheme.extended
    val isParentMode = snapshot.deviceRole == DeviceRole.PARENT
    val isSelfMode = snapshot.usageMode == UsageMode.SELF && !isParentMode
    val downtimeActive = LimitEngine.isInDowntime(
        config.downtime,
        LocalStore.currentRomeDayOfWeek(),
        LocalStore.currentRomeMinuteOfDay()
    )
    var statsPeriod by remember { mutableStateOf(StatsPeriod.DAYS_7) }
    var compareEnabled by remember { mutableStateOf(false) }
    val statsReport = remember(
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

    val topApps = remember(summary.byPackage) {
        summary.byPackage.values
            .filter { it.usedSeconds > 0 || it.limitSeconds != null }
            .sortedByDescending { it.usedSeconds }
            .take(8)
    }

    val syncLabel = stringResource(
        when {
            !snapshot.isPaired -> if (isParentMode) R.string.status_server_unlinked else R.string.status_local_mode
            snapshot.syncStatus.syncing -> R.string.status_syncing
            snapshot.syncStatus.lastError != null -> R.string.status_offline_queue
            else -> R.string.status_synced
        }
    )
    val topBarSubtitle = if (isParentMode) {
        stringResource(R.string.today_subtitle_parent, syncLabel)
    } else {
        stringResource(R.string.today_subtitle_controlled, syncLabel)
    }
    val activeGroupLabel = snapshot.managedGroups.firstOrNull { it.id == snapshot.activeGroupId }?.label
    val topBarTitleText = if (isParentMode && !activeGroupLabel.isNullOrBlank()) activeGroupLabel else config.childName
    val canSwitchGroups = isParentMode && snapshot.managedGroups.isNotEmpty()
    val globalTargetLabel = stringResource(R.string.today_extra_global_target)
    val missingLabels = remember(context, permissions) { UiStrings.missingPermissionLabels(context, permissions) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        modifier = if (canSwitchGroups) {
                            Modifier.clickable(onClick = onOpenGroupSwitcher)
                        } else Modifier,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChildAvatar(name = topBarTitleText, colorHex = config.avatarColorHex, size = 40.dp)
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = topBarTitleText,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (canSwitchGroups) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.groups_switch_cd),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = topBarSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (snapshot.syncStatus.lastError != null) ext.warning
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    if (isParentMode && snapshot.isPaired) {
                        IconButton(
                            onClick = { scope.launch { repo.syncNow() } },
                            enabled = !snapshot.syncStatus.syncing
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.today_refresh_cd)
                            )
                        }
                    }
                    if (snapshot.hasPin) {
                        AssistChip(
                            onClick = onToggleParentLock,
                            label = {
                                Text(
                                    stringResource(
                                        if (parentUnlocked) R.string.today_pin_chip_unlocked
                                        else R.string.today_pin_chip_locked
                                    ),
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (parentUnlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                                    contentDescription = stringResource(
                                        if (parentUnlocked) R.string.today_pin_unlocked_cd
                                        else R.string.today_pin_locked_cd
                                    ),
                                    modifier = Modifier.size(AssistChipDefaults.IconSize)
                                )
                            },
                            colors = if (parentUnlocked) {
                                AssistChipDefaults.assistChipColors(
                                    containerColor = ext.successContainer,
                                    labelColor = ext.onSuccessContainer,
                                    leadingIconContentColor = ext.success
                                )
                            } else {
                                AssistChipDefaults.assistChipColors(
                                    containerColor = ext.cardContainer
                                )
                            },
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
            if (DeviceRolePolicy.showsPermissionsUi(snapshot.deviceRole) && !permissions.allCoreGranted) {
                SurfaceCard(
                    modifier = Modifier.clickable(onClick = onOpenPermissions),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                pluralStringResource(
                                    R.plurals.permissions_incomplete_count,
                                    missingLabels.size,
                                    missingLabels.size
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        },
                        supportingContent = {
                            Text(
                                stringResource(R.string.today_missing_perms_detail, missingLabels.joinToString(", ")),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = stringResource(R.string.today_missing_perms_cd),
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        trailingContent = {
                            StatusBadge(
                                text = stringResource(R.string.today_missing_perms_action),
                                textColor = MaterialTheme.colorScheme.error,
                                backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            if (isParentMode && !snapshot.isPaired) {
                SurfaceCard(
                    modifier = Modifier.clickable(onClick = onNavigateDevices),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                stringResource(R.string.today_connect_banner_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        },
                        supportingContent = {
                            Text(
                                stringResource(R.string.today_connect_banner_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        },
                        trailingContent = {
                            StatusBadge(
                                text = stringResource(R.string.today_connect_banner_action),
                                textColor = MaterialTheme.colorScheme.onPrimary,
                                backgroundColor = MaterialTheme.colorScheme.primary
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            HierarchyRuleBanner()

            // LIVELLO 1: Tempo totale (tutti i dispositivi sommati) — barra grande
            SectionHeader(
                title = stringResource(R.string.hierarchy_level_1_total),
                scopeLabel = stringResource(R.string.today_total_scope)
            )
            ElevatedHeroCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (downtimeActive) {
                        StatusBadge(
                            text = stringResource(
                                R.string.today_downtime_badge,
                                LimitEngine.formatMinutesOfDay(config.downtime.startMinutes),
                                LimitEngine.formatMinutesOfDay(config.downtime.endMinutes)
                            ),
                            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }

                    val totalLimitSec = summary.globalLimitSeconds
                    val totalDisplayedSec = if (totalLimitSec != null) summary.globalCountedSeconds else summary.totalSeconds
                    val globalExcludedSec = (summary.totalSeconds - summary.globalCountedSeconds).coerceAtLeast(0)
                    val totalProgress = UsageProgressPolicy.compute(
                        usedSeconds = totalDisplayedSec,
                        limitSeconds = totalLimitSec,
                        warningThresholdSeconds = config.warningThresholdMinutes * 60
                    )
                    val totalWarning = totalProgress.status == UsageProgressStatus.WARNING
                    val totalAccent = when (totalProgress.status) {
                        UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                        UsageProgressStatus.WARNING -> ext.warning
                        else -> MaterialTheme.colorScheme.primary
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = LimitEngine.formatDuration(totalDisplayedSec),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    totalLimitSec == null -> stringResource(R.string.common_unlimited)
                                    totalLimitSec <= 0 -> stringResource(R.string.limit_slider_blocked_value)
                                    else -> stringResource(
                                        R.string.today_ring_sub_with_limit,
                                        LimitEngine.formatDuration(totalLimitSec)
                                    ).replace("\n", " · ")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        when {
                            summary.globalBlocked -> StatusBadge(
                                text = stringResource(
                                    if (totalLimitSec == 0) R.string.controls_blocked_badge
                                    else R.string.today_device_blocked
                                ),
                                textColor = MaterialTheme.colorScheme.onErrorContainer,
                                backgroundColor = MaterialTheme.colorScheme.errorContainer
                            )
                            totalWarning -> StatusBadge(
                                text = stringResource(R.string.today_device_warning),
                                textColor = ext.onWarningContainer,
                                backgroundColor = ext.warningContainer
                            )
                            summary.globalExtraSeconds > 0 -> StatusBadge(
                                text = stringResource(
                                    R.string.today_extra_badge,
                                    LimitEngine.formatDuration(summary.globalExtraSeconds)
                                ),
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }

                    HorizontalUsageBar(
                        progress = totalProgress.fraction,
                        color = totalAccent,
                        height = 16.dp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val baseTotalStatus = when {
                            totalLimitSec == null -> stringResource(R.string.today_total_unlimited_desc)
                            totalLimitSec <= 0 -> stringResource(R.string.today_total_blocked_desc)
                            summary.globalBlocked -> stringResource(R.string.today_global_reached)
                            else -> stringResource(
                                R.string.today_remaining,
                                LimitEngine.formatDuration(totalProgress.remainingSeconds ?: 0)
                            )
                        }
                        val totalStatusText = if (totalLimitSec != null && globalExcludedSec > 0) {
                            "$baseTotalStatus · ${stringResource(R.string.exempt_time_excluded_short, LimitEngine.formatDuration(globalExcludedSec))}"
                        } else baseTotalStatus
                        Text(
                            text = totalStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (summary.globalBlocked) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (totalLimitSec != null) {
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { onRequestExtraTime(ExtraTimeTarget.Global, globalTargetLabel) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.today_extra_short))
                            }
                        }
                    }
                }
            }

            // LIVELLO 2: Dispositivi — barra media + limite effettivo/provenienza
            val dayKey = LocalStore.currentRomeDayKey()
            val dayOfWeek = LocalStore.currentRomeDayOfWeek()
            val thisSuffix = stringResource(R.string.common_this_suffix, snapshot.deviceName)
            val deviceRows = buildList {
                if (!isParentMode) {
                    add(Triple(snapshot.deviceId, thisSuffix, true))
                }
                snapshot.devices
                    .filter { it.deviceId != snapshot.deviceId && it.role == DeviceRole.CHILD }
                    .forEach { add(Triple(it.deviceId, it.deviceName, false)) }
            }
            SectionHeader(
                title = stringResource(R.string.hierarchy_level_2_devices),
                scopeLabel = stringResource(R.string.today_devices_scope)
            )
            if (deviceRows.isEmpty()) {
                SurfaceCard {
                    Text(
                        stringResource(
                            if (isSelfMode) R.string.today_devices_empty_self
                            else R.string.today_devices_empty_minor
                        ),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    deviceRows.forEach { (devId, devLabel, isCurrentDevice) ->
                        val devRawUsed = summary.byDeviceSeconds[devId] ?: 0
                        val devCountedUsed = summary.byDeviceCountedSeconds[devId] ?: devRawUsed
                        val resolved = LimitEngine.resolveDeviceLimit(config, devId, dayKey, dayOfWeek)
                        val devUnlimitedState = UnlimitedCountingPolicy.resolveDevice(config, devId, dayKey, dayOfWeek)
                        val devLimitSec = resolved.effectiveDeviceMinutes?.times(60)
                        val devUsed = if (devLimitSec != null) devCountedUsed else devRawUsed
                        val devExcludedSec = (devRawUsed - devCountedUsed).coerceAtLeast(0)
                        val devProgress = UsageProgressPolicy.compute(
                            usedSeconds = devUsed,
                            limitSeconds = devLimitSec,
                            warningThresholdSeconds = config.warningThresholdMinutes * 60
                        )
                        val devBlocked = devProgress.status == UsageProgressStatus.BLOCKED
                        val devWarning = devProgress.status == UsageProgressStatus.WARNING
                        val devRemaining = devProgress.remainingSeconds
                        val devAccent = when (devProgress.status) {
                            UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                            UsageProgressStatus.WARNING -> ext.warning
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val sourceText = when (resolved.source) {
                            DeviceLimitSource.GENERAL_DEVICE_DEFAULT ->
                                stringResource(R.string.controls_device_row_source_general)
                            DeviceLimitSource.GENERAL_DEVICE_PER_DAY ->
                                stringResource(
                                    R.string.controls_device_row_source_general_day,
                                    UiStrings.dayFullLabel(context, dayOfWeek)
                                )
                            DeviceLimitSource.GENERAL_GLOBAL_FALLBACK ->
                                stringResource(
                                    R.string.controls_device_row_source_global,
                                    LimitEngine.formatDuration((resolved.effectiveGlobalMinutes ?: 0) * 60)
                                )
                            DeviceLimitSource.GENERAL_UNLIMITED ->
                                stringResource(R.string.controls_device_row_source_general_unlim)
                            DeviceLimitSource.CUSTOM_DEVICE ->
                                stringResource(R.string.controls_device_row_source_custom)
                            DeviceLimitSource.UNLIMITED_DEVICE ->
                                stringResource(R.string.controls_device_row_source_unlimited)
                        }
                        val valueText = (when {
                            devLimitSec == null -> "${LimitEngine.formatDuration(devUsed)} · ${UiStrings.deviceUnlimitedSummary(context, devUnlimitedState)}"
                            devLimitSec <= 0 -> "${LimitEngine.formatDuration(devUsed)} · ${stringResource(R.string.controls_blocked_badge)}"
                            else -> "${LimitEngine.formatDuration(devUsed)} / ${LimitEngine.formatDuration(devLimitSec)}"
                        }) + if (devLimitSec != null && devExcludedSec > 0) {
                            " · ${stringResource(R.string.exempt_time_excluded_short, LimitEngine.formatDuration(devExcludedSec))}"
                        } else ""
                        val cardModifier = Modifier.clickable { onOpenDetail(StatsDestination.Device(devId)) }
                        val cardContent: @Composable () -> Unit = {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Phone,
                                        contentDescription = null,
                                        tint = devAccent
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            devLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isCurrentDevice) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                        Text(
                                            valueText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            sourceText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    when {
                                        devBlocked -> StatusBadge(
                                            stringResource(
                                                if (devLimitSec == 0) R.string.controls_blocked_badge
                                                else R.string.today_device_blocked
                                            ),
                                            MaterialTheme.colorScheme.onErrorContainer,
                                            MaterialTheme.colorScheme.errorContainer
                                        )
                                        devWarning -> StatusBadge(
                                            stringResource(R.string.today_device_warning),
                                            ext.onWarningContainer,
                                            ext.warningContainer
                                        )
                                        resolved.extraDeviceMinutes > 0 -> StatusBadge(
                                            "+${LimitEngine.formatDuration(resolved.extraDeviceMinutes * 60)}",
                                            MaterialTheme.colorScheme.onPrimaryContainer,
                                            MaterialTheme.colorScheme.primaryContainer
                                        )
                                        devLimitSec == null && !devUnlimitedState.countsInGlobal -> StatusBadge(
                                            stringResource(R.string.controls_cat_badge_exempt_global),
                                            ext.onSuccessContainer,
                                            ext.successContainer
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.today_open_device_cd),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalUsageBar(
                                    progress = devProgress.fraction,
                                    color = devAccent,
                                    height = 10.dp
                                )
                                if (devLimitSec != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (devBlocked) {
                                                stringResource(R.string.today_device_limit_reached)
                                            } else {
                                                stringResource(
                                                    R.string.today_device_remaining,
                                                    LimitEngine.formatDuration(devRemaining ?: 0)
                                                )
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (devBlocked) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(
                                            onClick = {
                                                onRequestExtraTime(ExtraTimeTarget.Device(devId), devLabel)
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.today_extra_short))
                                        }
                                    }
                                }
                            }
                        }
                        if (isCurrentDevice) {
                            OutlinedSectionCard(
                                modifier = cardModifier,
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            ) { cardContent() }
                        } else {
                            SurfaceCard(modifier = cardModifier) { cardContent() }
                        }
                    }
                }
            }

            // LIVELLO 3: Categorie — barre fini
            val uncategorizedLabel = stringResource(R.string.stats_uncategorized)
            val uncategorizedColor = Color(0xFF607D8B)
            SectionHeader(
                title = stringResource(R.string.hierarchy_level_3_categories),
                scopeLabel = stringResource(R.string.today_categories_scope)
            )

            if (summary.byCategory.isEmpty() && summary.uncategorizedSeconds <= 0) {
                SurfaceCard {
                    Text(
                        stringResource(R.string.today_categories_empty),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    summary.byCategory.values.forEach { cat ->
                        val catRule = config.categories.firstOrNull { it.id == cat.categoryId }
                        val catUnlimitedState = catRule?.let { UnlimitedCountingPolicy.resolveCategory(config, it) }
                        val catDisplayedSec = if (cat.limitSeconds != null) cat.countedSeconds else cat.usedSeconds
                        val catProgress = UsageProgressPolicy.compute(
                            usedSeconds = catDisplayedSec,
                            limitSeconds = cat.limitSeconds,
                            warningThresholdSeconds = config.warningThresholdMinutes * 60,
                            enabled = cat.enabled
                        )
                        val catBarColor = when (catProgress.status) {
                            UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                            UsageProgressStatus.WARNING -> ext.warning
                            else -> parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                        }
                        SurfaceCard(
                            modifier = Modifier.clickable { onOpenDetail(StatsDestination.Category(cat.categoryId)) }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex, size = 38.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            cat.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val catExcludedSec = (cat.usedSeconds - cat.countedSeconds).coerceAtLeast(0)
                                        val detail = when {
                                            !cat.enabled -> stringResource(R.string.today_cat_paused)
                                            cat.limitSeconds == null && catUnlimitedState != null ->
                                                "${LimitEngine.formatDuration(cat.usedSeconds)} · ${UiStrings.categoryUnlimitedSummary(context, catUnlimitedState)}"
                                            cat.limitSeconds == null -> stringResource(
                                                R.string.common_unlimited_paren,
                                                LimitEngine.formatDuration(cat.usedSeconds)
                                            )
                                            cat.limitSeconds <= 0 -> "${LimitEngine.formatDuration(cat.countedSeconds)} · ${stringResource(R.string.controls_blocked_badge)}"
                                            else -> "${LimitEngine.formatDuration(cat.countedSeconds)} / ${LimitEngine.formatDuration(cat.limitSeconds)}" +
                                                if (catExcludedSec > 0) " · ${stringResource(R.string.exempt_time_excluded_short, LimitEngine.formatDuration(catExcludedSec))}" else ""
                                        }
                                        Text(
                                            detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    when {
                                        !cat.enabled -> StatusBadge(
                                            stringResource(R.string.today_cat_status_disabled),
                                            MaterialTheme.colorScheme.onSurfaceVariant,
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                        cat.blocked -> StatusBadge(
                                            stringResource(
                                                if (cat.limitSeconds == 0) R.string.controls_blocked_badge
                                                else R.string.today_cat_status_blocked
                                            ),
                                            MaterialTheme.colorScheme.onErrorContainer,
                                            MaterialTheme.colorScheme.errorContainer
                                        )
                                        cat.warning -> StatusBadge(
                                            stringResource(R.string.today_cat_status_warning),
                                            ext.onWarningContainer,
                                            ext.warningContainer
                                        )
                                        cat.extraSeconds > 0 -> StatusBadge(
                                            "+${LimitEngine.formatDuration(cat.extraSeconds)}",
                                            MaterialTheme.colorScheme.onPrimaryContainer,
                                            MaterialTheme.colorScheme.primaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.today_open_category_cd),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (cat.enabled) {
                                    HorizontalUsageBar(
                                        progress = catProgress.fraction,
                                        color = catBarColor,
                                        height = 5.dp
                                    )
                                }
                                if (cat.enabled && cat.limitSeconds != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (cat.blocked) {
                                                stringResource(R.string.today_cat_blocked_desc)
                                            } else {
                                                stringResource(
                                                    R.string.today_remaining,
                                                    LimitEngine.formatDuration(catProgress.remainingSeconds ?: 0)
                                                )
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (cat.blocked) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(
                                            onClick = {
                                                onRequestExtraTime(ExtraTimeTarget.Category(cat.categoryId), cat.name)
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp)
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.today_extra_short))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (summary.uncategorizedSeconds > 0) {
                        SurfaceCard(
                            modifier = Modifier.clickable {
                                onOpenDetail(StatsDestination.Category(StatsEngine.UNCATEGORIZED_CATEGORY_ID))
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CategoryIconBadge(iconKey = "other", colorHex = "#607D8B", size = 38.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            uncategorizedLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            stringResource(R.string.today_uncategorized_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        LimitEngine.formatDuration(summary.uncategorizedSeconds),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.today_open_category_cd),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                HorizontalUsageBar(
                                    progress = UsageProgressPolicy.compute(
                                        usedSeconds = summary.uncategorizedSeconds,
                                        limitSeconds = null
                                    ).fraction,
                                    color = uncategorizedColor,
                                    height = 5.dp
                                )
                            }
                        }
                    }
                }
            }

            if (topApps.isNotEmpty()) {
                SectionHeader(title = stringResource(R.string.today_apps_header))
                SurfaceCard {
                    topApps.forEachIndexed { idx, appTotal ->
                        val label = remember(appTotal.packageName) { repo.getAppLabel(appTotal.packageName) }
                        val icon = remember(appTotal.packageName) { repo.getAppIconBitmap(appTotal.packageName) }
                        val catName = appTotal.categoryId?.let { summary.byCategory[it]?.name } ?: uncategorizedLabel
                        val limitBadge = appTotal.limitSeconds?.let {
                            stringResource(R.string.today_app_limit_badge, LimitEngine.formatDuration(it))
                        }
                        val appUnlimitedSummary = if (appTotal.limitSeconds == null) {
                            UiStrings.appUnlimitedSummary(
                                context,
                                UnlimitedCountingPolicy.resolveApp(config, appTotal.packageName)
                            )
                        } else null
                        val supporting = listOfNotNull(catName, limitBadge, appUnlimitedSummary)
                            .joinToString(" · ")
                            .ifEmpty { appTotal.packageName }

                        ListItem(
                            modifier = Modifier.clickable { onOpenDetail(StatsDestination.App(appTotal.packageName)) },
                            leadingContent = { AppIconImage(bitmap = icon, label = label, size = 40.dp) },
                            headlineContent = {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            supportingContent = {
                                Text(
                                    supporting,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            LimitEngine.formatDuration(appTotal.usedSeconds),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (appTotal.blocked) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (appTotal.blocked) {
                                            Text(
                                                stringResource(
                                                    if (appTotal.limitSeconds == 0) R.string.controls_blocked_badge
                                                    else R.string.today_app_blocked
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.today_open_app_cd),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        if (appTotal.limitSeconds != null) {
                            val appProgress = UsageProgressPolicy.compute(
                                usedSeconds = appTotal.usedSeconds,
                                limitSeconds = appTotal.limitSeconds,
                                warningThresholdSeconds = config.warningThresholdMinutes * 60
                            )
                            val appBarColor = when (appProgress.status) {
                                UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                UsageProgressStatus.WARNING -> ext.warning
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                                HorizontalUsageBar(
                                    progress = appProgress.fraction,
                                    color = appBarColor,
                                    height = 5.dp
                                )
                            }
                        }
                        if (idx < topApps.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }

            SectionHeader(title = stringResource(R.string.today_stats_header))
            StatsPeriodSelector(
                selected = statsPeriod,
                onSelect = { statsPeriod = it }
            )
            if (statsReport.isLocalOnly || snapshot.syncStatus.lastError != null) {
                Text(
                    stringResource(
                        if (!snapshot.isPaired) R.string.today_stats_local_note
                        else R.string.today_stats_offline_note
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SurfaceCard {
                val primaryColor = MaterialTheme.colorScheme.primary
                val categoryColors = remember(config.categories, primaryColor, uncategorizedColor) {
                    buildMap {
                        config.categories.forEach { put(it.id, parseHexColor(it.colorHex, primaryColor)) }
                        put(StatsEngine.UNCATEGORIZED_CATEGORY_ID, uncategorizedColor)
                    }
                }
                val categoryNames = remember(config.categories, statsReport.byCategory, uncategorizedLabel) {
                    buildMap {
                        statsReport.byCategory.forEach { (id, c) -> put(id, c.name) }
                        config.categories.forEach { put(it.id, it.name) }
                        put(StatsEngine.UNCATEGORIZED_CATEGORY_ID, uncategorizedLabel)
                    }
                }
                val deviceNames = remember(snapshot.devices, statsReport.byDevice, snapshot.deviceId, snapshot.deviceName) {
                    buildMap {
                        statsReport.byDevice.forEach { (id, d) -> put(id, d.deviceName) }
                        snapshot.devices.forEach { put(it.deviceId, it.deviceName) }
                        put(snapshot.deviceId, snapshot.deviceName)
                    }
                }
                val chartPoints = remember(statsReport) {
                    StatsEngine.buildChartPoints(
                        daysList = statsReport.daysList,
                        previousDailyTotals = statsReport.previousPeriod?.dailyTotals
                    )
                }
                val periodComparison = remember(statsReport) {
                    statsReport.previousPeriod?.let { prev ->
                        StatsEngine.computeComparison(
                            currentSeconds = statsReport.totalSeconds,
                            previousSeconds = prev.totalSeconds,
                            previousFromKey = prev.fromKey,
                            previousToKey = prev.toKey
                        )
                    }
                }
                Column(modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {
                    InteractiveStatsChart(
                        points = chartPoints,
                        todayKey = statsReport.todayKey,
                        comparison = periodComparison,
                        compareEnabled = compareEnabled && periodComparison != null,
                        onCompareToggle = if (periodComparison != null) {
                            { compareEnabled = it }
                        } else null,
                        barColor = primaryColor,
                        categoryColors = categoryColors,
                        categoryNames = categoryNames,
                        deviceNames = deviceNames,
                        stackedByCategory = true,
                        showLegend = true,
                        onOpenDay = { dayKey -> onOpenDetail(StatsDestination.Day(dayKey)) },
                        onOpenPeriodRange = { fromKey, toKey -> onOpenDetail(StatsDestination.History(fromKey, toKey)) },
                        onOpenCategory = { catId -> onOpenDetail(StatsDestination.Category(catId)) },
                        onOpenDevice = { devId -> onOpenDetail(StatsDestination.Device(devId)) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                val recentDays = statsReport.daysList.reversed().take(7)
                recentDays.forEach { d ->
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    ListItem(
                        modifier = Modifier.clickable { onOpenDetail(StatsDestination.Day(d.dayKey)) },
                        headlineContent = {
                            Text(
                                UiStrings.formatDayLabel(context, d.dayKey, statsReport.todayKey),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    LimitEngine.formatDuration(d.totalSeconds),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.today_open_day_cd),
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
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                ListItem(
                    modifier = Modifier.clickable { onOpenDetail(StatsDestination.History()) },
                    headlineContent = {
                        Text(
                            stringResource(R.string.history_open_full_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    supportingContent = {
                        Text(
                            stringResource(R.string.history_open_full_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.history_open_full_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = Color.Transparent,
                        headlineColor = MaterialTheme.colorScheme.onSurface,
                        supportingColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        trailingIconColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            OutlinedSectionCard(
                modifier = Modifier.clickable(onClick = onNavigateDevices)
            ) {
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text(
                            stringResource(R.string.today_group_card_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                    },
                    supportingContent = {
                        val subtitle = stringResource(
                            when {
                                !snapshot.isPaired && isParentMode -> R.string.today_group_card_parent_unpaired
                                !snapshot.isPaired -> R.string.today_group_card_local
                                else -> R.string.today_group_card_synced
                            }
                        )
                        Text(subtitle, style = MaterialTheme.typography.bodySmall)
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusBadge(
                                text = stringResource(
                                    if (snapshot.isPaired) R.string.today_group_card_open
                                    else R.string.today_connect_banner_action
                                ),
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.today_open_group_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

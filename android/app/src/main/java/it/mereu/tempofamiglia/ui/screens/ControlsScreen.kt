package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.ControlsSection
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.UsageProgressPolicy
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.CategoryGlyph
import it.mereu.tempofamiglia.ui.components.HierarchyRuleBanner
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlsScreen(
    snapshot: StoreSnapshot,
    summary: DailySummary,
    permissions: PermissionSnapshot,
    parentUnlocked: Boolean,
    requirePin: (() -> Unit) -> Unit,
    onOpenSection: (ControlsSection) -> Unit
) {
    val context = LocalContext.current
    val config = snapshot.config
    val ext = TempoTheme.extended
    val isParentMode = snapshot.deviceRole == DeviceRole.PARENT
    val dayKey = LocalStore.currentRomeDayKey()
    val dayOfWeek = LocalStore.currentRomeDayOfWeek()
    val minuteOfDay = LocalStore.currentRomeMinuteOfDay()

    val globalLimitSec = summary.globalLimitSeconds
    val globalUsedSec = if (globalLimitSec != null) summary.globalCountedSeconds else summary.totalSeconds
    val globalExcludedSec = (summary.totalSeconds - summary.globalCountedSeconds).coerceAtLeast(0)
    val globalValueLabel = when {
        globalLimitSec == null -> stringResource(R.string.common_unlimited)
        globalLimitSec <= 0 -> stringResource(R.string.controls_blocked_badge)
        else -> LimitEngine.formatDuration(globalLimitSec)
    }
    val globalSummary = stringResource(
        R.string.controls_summary_value_used,
        globalValueLabel,
        LimitEngine.formatDuration(globalUsedSec)
    )
    val globalProgress = if (globalLimitSec != null) {
        UsageProgressPolicy.compute(
            usedSeconds = globalUsedSec,
            limitSeconds = globalLimitSec,
            warningThresholdSeconds = config.warningThresholdMinutes * 60
        ).fraction
    } else null
    val globalWarning = globalLimitSec != null && globalLimitSec > 0 && !summary.globalBlocked &&
        (summary.globalRemainingSeconds ?: Int.MAX_VALUE) <= config.warningThresholdMinutes * 60
    val globalAccent = when {
        summary.globalBlocked -> MaterialTheme.colorScheme.error
        globalWarning -> ext.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val globalExemptTotal = config.globalExemptCategoryIds.size +
        config.globalExemptPackages.size +
        config.globalExemptDeviceIds.size
    val globalExtraNote = buildList {
        if (globalExcludedSec > 0) {
            add(stringResource(R.string.exempt_time_excluded_short, LimitEngine.formatDuration(globalExcludedSec)))
        }
        if (globalExemptTotal > 0) {
            val parts = buildList {
                if (config.globalExemptCategoryIds.isNotEmpty()) {
                    add(
                        pluralStringResource(
                            R.plurals.exempt_categories_count,
                            config.globalExemptCategoryIds.size,
                            config.globalExemptCategoryIds.size
                        )
                    )
                }
                if (config.globalExemptPackages.isNotEmpty()) {
                    add(
                        pluralStringResource(
                            R.plurals.exempt_apps_count,
                            config.globalExemptPackages.size,
                            config.globalExemptPackages.size
                        )
                    )
                }
                if (config.globalExemptDeviceIds.isNotEmpty()) {
                    add(
                        pluralStringResource(
                            R.plurals.exempt_devices_count,
                            config.globalExemptDeviceIds.size,
                            config.globalExemptDeviceIds.size
                        )
                    )
                }
            }
            add(stringResource(R.string.controls_summary_downtime_exempt_count, parts.joinToString(", ")))
        }
    }.joinToString(" · ").ifBlank { null }

    // Device limit card data
    val devDefaultMin = config.deviceDailyLimitMinutes
    val devGeneralLabel = when {
        devDefaultMin == null -> stringResource(R.string.common_unlimited)
        devDefaultMin <= 0 -> stringResource(R.string.controls_blocked_badge)
        else -> LimitEngine.formatDuration(devDefaultMin * 60)
    }
    val childDeviceCount = buildSet {
        if (!isParentMode) add(snapshot.deviceId)
        snapshot.devices.filter { it.role == DeviceRole.CHILD }.forEach { add(it.deviceId) }
    }.size
    val deviceSummary = if (!isParentMode) {
        val thisUsedSec = if (summary.currentDeviceLimitSeconds != null) {
            summary.currentDeviceCountedSeconds
        } else {
            summary.currentDeviceUsedSeconds
        }
        stringResource(
            R.string.controls_summary_device_general_this,
            devGeneralLabel,
            LimitEngine.formatDuration(thisUsedSec)
        )
    } else {
        stringResource(
            R.string.controls_summary_device_general_count,
            devGeneralLabel,
            pluralStringResource(R.plurals.controls_devices_count, childDeviceCount, childDeviceCount)
        )
    }
    val deviceProgress = if (!isParentMode && summary.currentDeviceLimitSeconds != null) {
        UsageProgressPolicy.compute(
            usedSeconds = summary.currentDeviceCountedSeconds,
            limitSeconds = summary.currentDeviceLimitSeconds,
            warningThresholdSeconds = config.warningThresholdMinutes * 60
        ).fraction
    } else null
    val deviceAccent = when {
        !isParentMode && summary.currentDeviceBlocked -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    // Categories card data
    val activeCatsCount = config.categories.count { it.enabled }
    val limitedCatsCount = config.categories.count { it.enabled && it.dailyLimitMinutes != null }
    val blockedCatsCount = summary.blockedCategories.size
    val categoriesUsedSec = summary.byCategory.values.sumOf { it.usedSeconds }
    val categoriesSummary = stringResource(
        R.string.controls_summary_categories,
        activeCatsCount,
        config.categories.size,
        stringResource(R.string.controls_summary_categories_limited, limitedCatsCount),
        LimitEngine.formatDuration(categoriesUsedSec)
    )

    // Downtime card data
    val dt = config.downtime
    val dtActiveNow = LimitEngine.isInDowntime(dt, dayOfWeek, minuteOfDay)
    val dtSummary = stringResource(
        if (dt.enabled) R.string.controls_summary_downtime_on else R.string.controls_summary_downtime_off,
        LimitEngine.formatMinutesOfDay(dt.startMinutes),
        LimitEngine.formatMinutesOfDay(dt.endMinutes)
    )
    val dtExemptParts = buildList {
        if (dt.exemptCategoryIds.isNotEmpty()) {
            add(pluralStringResource(R.plurals.exempt_categories_count, dt.exemptCategoryIds.size, dt.exemptCategoryIds.size))
        }
        if (dt.exemptPackages.isNotEmpty()) {
            add(pluralStringResource(R.plurals.exempt_apps_count, dt.exemptPackages.size, dt.exemptPackages.size))
        }
    }
    val dtSecondaryNote = if (dtExemptParts.isNotEmpty()) {
        stringResource(R.string.controls_summary_downtime_exempt_count, dtExemptParts.joinToString(", "))
    } else null

    // Extra time today card data
    val todayAdj = config.dailyAdjustments[dayKey]
    val totalExtraMin = (todayAdj?.extraGlobalMinutes ?: 0) +
        (todayAdj?.extraByDeviceMinutes?.values?.sum() ?: 0) +
        (todayAdj?.extraByCategoryMinutes?.values?.sum() ?: 0)
    val extraSummary = if (totalExtraMin > 0) {
        stringResource(R.string.controls_summary_extra_granted, LimitEngine.formatDuration(totalExtraMin * 60))
    } else {
        stringResource(R.string.controls_summary_extra_none)
    }

    // Profile & PIN card data
    val roleLabel = UiStrings.usageRoleLabel(context, snapshot.usageMode, snapshot.deviceRole)
    val profileSummary = stringResource(
        if (snapshot.hasPin) R.string.controls_summary_profile_pin_on else R.string.controls_summary_profile_pin_off,
        config.childName,
        roleLabel
    )
    val showsPerms = DeviceRolePolicy.showsPermissionsUi(snapshot.deviceRole)
    val missingPermsCount = if (showsPerms && !permissions.allCoreGranted) {
        permissions.missingCoreLabels.size
    } else 0

    // Groups & server card data
    val activeGroupLabel = snapshot.managedGroups.firstOrNull { it.id == snapshot.activeGroupId }?.label
        ?: config.childName
    val groupsSummary = when {
        snapshot.isPaired -> stringResource(
            R.string.controls_summary_groups_connected,
            if (isParentMode && snapshot.managedGroups.isNotEmpty()) {
                "$activeGroupLabel · ${pluralStringResource(R.plurals.groups_count, snapshot.managedGroups.size, snapshot.managedGroups.size)}"
            } else {
                snapshot.serverUrl.removePrefix("https://").removePrefix("http://")
            }
        )
        isParentMode -> stringResource(R.string.controls_summary_groups_unpaired)
        else -> stringResource(R.string.controls_summary_groups_local)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.controls_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = stringResource(
                                when {
                                    !snapshot.hasPin -> R.string.controls_subtitle_open
                                    parentUnlocked -> R.string.controls_subtitle_unlocked
                                    else -> R.string.controls_subtitle_locked
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (snapshot.hasPin && !parentUnlocked) {
                        FilledTonalButton(
                            onClick = { requirePin {} },
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .heightIn(min = 40.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_unlock))
                        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HierarchyRuleBanner()

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_global_title),
                scopeLabel = stringResource(R.string.scope_all_devices),
                summaryText = globalSummary,
                secondaryText = globalExtraNote,
                accentColor = globalAccent,
                progress = globalProgress,
                badgeText = when {
                    summary.globalBlocked -> stringResource(
                        if (globalLimitSec == 0) R.string.controls_blocked_badge else R.string.today_device_blocked
                    )
                    globalWarning -> stringResource(R.string.today_device_warning)
                    summary.globalExtraSeconds > 0 -> "+${LimitEngine.formatDuration(summary.globalExtraSeconds)}"
                    else -> null
                },
                badgeTextColor = when {
                    summary.globalBlocked -> MaterialTheme.colorScheme.onErrorContainer
                    globalWarning -> ext.onWarningContainer
                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                },
                badgeContainerColor = when {
                    summary.globalBlocked -> MaterialTheme.colorScheme.errorContainer
                    globalWarning -> ext.warningContainer
                    else -> MaterialTheme.colorScheme.primaryContainer
                },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = globalAccent,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.GLOBAL_LIMIT) }
            )

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_device_title),
                scopeLabel = stringResource(R.string.scope_each_device),
                summaryText = deviceSummary,
                accentColor = deviceAccent,
                progress = deviceProgress,
                badgeText = when {
                    !isParentMode && summary.currentDeviceBlocked -> stringResource(
                        if (summary.currentDeviceLimitSeconds == 0) R.string.controls_blocked_badge else R.string.today_device_blocked
                    )
                    !isParentMode && summary.currentDeviceExtraSeconds > 0 ->
                        "+${LimitEngine.formatDuration(summary.currentDeviceExtraSeconds)}"
                    else -> null
                },
                badgeTextColor = if (!isParentMode && summary.currentDeviceBlocked) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                badgeContainerColor = if (!isParentMode && summary.currentDeviceBlocked) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Phone,
                        contentDescription = null,
                        tint = deviceAccent,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.DEVICE_LIMIT) }
            )

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_categories_title),
                scopeLabel = stringResource(R.string.scope_all_devices_by_category),
                summaryText = categoriesSummary,
                accentColor = if (blockedCatsCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                badgeText = if (blockedCatsCount > 0) {
                    "$blockedCatsCount ${stringResource(R.string.today_cat_status_blocked).lowercase()}"
                } else null,
                badgeTextColor = MaterialTheme.colorScheme.onErrorContainer,
                badgeContainerColor = MaterialTheme.colorScheme.errorContainer,
                icon = {
                    CategoryGlyph(
                        iconKey = "utility",
                        tint = if (blockedCatsCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.CATEGORIES) }
            )

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_downtime_title),
                scopeLabel = stringResource(R.string.scope_all_devices),
                summaryText = dtSummary,
                secondaryText = dtSecondaryNote,
                accentColor = if (dtActiveNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                badgeText = if (dtActiveNow) stringResource(R.string.controls_summary_downtime_active_now) else null,
                badgeTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.DateRange,
                        contentDescription = null,
                        tint = if (dt.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.DOWNTIME) }
            )

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_extra_title),
                scopeLabel = stringResource(R.string.scope_today_only),
                summaryText = extraSummary,
                accentColor = MaterialTheme.colorScheme.primary,
                badgeText = if (totalExtraMin > 0) "+${LimitEngine.formatDuration(totalExtraMin * 60)}" else null,
                badgeTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.AddCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.EXTRA_TIME) }
            )

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_profile_title),
                scopeLabel = stringResource(R.string.scope_profile_and_local_security),
                summaryText = profileSummary,
                accentColor = if (missingPermsCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                badgeText = if (missingPermsCount > 0) {
                    pluralStringResource(R.plurals.permissions_ko_badge, missingPermsCount, missingPermsCount)
                } else null,
                badgeTextColor = MaterialTheme.colorScheme.onErrorContainer,
                badgeContainerColor = MaterialTheme.colorScheme.errorContainer,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = if (missingPermsCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.PROFILE_PIN) }
            )

            ControlsIndexCard(
                title = stringResource(R.string.controls_card_groups_title),
                scopeLabel = stringResource(R.string.scope_groups_and_server),
                summaryText = groupsSummary,
                accentColor = if (snapshot.isPaired) ext.success else MaterialTheme.colorScheme.primary,
                badgeText = when {
                    snapshot.syncStatus.lastError != null -> stringResource(R.string.status_offline)
                    snapshot.isPaired -> stringResource(R.string.status_connected)
                    isParentMode -> stringResource(R.string.status_unpaired)
                    else -> stringResource(R.string.status_local)
                },
                badgeTextColor = when {
                    snapshot.syncStatus.lastError != null -> ext.onWarningContainer
                    snapshot.isPaired -> ext.onSuccessContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                badgeContainerColor = when {
                    snapshot.syncStatus.lastError != null -> ext.warningContainer
                    snapshot.isPaired -> ext.successContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = if (snapshot.isPaired) ext.success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                onClick = { onOpenSection(ControlsSection.GROUPS_SERVER) }
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ControlsIndexCard(
    title: String,
    scopeLabel: String,
    summaryText: String,
    accentColor: Color,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    secondaryText: String? = null,
    progress: Float? = null,
    badgeText: String? = null,
    badgeTextColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    val openCd = stringResource(R.string.controls_open_section_cd, title)
    SurfaceCard(
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics { contentDescription = openCd }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    icon()
                }
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = scopeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!secondaryText.isNullOrBlank()) {
                        Text(
                            text = secondaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(
                        text = badgeText,
                        textColor = badgeTextColor,
                        backgroundColor = badgeContainerColor
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (progress != null) {
                HorizontalUsageBar(
                    progress = progress,
                    color = accentColor,
                    height = 6.dp
                )
            }
        }
    }
}

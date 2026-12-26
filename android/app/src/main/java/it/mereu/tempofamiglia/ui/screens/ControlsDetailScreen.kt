package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.InstalledAppItem
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.ControlsSection
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceLimitMode
import it.mereu.tempofamiglia.domain.DeviceLimitSource
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.DeviceUnlimitedCountingState
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.LimitExemptions
import it.mereu.tempofamiglia.domain.LimitSliderPolicy
import it.mereu.tempofamiglia.domain.ManagedGroupSummary
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.UnlimitedCountingPolicy
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.domain.UsageProgressPolicy
import it.mereu.tempofamiglia.domain.UsageProgressStatus
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.CategoryGlyph
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.ChangePinDialog
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.DetailPageHeader
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.OutlinedSectionCard
import it.mereu.tempofamiglia.ui.components.PersonalServerBenefitsCard
import it.mereu.tempofamiglia.ui.components.RemovePinDialog
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.SetPinDialog
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.components.UnifiedLimitSlider
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlsDetailScreen(
    section: ControlsSection,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    permissions: PermissionSnapshot,
    parentUnlocked: Boolean,
    requirePin: (() -> Unit) -> Unit,
    onBack: () -> Unit,
    onRequestExtraTime: (ExtraTimeTarget, String) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenForgotPin: () -> Unit,
    onOpenAddGroup: () -> Unit,
    onRenameGroup: (ManagedGroupSummary) -> Unit,
    onRemoveGroup: (ManagedGroupSummary) -> Unit,
    onOpenDevicesTab: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = snapshot.config
    val ext = TempoTheme.extended

    val isParentMode = snapshot.deviceRole == DeviceRole.PARENT
    val isSelfMode = snapshot.usageMode == UsageMode.SELF && !isParentMode

    var editingCategory by remember { mutableStateOf<CategoryRule?>(null) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var showDefaultCategorySheet by remember { mutableStateOf(false) }
    var showDevicePerDay by remember { mutableStateOf(config.devicePerDayLimits.isNotEmpty()) }
    var showGlobalExemptCatsPicker by remember { mutableStateOf(false) }
    var showGlobalExemptAppsPicker by remember { mutableStateOf(false) }
    var showDeviceExemptCatsPicker by remember { mutableStateOf(false) }
    var showDeviceExemptAppsPicker by remember { mutableStateOf(false) }
    var showDowntimeExemptCatsPicker by remember { mutableStateOf(false) }
    var showDowntimeExemptAppsPicker by remember { mutableStateOf(false) }
    var editingDeviceOverride by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showSetPinDialog by remember { mutableStateOf(false) }
    var showRemovePinDialog by remember { mutableStateOf(false) }
    var showChangeRoleDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var syncBusy by remember { mutableStateOf(false) }

    val sectionTitle = stringResource(
        when (section) {
            ControlsSection.GLOBAL_LIMIT -> R.string.controls_card_global_title
            ControlsSection.DEVICE_LIMIT -> R.string.controls_card_device_title
            ControlsSection.CATEGORIES -> R.string.controls_card_categories_title
            ControlsSection.DOWNTIME -> R.string.controls_card_downtime_title
            ControlsSection.EXTRA_TIME -> R.string.controls_card_extra_title
            ControlsSection.PROFILE_PIN -> R.string.controls_card_profile_title
            ControlsSection.GROUPS_SERVER -> R.string.controls_card_groups_title
        }
    )
    val sectionSubtitle = stringResource(
        when (section) {
            ControlsSection.GLOBAL_LIMIT -> R.string.controls_detail_sub_global
            ControlsSection.DEVICE_LIMIT -> R.string.controls_detail_sub_device
            ControlsSection.CATEGORIES -> R.string.controls_detail_sub_categories
            ControlsSection.DOWNTIME -> R.string.controls_detail_sub_downtime
            ControlsSection.EXTRA_TIME -> R.string.controls_detail_sub_extra
            ControlsSection.PROFILE_PIN -> R.string.controls_detail_sub_profile
            ControlsSection.GROUPS_SERVER -> R.string.controls_detail_sub_groups
        }
    )
    val sectionScope = stringResource(
        when (section) {
            ControlsSection.GLOBAL_LIMIT -> R.string.scope_all_devices
            ControlsSection.DEVICE_LIMIT -> R.string.scope_each_device
            ControlsSection.CATEGORIES -> R.string.scope_all_devices_by_category
            ControlsSection.DOWNTIME -> R.string.scope_all_devices
            ControlsSection.EXTRA_TIME -> R.string.scope_today_only
            ControlsSection.PROFILE_PIN -> R.string.scope_profile_and_local_security
            ControlsSection.GROUPS_SERVER -> R.string.scope_groups_and_server
        }
    )
    val breadcrumb = stringResource(R.string.breadcrumb_controls_section, sectionTitle)
    val globalTargetLabel = stringResource(R.string.today_extra_global_target)
    val missingLabels = remember(context, permissions) { UiStrings.missingPermissionLabels(context, permissions) }
    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = breadcrumb,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = sectionTitle,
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ElevatedHeroCard {
                DetailPageHeader(
                    breadcrumb = breadcrumb,
                    title = sectionTitle,
                    subtitle = sectionSubtitle,
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            when (section) {
                                ControlsSection.GLOBAL_LIMIT -> Icon(
                                    Icons.Rounded.Settings,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                ControlsSection.DEVICE_LIMIT -> Icon(
                                    Icons.Rounded.Phone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                ControlsSection.CATEGORIES -> CategoryGlyph(
                                    iconKey = "utility",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                ControlsSection.DOWNTIME -> Icon(
                                    Icons.Rounded.DateRange,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                ControlsSection.EXTRA_TIME -> Icon(
                                    Icons.Rounded.AddCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                ControlsSection.PROFILE_PIN -> Icon(
                                    Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                ControlsSection.GROUPS_SERVER -> Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    },
                    scopeBadge = sectionScope,
                    modifier = Modifier.padding(20.dp)
                )
            }

            when (section) {
                ControlsSection.GLOBAL_LIMIT -> {
                    SurfaceCard {
                        val totalLimitSec = summary.globalLimitSeconds
                        val totalDisplayedSec = if (totalLimitSec != null) summary.globalCountedSeconds else summary.totalSeconds
                        val totalExcludedSec = (summary.totalSeconds - summary.globalCountedSeconds).coerceAtLeast(0)
                        val totalProgress = UsageProgressPolicy.compute(
                            usedSeconds = totalDisplayedSec,
                            limitSeconds = totalLimitSec,
                            warningThresholdSeconds = config.warningThresholdMinutes * 60
                        )
                        val totalAccent = when (totalProgress.status) {
                            UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                            UsageProgressStatus.WARNING -> ext.warning
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (isSelfMode) R.string.controls_global_limit_title_self
                                    else R.string.controls_global_limit_title_minor
                                ),
                                style = MaterialTheme.typography.titleSmall
                            )
                            HorizontalUsageBar(
                                progress = totalProgress.fraction,
                                color = totalAccent,
                                height = 12.dp
                            )
                            Text(
                                when {
                                    config.globalDailyLimitMinutes == null -> stringResource(R.string.controls_global_limit_unlimited)
                                    config.globalDailyLimitMinutes <= 0 -> stringResource(R.string.today_total_blocked_desc)
                                    else -> stringResource(
                                        if (isSelfMode) R.string.controls_global_limit_value_self
                                        else R.string.controls_global_limit_value_minor,
                                        LimitEngine.formatDuration(config.globalDailyLimitMinutes * 60)
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (totalExcludedSec > 0) {
                                Text(
                                    stringResource(
                                        R.string.exempt_time_excluded_note,
                                        LimitEngine.formatDuration(totalExcludedSec)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            UnifiedLimitSlider(
                                limitMinutes = config.globalDailyLimitMinutes,
                                onLimitChange = { next ->
                                    requirePin { repo.updateGlobalLimit(next) }
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                stringResource(R.string.controls_global_exempt_scope),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ExemptionSelectorCard(
                                title = stringResource(R.string.controls_global_exempt_categories_title),
                                summaryText = formatCategoryNamesSummary(config, config.globalExemptCategoryIds),
                                countBadge = formatExemptCategoriesCount(config.globalExemptCategoryIds.size),
                                hasItems = config.globalExemptCategoryIds.isNotEmpty(),
                                onClick = { requirePin { showGlobalExemptCatsPicker = true } }
                            )
                            ExemptionSelectorCard(
                                title = stringResource(R.string.controls_global_exempt_apps_title),
                                summaryText = formatPackageNamesSummary(repo, config.globalExemptPackages),
                                countBadge = formatExemptAppsCount(config.globalExemptPackages.size),
                                hasItems = config.globalExemptPackages.isNotEmpty(),
                                onClick = { requirePin { showGlobalExemptAppsPicker = true } }
                            )
                            if (config.globalExemptDeviceIds.isNotEmpty()) {
                                val exemptDeviceNames = config.globalExemptDeviceIds.sorted().map { devId ->
                                    when {
                                        devId == snapshot.deviceId -> snapshot.deviceName
                                        else -> snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName ?: devId
                                    }
                                }.joinToString(", ")
                                Text(
                                    stringResource(R.string.controls_global_exempt_devices_note, exemptDeviceNames),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                ControlsSection.DEVICE_LIMIT -> {
                    SurfaceCard {
                        val devDefaultLimit = config.deviceDailyLimitMinutes
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                stringResource(R.string.controls_device_default_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                when {
                                    devDefaultLimit == null -> stringResource(R.string.controls_device_default_unlimited)
                                    devDefaultLimit <= 0 -> stringResource(R.string.limit_slider_blocked_value)
                                    else -> stringResource(
                                        R.string.controls_device_default_value,
                                        LimitEngine.formatDuration(devDefaultLimit * 60)
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            UnifiedLimitSlider(
                                limitMinutes = devDefaultLimit,
                                onLimitChange = { next ->
                                    requirePin {
                                        repo.updateDeviceDefaultLimit(
                                            limitMinutes = next,
                                            perDayLimits = config.devicePerDayLimits
                                        )
                                    }
                                }
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { showDevicePerDay = !showDevicePerDay }
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(R.string.controls_per_day_toggle),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = if (showDevicePerDay) Icons.Rounded.KeyboardArrowUp
                                    else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(
                                        if (showDevicePerDay) R.string.controls_hide_days_cd
                                        else R.string.controls_show_days_cd
                                    ),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (showDevicePerDay) {
                                (1..7).forEach { day ->
                                    val hasOverride = config.devicePerDayLimits.containsKey(day)
                                    val dayLimit = if (hasOverride) config.devicePerDayLimits[day] else devDefaultLimit
                                    val dayLabelText = when {
                                        dayLimit == null -> "24h · ∞"
                                        dayLimit <= 0 -> stringResource(R.string.limit_slider_blocked_value)
                                        else -> LimitEngine.formatDuration(dayLimit * 60)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        FilterChip(
                                            selected = hasOverride,
                                            onClick = {
                                                requirePin {
                                                    val next = if (hasOverride) config.devicePerDayLimits - day
                                                    else config.devicePerDayLimits + (day to devDefaultLimit)
                                                    repo.updateDeviceDefaultLimit(devDefaultLimit, next)
                                                }
                                            },
                                            label = { Text(UiStrings.dayFullLabel(context, day).take(3)) }
                                        )
                                        if (hasOverride) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton(
                                                    onClick = {
                                                        requirePin {
                                                            repo.updateDeviceDefaultLimit(
                                                                devDefaultLimit,
                                                                config.devicePerDayLimits + (day to LimitSliderPolicy.stepDown(dayLimit))
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text(stringResource(R.string.common_minus_sign)) }
                                                Text(dayLabelText, style = MaterialTheme.typography.labelLarge)
                                                TextButton(
                                                    onClick = {
                                                        requirePin {
                                                            repo.updateDeviceDefaultLimit(
                                                                devDefaultLimit,
                                                                config.devicePerDayLimits + (day to LimitSliderPolicy.stepUp(dayLimit))
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text(stringResource(R.string.common_plus_sign)) }
                                            }
                                        } else {
                                            Text(
                                                stringResource(R.string.common_default),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                stringResource(R.string.controls_device_exempt_scope),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ExemptionSelectorCard(
                                title = stringResource(R.string.controls_device_exempt_categories_title),
                                summaryText = formatCategoryNamesSummary(config, config.deviceExemptCategoryIds),
                                countBadge = formatExemptCategoriesCount(config.deviceExemptCategoryIds.size),
                                hasItems = config.deviceExemptCategoryIds.isNotEmpty(),
                                onClick = { requirePin { showDeviceExemptCatsPicker = true } }
                            )
                            ExemptionSelectorCard(
                                title = stringResource(R.string.controls_device_exempt_apps_title),
                                summaryText = formatPackageNamesSummary(repo, config.deviceExemptPackages),
                                countBadge = formatExemptAppsCount(config.deviceExemptPackages.size),
                                hasItems = config.deviceExemptPackages.isNotEmpty(),
                                onClick = { requirePin { showDeviceExemptAppsPicker = true } }
                            )
                        }
                    }

                    SectionHeader(
                        title = stringResource(
                            if (isSelfMode) R.string.controls_device_override_header_self
                            else R.string.controls_device_override_header_minor
                        ),
                        scopeLabel = stringResource(R.string.scope_each_device)
                    )
                    val dayKey = LocalStore.currentRomeDayKey()
                    val dayOfWeek = LocalStore.currentRomeDayOfWeek()
                    val thisSuffix = stringResource(R.string.common_this_suffix, snapshot.deviceName)
                    val knownDevices = buildList {
                        if (!isParentMode) {
                            add(Triple(snapshot.deviceId, thisSuffix, true))
                        }
                        snapshot.devices
                            .filter { it.deviceId != snapshot.deviceId && it.role == DeviceRole.CHILD }
                            .forEach { add(Triple(it.deviceId, it.deviceName, false)) }
                    }
                    if (knownDevices.isEmpty()) {
                        SurfaceCard {
                            Text(
                                stringResource(
                                    if (isSelfMode) R.string.controls_device_override_empty_self
                                    else R.string.controls_device_override_empty_minor
                                ),
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            knownDevices.forEach { (devId, devLabel, isThisDevice) ->
                                val rawUsedSec = summary.byDeviceSeconds[devId] ?: 0
                                val countedUsedSec = summary.byDeviceCountedSeconds[devId] ?: rawUsedSec
                                val resolved = LimitEngine.resolveDeviceLimit(config, devId, dayKey, dayOfWeek)
                                val devUnlimitedState = UnlimitedCountingPolicy.resolveDevice(config, devId, dayKey, dayOfWeek)
                                val effMin = resolved.effectiveDeviceMinutes
                                val effSec = effMin?.times(60)
                                val usedSec = if (effSec != null) countedUsedSec else rawUsedSec
                                val excludedSec = (rawUsedSec - countedUsedSec).coerceAtLeast(0)
                                val hasOverride = config.deviceLimitOverrides.containsKey(devId)
                                val hasCustomExemptions = LimitEngine.hasCustomDeviceExemptions(config, devId)
                                val unlimitedText = stringResource(R.string.common_unlimited)
                                val blockedText = stringResource(R.string.controls_blocked_badge)
                                val devProgress = UsageProgressPolicy.compute(
                                    usedSeconds = usedSec,
                                    limitSeconds = effSec,
                                    warningThresholdSeconds = config.warningThresholdMinutes * 60
                                )
                                val devAccent = when (devProgress.status) {
                                    UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                    UsageProgressStatus.WARNING -> ext.warning
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                val scopeText = if (isThisDevice) {
                                    stringResource(R.string.scope_this_device_only)
                                } else {
                                    stringResource(R.string.scope_named_device_only, devLabel)
                                }
                                val pillText = when (resolved.source) {
                                    DeviceLimitSource.GENERAL_DEVICE_DEFAULT,
                                    DeviceLimitSource.GENERAL_DEVICE_PER_DAY ->
                                        stringResource(
                                            R.string.controls_device_row_badge_general,
                                            when {
                                                effMin == null -> unlimitedText
                                                effMin <= 0 -> blockedText
                                                else -> LimitEngine.formatDuration(effMin * 60)
                                            }
                                        )
                                    DeviceLimitSource.GENERAL_GLOBAL_FALLBACK,
                                    DeviceLimitSource.GENERAL_UNLIMITED ->
                                        stringResource(R.string.controls_device_row_badge_general, unlimitedText)
                                    DeviceLimitSource.CUSTOM_DEVICE ->
                                        stringResource(
                                            R.string.controls_device_row_badge_custom,
                                            when {
                                                effMin == null -> unlimitedText
                                                effMin <= 0 -> blockedText
                                                else -> LimitEngine.formatDuration(effMin * 60)
                                            }
                                        )
                                    DeviceLimitSource.UNLIMITED_DEVICE ->
                                        stringResource(R.string.controls_device_row_badge_unlimited)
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
                                SurfaceCard(
                                    modifier = Modifier.clickable { requirePin { editingDeviceOverride = devId to devLabel } }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Phone,
                                                contentDescription = null,
                                                tint = devAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(devLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    scopeText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            StatusBadge(
                                                text = pillText,
                                                textColor = when {
                                                    effMin != null && effMin <= 0 -> MaterialTheme.colorScheme.onErrorContainer
                                                    hasOverride -> MaterialTheme.colorScheme.onPrimaryContainer
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                backgroundColor = when {
                                                    effMin != null && effMin <= 0 -> MaterialTheme.colorScheme.errorContainer
                                                    hasOverride -> MaterialTheme.colorScheme.primaryContainer
                                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                                }
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowRight,
                                                contentDescription = stringResource(R.string.controls_edit_device_cd),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        HorizontalUsageBar(
                                            progress = devProgress.fraction,
                                            color = devAccent,
                                            height = 8.dp
                                        )
                                        Text(
                                            stringResource(R.string.controls_device_today_used, LimitEngine.formatDuration(usedSec)) +
                                                when {
                                                    effMin == null -> " · ${UiStrings.deviceUnlimitedSummary(context, devUnlimitedState)}"
                                                    effMin <= 0 -> " · $blockedText"
                                                    else -> " / ${LimitEngine.formatDuration(effMin * 60)}"
                                                } +
                                                (if (excludedSec > 0) " · ${stringResource(R.string.exempt_time_excluded_short, LimitEngine.formatDuration(excludedSec))}" else "") +
                                                " · $sourceText",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (effMin == null && !devUnlimitedState.countsInGlobal) {
                                            StatusBadge(
                                                text = stringResource(R.string.controls_cat_badge_exempt_global),
                                                textColor = ext.onSuccessContainer,
                                                backgroundColor = ext.successContainer
                                            )
                                        }
                                        if (hasCustomExemptions) {
                                            StatusBadge(
                                                text = "${stringResource(R.string.controls_device_modal_exempt_custom_badge)}: ${
                                                    formatExemptionsShortSummary(LimitEngine.effectiveDeviceExemptions(config, devId))
                                                }",
                                                textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                backgroundColor = MaterialTheme.colorScheme.secondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ControlsSection.CATEGORIES -> {
                    SectionHeader(
                        title = stringResource(R.string.controls_categories_header),
                        scopeLabel = stringResource(R.string.scope_all_devices_by_category),
                        trailing = {
                            FilledTonalButton(
                                onClick = { requirePin { showNewCategoryDialog = true } },
                                modifier = Modifier.heightIn(min = 40.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.controls_category_new))
                            }
                        }
                    )

                    SurfaceCard {
                        config.categories.forEachIndexed { idx, cat ->
                            val catTotal = summary.byCategory[cat.id]
                            val catUnlimitedState = UnlimitedCountingPolicy.resolveCategory(config, cat)
                            val limitText = when {
                                cat.dailyLimitMinutes == null -> UiStrings.categoryUnlimitedSummary(context, catUnlimitedState)
                                cat.dailyLimitMinutes <= 0 -> stringResource(R.string.controls_blocked_badge)
                                else -> stringResource(R.string.controls_limit_per_day, LimitEngine.formatDuration(cat.dailyLimitMinutes * 60))
                            }
                            val appsCountText = pluralStringResource(
                                R.plurals.category_apps_count,
                                cat.packages.size,
                                cat.packages.size
                            )
                            val customDaysText = if (cat.perDayLimits.isNotEmpty()) {
                                pluralStringResource(
                                    R.plurals.category_custom_days_count,
                                    cat.perDayLimits.size,
                                    cat.perDayLimits.size
                                )
                            } else ""
                            val catDisplayedSec = if (catTotal?.limitSeconds != null) {
                                catTotal.countedSeconds
                            } else {
                                catTotal?.usedSeconds ?: 0
                            }
                            val catProgress = UsageProgressPolicy.compute(
                                usedSeconds = catDisplayedSec,
                                limitSeconds = catTotal?.limitSeconds,
                                warningThresholdSeconds = config.warningThresholdMinutes * 60,
                                enabled = cat.enabled
                            )
                            val catBarColor = when (catProgress.status) {
                                UsageProgressStatus.BLOCKED -> MaterialTheme.colorScheme.error
                                UsageProgressStatus.WARNING -> ext.warning
                                else -> parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { requirePin { editingCategory = cat } }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex, size = 38.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cat.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            stringResource(R.string.scope_category_named, cat.name),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "$limitText · $appsCountText$customDaysText",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val exGlobal = config.globalExemptCategoryIds.contains(cat.id)
                                        val exDevice = config.deviceExemptCategoryIds.contains(cat.id)
                                        val exNight = config.downtime.exemptCategoryIds.contains(cat.id)
                                        if (exGlobal || exDevice || exNight) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (exGlobal || exDevice) {
                                                    StatusBadge(
                                                        text = stringResource(
                                                            when {
                                                                exGlobal && exDevice -> R.string.controls_cat_badge_exempt_both
                                                                exGlobal -> R.string.controls_cat_badge_exempt_global
                                                                else -> R.string.controls_cat_badge_exempt_device
                                                            }
                                                        ),
                                                        textColor = ext.onSuccessContainer,
                                                        backgroundColor = ext.successContainer
                                                    )
                                                }
                                                if (exNight) {
                                                    StatusBadge(
                                                        text = stringResource(R.string.apps_badge_exempt_night),
                                                        textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Switch(
                                        checked = cat.enabled,
                                        onCheckedChange = { enabled ->
                                            requirePin { repo.toggleCategory(cat.id, enabled) }
                                        }
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.controls_edit_category_cd),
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
                            }
                            if (idx < config.categories.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }
                    }

                    val defaultCat = config.defaultCategoryId?.let { id -> config.categories.firstOrNull { it.id == id } }
                    OutlinedSectionCard(
                        modifier = Modifier.clickable { requirePin { showDefaultCategorySheet = true } }
                    ) {
                        ListItem(
                            headlineContent = {
                                Text(stringResource(R.string.controls_default_category_title), style = MaterialTheme.typography.titleSmall)
                            },
                            supportingContent = {
                                Text(
                                    stringResource(R.string.controls_default_category_desc),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    when {
                                        defaultCat == null -> StatusBadge(
                                            stringResource(R.string.common_none),
                                            MaterialTheme.colorScheme.onSurfaceVariant,
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                        !defaultCat.enabled -> StatusBadge(
                                            stringResource(R.string.controls_default_category_disabled, defaultCat.name),
                                            ext.onWarningContainer,
                                            ext.warningContainer
                                        )
                                        else -> {
                                            val col = parseHexColor(defaultCat.colorHex, MaterialTheme.colorScheme.primary)
                                            StatusBadge(
                                                defaultCat.name,
                                                col,
                                                harmonizedCategoryContainer(col, ext.isDark)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }

                ControlsSection.DOWNTIME -> {
                    SurfaceCard {
                        val dt = config.downtime
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.controls_downtime_title), style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${LimitEngine.formatMinutesOfDay(dt.startMinutes)} → ${LimitEngine.formatMinutesOfDay(dt.endMinutes)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        stringResource(R.string.controls_downtime_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(
                                    checked = dt.enabled,
                                    onCheckedChange = { enabled ->
                                        requirePin { repo.updateDowntime(dt.copy(enabled = enabled)) }
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TimeStepperBox(
                                    label = stringResource(R.string.controls_downtime_start),
                                    minutes = dt.startMinutes,
                                    modifier = Modifier.weight(1f),
                                    onChange = { next -> requirePin { repo.updateDowntime(dt.copy(startMinutes = next)) } }
                                )
                                TimeStepperBox(
                                    label = stringResource(R.string.controls_downtime_end),
                                    minutes = dt.endMinutes,
                                    modifier = Modifier.weight(1f),
                                    onChange = { next -> requirePin { repo.updateDowntime(dt.copy(endMinutes = next)) } }
                                )
                            }

                            Text(
                                stringResource(R.string.controls_downtime_days),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                (1..7).forEach { day ->
                                    val selected = dt.daysOfWeek.contains(day)
                                    val dayName = UiStrings.dayFullLabel(context, day)
                                    val cd = stringResource(
                                        if (selected) R.string.controls_downtime_day_active_cd
                                        else R.string.controls_downtime_day_inactive_cd,
                                        dayName
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceContainerHighest
                                            )
                                            .clickable {
                                                requirePin {
                                                    val nextDays = if (selected) dt.daysOfWeek - day else dt.daysOfWeek + day
                                                    repo.updateDowntime(dt.copy(daysOfWeek = nextDays))
                                                }
                                            }
                                            .semantics { contentDescription = cd },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = UiStrings.dayShortLabel(context, day),
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                stringResource(R.string.controls_downtime_exempt_scope),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ExemptionSelectorCard(
                                title = stringResource(R.string.controls_downtime_exempt_categories_title),
                                summaryText = formatCategoryNamesSummary(config, dt.exemptCategoryIds),
                                countBadge = formatExemptCategoriesCount(dt.exemptCategoryIds.size),
                                hasItems = dt.exemptCategoryIds.isNotEmpty(),
                                onClick = { requirePin { showDowntimeExemptCatsPicker = true } }
                            )
                            ExemptionSelectorCard(
                                title = stringResource(R.string.controls_downtime_exempt_apps_title),
                                summaryText = formatPackageNamesSummary(repo, dt.exemptPackages),
                                countBadge = formatExemptAppsCount(dt.exemptPackages.size),
                                hasItems = dt.exemptPackages.isNotEmpty(),
                                onClick = { requirePin { showDowntimeExemptAppsPicker = true } }
                            )
                        }
                    }
                }

                ControlsSection.EXTRA_TIME -> {
                    val dayKey = LocalStore.currentRomeDayKey()
                    val todayAdj = config.dailyAdjustments[dayKey]
                    SurfaceCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onRequestExtraTime(ExtraTimeTarget.Global, globalTargetLabel) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.controls_extra_global_btn))
                            }
                            if ((todayAdj?.extraGlobalMinutes ?: 0) > 0) {
                                Text(
                                    stringResource(
                                        R.string.controls_summary_extra_granted,
                                        LimitEngine.formatDuration((todayAdj?.extraGlobalMinutes ?: 0) * 60)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    val thisSuffix = stringResource(R.string.common_this_suffix, snapshot.deviceName)
                    val deviceTargets = buildList {
                        if (!isParentMode) add(snapshot.deviceId to thisSuffix)
                        snapshot.devices
                            .filter { it.deviceId != snapshot.deviceId && it.role == DeviceRole.CHILD }
                            .forEach { add(it.deviceId to it.deviceName) }
                    }
                    if (deviceTargets.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.controls_extra_devices_header))
                        SurfaceCard {
                            deviceTargets.forEachIndexed { idx, (devId, devLabel) ->
                                val extraMin = todayAdj?.extraByDeviceMinutes?.get(devId) ?: 0
                                ListItem(
                                    modifier = Modifier.clickable {
                                        onRequestExtraTime(ExtraTimeTarget.Device(devId), devLabel)
                                    },
                                    leadingContent = {
                                        Icon(
                                            Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    headlineContent = { Text(devLabel) },
                                    supportingContent = if (extraMin > 0) {
                                        {
                                            Text(
                                                "+${LimitEngine.formatDuration(extraMin * 60)}",
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else null,
                                    trailingContent = {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = stringResource(R.string.today_extra_short),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                                if (idx < deviceTargets.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }

                    val enabledCats = config.categories.filter { it.enabled }
                    if (enabledCats.isNotEmpty()) {
                        SectionHeader(title = stringResource(R.string.controls_extra_categories_header))
                        SurfaceCard {
                            enabledCats.forEachIndexed { idx, cat ->
                                val extraMin = todayAdj?.extraByCategoryMinutes?.get(cat.id) ?: 0
                                ListItem(
                                    modifier = Modifier.clickable {
                                        onRequestExtraTime(ExtraTimeTarget.Category(cat.id), cat.name)
                                    },
                                    leadingContent = {
                                        CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex, size = 36.dp)
                                    },
                                    headlineContent = { Text(cat.name) },
                                    supportingContent = if (extraMin > 0) {
                                        {
                                            Text(
                                                "+${LimitEngine.formatDuration(extraMin * 60)}",
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else null,
                                    trailingContent = {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = stringResource(R.string.today_extra_short),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                                if (idx < enabledCats.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }

                    SectionHeader(title = stringResource(R.string.controls_extra_reset_header))
                    SurfaceCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            OutlinedButton(
                                onClick = { requirePin { showResetConfirm = true } },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.controls_reset_today_btn))
                            }
                        }
                    }
                }

                ControlsSection.PROFILE_PIN -> {
                    SurfaceCard {
                        ListItem(
                            modifier = Modifier.clickable { requirePin { showProfileDialog = true } },
                            leadingContent = {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            headlineContent = {
                                Text(
                                    stringResource(
                                        if (isSelfMode) R.string.controls_profile_row_self
                                        else R.string.controls_profile_row_minor
                                    )
                                )
                            },
                            supportingContent = {
                                Text(
                                    stringResource(
                                        R.string.controls_profile_row_desc,
                                        config.childName,
                                        config.warningThresholdMinutes
                                    )
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(R.string.common_edit),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        val roleLabel = UiStrings.usageRoleLabel(context, snapshot.usageMode, snapshot.deviceRole)
                        ListItem(
                            modifier = Modifier.clickable { requirePin { showChangeRoleDialog = true } },
                            leadingContent = {
                                Icon(Icons.Rounded.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            headlineContent = { Text(stringResource(R.string.controls_role_row_title)) },
                            supportingContent = {
                                Text(
                                    stringResource(
                                        if (isParentMode) R.string.controls_role_desc_parent
                                        else R.string.controls_role_desc_controlled,
                                        roleLabel
                                    )
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(R.string.common_change),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        ListItem(
                            modifier = Modifier.clickable {
                                if (snapshot.hasPin) requirePin { showChangePinDialog = true }
                                else showSetPinDialog = true
                            },
                            leadingContent = {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            headlineContent = {
                                Text(
                                    stringResource(
                                        if (isSelfMode) R.string.controls_pin_row_self
                                        else R.string.controls_pin_row_minor
                                    )
                                )
                            },
                            supportingContent = {
                                Text(
                                    stringResource(
                                        if (snapshot.hasPin) R.string.controls_pin_row_desc_set
                                        else R.string.controls_pin_row_desc_unset
                                    )
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(
                                            if (snapshot.hasPin) R.string.common_change
                                            else R.string.controls_pin_set_btn
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        if (snapshot.hasPin) {
                            Row(
                                modifier = Modifier.padding(start = 52.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(
                                    onClick = onOpenForgotPin,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.controls_pin_forgot_link))
                                }
                            }
                            if (isSelfMode) {
                                Box(modifier = Modifier.padding(start = 52.dp, bottom = 4.dp)) {
                                    TextButton(
                                        onClick = { requirePin { showRemovePinDialog = true } },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(stringResource(R.string.controls_pin_remove_btn))
                                    }
                                }
                            }
                        }
                        if (DeviceRolePolicy.showsPermissionsUi(snapshot.deviceRole)) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            ListItem(
                                modifier = Modifier.clickable(onClick = onOpenPermissions),
                                leadingContent = {
                                    Icon(
                                        imageVector = if (permissions.allCoreGranted) Icons.Rounded.CheckCircle
                                        else Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = if (permissions.allCoreGranted) ext.success else MaterialTheme.colorScheme.error
                                    )
                                },
                                headlineContent = { Text(stringResource(R.string.controls_perms_row_title)) },
                                supportingContent = {
                                    Text(
                                        if (permissions.allCoreGranted) stringResource(R.string.controls_perms_all_ok)
                                        else stringResource(R.string.controls_perms_missing, missingLabels.joinToString(", ")),
                                        color = if (permissions.allCoreGranted) ext.success else MaterialTheme.colorScheme.error
                                    )
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusBadge(
                                            text = stringResource(
                                                if (permissions.allCoreGranted) R.string.common_ok
                                                else R.string.controls_perms_badge_check
                                            ),
                                            textColor = if (permissions.allCoreGranted) ext.onSuccessContainer
                                            else MaterialTheme.colorScheme.onErrorContainer,
                                            backgroundColor = if (permissions.allCoreGranted) ext.successContainer
                                            else MaterialTheme.colorScheme.errorContainer
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                }

                ControlsSection.GROUPS_SERVER -> {
                    SurfaceCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    stringResource(R.string.controls_groups_sync_status_card),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                StatusBadge(
                                    text = stringResource(
                                        when {
                                            snapshot.isPaired -> R.string.status_connected
                                            isParentMode -> R.string.status_unpaired
                                            else -> R.string.status_local
                                        }
                                    ),
                                    textColor = if (snapshot.isPaired) ext.onSuccessContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    backgroundColor = if (snapshot.isPaired) ext.successContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                            Text(
                                if (snapshot.syncStatus.lastSyncAtMs > 0L) {
                                    stringResource(R.string.devices_last_sync, timeFmt.format(Date(snapshot.syncStatus.lastSyncAtMs)))
                                } else {
                                    stringResource(R.string.devices_never_synced)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (snapshot.serverUrl.isNotBlank()) {
                                Text(
                                    stringResource(R.string.devices_server_line, snapshot.serverUrl),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (snapshot.syncStatus.lastError != null) {
                                Text(
                                    stringResource(R.string.devices_connection_error, snapshot.syncStatus.lastError),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.warning
                                )
                            }
                            val unsyncedCount = snapshot.deltas.count { !it.synced }
                            if (unsyncedCount > 0) {
                                StatusBadge(
                                    text = pluralStringResource(R.plurals.offline_queue_count, unsyncedCount, unsyncedCount),
                                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                            if (snapshot.isPaired) {
                                FilledTonalButton(
                                    onClick = {
                                        syncBusy = true
                                        scope.launch {
                                            val ok = repo.syncNow()
                                            syncBusy = false
                                            onShowMessage(
                                                if (ok) context.getString(R.string.devices_sync_done)
                                                else repo.state.value.syncStatus.lastError
                                                    ?: context.getString(R.string.auth_err_unreachable)
                                            )
                                        }
                                    },
                                    enabled = !syncBusy,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(if (syncBusy) R.string.common_wait else R.string.devices_sync_btn))
                                }
                            }
                            Button(
                                onClick = onOpenDevicesTab,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.controls_groups_open_devices_btn))
                            }
                        }
                    }

                    if (DeviceRolePolicy.canManageMultipleGroups(snapshot.deviceRole)) {
                        SectionHeader(
                            title = stringResource(R.string.groups_switch_title),
                            trailing = {
                                FilledTonalButton(
                                    onClick = onOpenAddGroup,
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.common_add))
                                }
                            }
                        )
                        SurfaceCard {
                            if (snapshot.managedGroups.isEmpty()) {
                                Text(
                                    stringResource(R.string.devices_create_desc),
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                snapshot.managedGroups.forEachIndexed { idx, group ->
                                    val isActive = group.id == snapshot.activeGroupId
                                    val syncText = if (group.lastSyncAtMs > 0L) {
                                        stringResource(R.string.groups_last_sync, timeFmt.format(Date(group.lastSyncAtMs)))
                                    } else {
                                        stringResource(R.string.groups_never_synced)
                                    }
                                    ListItem(
                                        modifier = Modifier.clickable {
                                            if (!isActive) {
                                                scope.launch {
                                                    repo.switchGroup(group.id)
                                                    onShowMessage(context.getString(R.string.groups_switched_snack, group.label))
                                                }
                                            }
                                        },
                                        leadingContent = {
                                            ChildAvatar(
                                                name = group.label,
                                                colorHex = if (isActive) "#1A73E8" else "#4E5E7A",
                                                size = 38.dp
                                            )
                                        },
                                        headlineContent = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    group.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (isActive) {
                                                    StatusBadge(
                                                        text = stringResource(R.string.groups_active_badge),
                                                        textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                                    )
                                                }
                                            }
                                        },
                                        supportingContent = {
                                            Text(
                                                "${group.serverUrl} · $syncText",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingContent = {
                                            Row {
                                                IconButton(onClick = { onRenameGroup(group) }) {
                                                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.common_rename))
                                                }
                                                IconButton(onClick = { onRemoveGroup(group) }) {
                                                    Icon(
                                                        Icons.Rounded.Delete,
                                                        contentDescription = stringResource(R.string.common_unlink),
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                    )
                                    if (idx < snapshot.managedGroups.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!snapshot.isPaired) {
                        PersonalServerBenefitsCard(
                            enabled = !syncBusy,
                            showLocalModeNote = DeviceRolePolicy.allowsLocalMode(snapshot.deviceRole),
                            onOpenGuideFailed = {
                                onShowMessage(context.getString(R.string.server_no_browser_short, ServerGuideInfo.GUIDE_URL))
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showNewCategoryDialog) {
        CategoryEditorDialog(
            initial = CategoryRule(
                id = "cat_${UUID.randomUUID().toString().take(8)}",
                name = "",
                icon = "other",
                colorHex = "#1E8E3E",
                enabled = true,
                dailyLimitMinutes = 60
            ),
            isNew = true,
            initialExemptFromGlobal = false,
            initialExemptFromDevice = false,
            onSave = { cat, exGlobal, exDevice ->
                requirePin {
                    repo.upsertCategory(cat, exemptFromGlobal = exGlobal, exemptFromDevice = exDevice)
                    showNewCategoryDialog = false
                    onShowMessage(context.getString(R.string.controls_cat_created, cat.name))
                }
            },
            onDelete = null,
            onDismiss = { showNewCategoryDialog = false }
        )
    }

    editingCategory?.let { cat ->
        CategoryEditorDialog(
            initial = cat,
            isNew = false,
            initialExemptFromGlobal = config.globalExemptCategoryIds.contains(cat.id),
            initialExemptFromDevice = config.deviceExemptCategoryIds.contains(cat.id),
            onSave = { updated, exGlobal, exDevice ->
                requirePin {
                    repo.upsertCategory(updated, exemptFromGlobal = exGlobal, exemptFromDevice = exDevice)
                    editingCategory = null
                    onShowMessage(context.getString(R.string.controls_cat_updated, updated.name))
                }
            },
            onDelete = {
                repo.deleteCategory(cat.id)
                editingCategory = null
                onShowMessage(context.getString(R.string.controls_cat_deleted, cat.name))
            },
            onDismiss = { editingCategory = null }
        )
    }

    if (showProfileDialog) {
        ProfileEditorDialog(
            isSelfMode = isSelfMode,
            initialName = config.childName,
            initialColor = config.avatarColorHex,
            initialWarningMinutes = config.warningThresholdMinutes,
            onSave = { name, color, warning ->
                repo.updateProfile(name, color, warning)
                showProfileDialog = false
                onShowMessage(context.getString(R.string.controls_profile_saved))
            },
            onDismiss = { showProfileDialog = false }
        )
    }

    if (showChangePinDialog) {
        ChangePinDialog(
            isSelfMode = isSelfMode,
            verifyCurrent = { repo.store.verifyPin(it) },
            getLockoutRemainingSeconds = { repo.store.getPinLockoutRemainingSeconds() },
            onSaveNewPin = {
                repo.store.setPin(it)
                onShowMessage(
                    context.getString(
                        if (isSelfMode) R.string.pin_updated_self else R.string.pin_updated_minor
                    )
                )
            },
            onDismiss = { showChangePinDialog = false }
        )
    }

    if (showSetPinDialog) {
        SetPinDialog(
            onSaveNewPin = {
                repo.store.setPin(it)
                onShowMessage(context.getString(R.string.pin_updated_self))
            },
            onDismiss = { showSetPinDialog = false }
        )
    }

    if (showRemovePinDialog) {
        RemovePinDialog(
            onConfirm = {
                repo.store.clearPin()
                onShowMessage(context.getString(R.string.pin_removed))
            },
            onDismiss = { showRemovePinDialog = false }
        )
    }

    if (showChangeRoleDialog) {
        var chosenMode by remember {
            mutableStateOf(
                when {
                    isParentMode -> 2
                    isSelfMode -> 0
                    else -> 1
                }
            )
        }
        val activeGroupLabel = snapshot.managedGroups.firstOrNull { it.id == snapshot.activeGroupId }?.label
            ?: snapshot.config.childName
        AlertDialog(
            onDismissRequest = { showChangeRoleDialog = false },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = ext.warning) },
            title = { Text(stringResource(R.string.controls_role_dialog_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val options = listOf(
                        Triple(0, R.string.controls_role_opt_self, R.string.controls_role_opt_self_desc),
                        Triple(1, R.string.controls_role_opt_child, R.string.controls_role_opt_child_desc),
                        Triple(2, R.string.controls_role_opt_parent, R.string.controls_role_opt_parent_desc)
                    )
                    options.forEach { (idx, titleRes, descRes) ->
                        ListItem(
                            modifier = Modifier.clickable { chosenMode = idx },
                            leadingContent = { RadioButton(selected = chosenMode == idx, onClick = { chosenMode = idx }) },
                            headlineContent = { Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall) },
                            supportingContent = { Text(stringResource(descRes), style = MaterialTheme.typography.bodySmall) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                    if (chosenMode != 2 && snapshot.managedGroups.size > 1) {
                        Text(
                            stringResource(R.string.controls_role_warn_multi_group, activeGroupLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.warning
                        )
                    }
                    if (chosenMode == 2 && !snapshot.isPaired) {
                        Text(
                            stringResource(R.string.controls_role_warn_no_server),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.warning
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showChangeRoleDialog = false
                        val (nextUsageMode, nextRole) = when (chosenMode) {
                            0 -> UsageMode.SELF to DeviceRole.CHILD
                            1 -> UsageMode.MINOR to DeviceRole.CHILD
                            else -> UsageMode.MINOR to DeviceRole.PARENT
                        }
                        if (nextUsageMode == UsageMode.MINOR && !repo.store.hasPin()) {
                            showSetPinDialog = true
                        }
                        repo.setUsageModeAndRole(nextUsageMode, nextRole)
                        val label = UiStrings.usageRoleLabel(context, nextUsageMode, nextRole)
                        onShowMessage(context.getString(R.string.controls_role_saved, label))
                        if (nextRole == DeviceRole.CHILD && !permissions.allCoreGranted) {
                            onOpenPermissions()
                        }
                    }
                ) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showChangeRoleDialog = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    if (showDefaultCategorySheet) {
        DefaultCategoryBottomSheet(
            config = config,
            categories = config.categories,
            selectedCategoryId = config.defaultCategoryId,
            onSelect = { catId, label ->
                repo.setDefaultCategory(catId)
                showDefaultCategorySheet = false
                onShowMessage(context.getString(R.string.controls_default_category_saved, label))
            },
            onDismiss = { showDefaultCategorySheet = false }
        )
    }

    if (showGlobalExemptCatsPicker) {
        ExemptCategoriesPickerDialog(
            title = stringResource(R.string.controls_global_exempt_categories_title),
            scopeBadge = stringResource(R.string.scope_all_devices),
            description = stringResource(R.string.controls_global_exempt_scope),
            categories = config.categories,
            initialSelectedIds = config.globalExemptCategoryIds,
            onSave = { selected ->
                repo.updateGlobalExemptions(selected, config.globalExemptPackages)
                showGlobalExemptCatsPicker = false
                onShowMessage(context.getString(R.string.exempt_picker_saved_snack))
            },
            onDismiss = { showGlobalExemptCatsPicker = false }
        )
    }

    if (showGlobalExemptAppsPicker) {
        ExemptAppsPickerDialog(
            title = stringResource(R.string.controls_global_exempt_apps_title),
            scopeBadge = stringResource(R.string.scope_all_devices),
            description = stringResource(R.string.controls_global_exempt_scope),
            repo = repo,
            snapshot = snapshot,
            initialSelectedPackages = config.globalExemptPackages,
            onSave = { selected ->
                repo.updateGlobalExemptions(config.globalExemptCategoryIds, selected)
                showGlobalExemptAppsPicker = false
                onShowMessage(context.getString(R.string.exempt_picker_saved_snack))
            },
            onDismiss = { showGlobalExemptAppsPicker = false }
        )
    }

    if (showDeviceExemptCatsPicker) {
        ExemptCategoriesPickerDialog(
            title = stringResource(R.string.controls_device_exempt_categories_title),
            scopeBadge = stringResource(R.string.scope_each_device),
            description = stringResource(R.string.controls_device_exempt_scope),
            categories = config.categories,
            initialSelectedIds = config.deviceExemptCategoryIds,
            onSave = { selected ->
                repo.updateDeviceDefaultExemptions(selected, config.deviceExemptPackages)
                showDeviceExemptCatsPicker = false
                onShowMessage(context.getString(R.string.exempt_picker_saved_snack))
            },
            onDismiss = { showDeviceExemptCatsPicker = false }
        )
    }

    if (showDeviceExemptAppsPicker) {
        ExemptAppsPickerDialog(
            title = stringResource(R.string.controls_device_exempt_apps_title),
            scopeBadge = stringResource(R.string.scope_each_device),
            description = stringResource(R.string.controls_device_exempt_scope),
            repo = repo,
            snapshot = snapshot,
            initialSelectedPackages = config.deviceExemptPackages,
            onSave = { selected ->
                repo.updateDeviceDefaultExemptions(config.deviceExemptCategoryIds, selected)
                showDeviceExemptAppsPicker = false
                onShowMessage(context.getString(R.string.exempt_picker_saved_snack))
            },
            onDismiss = { showDeviceExemptAppsPicker = false }
        )
    }

    if (showDowntimeExemptCatsPicker) {
        ExemptCategoriesPickerDialog(
            title = stringResource(R.string.controls_downtime_exempt_categories_title),
            scopeBadge = stringResource(R.string.scope_all_devices),
            description = stringResource(R.string.controls_downtime_exempt_scope),
            categories = config.categories,
            initialSelectedIds = config.downtime.exemptCategoryIds,
            onSave = { selected ->
                repo.updateDowntime(config.downtime.copy(exemptCategoryIds = selected))
                showDowntimeExemptCatsPicker = false
                onShowMessage(context.getString(R.string.exempt_picker_saved_snack))
            },
            onDismiss = { showDowntimeExemptCatsPicker = false }
        )
    }

    if (showDowntimeExemptAppsPicker) {
        ExemptAppsPickerDialog(
            title = stringResource(R.string.controls_downtime_exempt_apps_title),
            scopeBadge = stringResource(R.string.scope_all_devices),
            description = stringResource(R.string.controls_downtime_exempt_scope),
            repo = repo,
            snapshot = snapshot,
            initialSelectedPackages = config.downtime.exemptPackages,
            onSave = { selected ->
                repo.updateDowntime(config.downtime.copy(exemptPackages = selected))
                showDowntimeExemptAppsPicker = false
                onShowMessage(context.getString(R.string.exempt_picker_saved_snack))
            },
            onDismiss = { showDowntimeExemptAppsPicker = false }
        )
    }

    editingDeviceOverride?.let { (devId, devLabel) ->
        val dayKey = LocalStore.currentRomeDayKey()
        val dayOfWeek = LocalStore.currentRomeDayOfWeek()
        val hasOverride = config.deviceLimitOverrides.containsKey(devId)
        val overrideVal = config.deviceLimitOverrides[devId]
        val initialMode = when {
            !hasOverride -> DeviceLimitMode.Default
            overrideVal == null -> DeviceLimitMode.Unlimited
            else -> DeviceLimitMode.Minutes(overrideVal)
        }
        val initialCustomExemptions = config.deviceExemptionsByDevice[devId]
        DeviceLimitOverrideDialog(
            deviceId = devId,
            deviceLabel = devLabel,
            isThisDevice = devId == snapshot.deviceId,
            repo = repo,
            snapshot = snapshot,
            config = config,
            dayKey = dayKey,
            dayOfWeek = dayOfWeek,
            initialMode = initialMode,
            initialCustomExemptions = initialCustomExemptions,
            initialExemptFromGlobal = config.globalExemptDeviceIds.contains(devId),
            onSave = { mode, customExemptions, exGlobal ->
                requirePin {
                    repo.setDeviceOverride(devId, mode, customExemptions, exemptFromGlobal = exGlobal)
                    editingDeviceOverride = null
                    onShowMessage(context.getString(R.string.controls_device_limit_saved, devLabel))
                }
            },
            onDismiss = { editingDeviceOverride = null }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.controls_reset_confirm_title)) },
            text = { Text(stringResource(R.string.controls_reset_confirm_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        scope.launch {
                            val err = repo.resetTodayUsage()
                            onShowMessage(err ?: context.getString(R.string.controls_reset_done))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.common_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultCategoryBottomSheet(
    config: FamilyConfig,
    categories: List<CategoryRule>,
    selectedCategoryId: String?,
    onSelect: (categoryId: String?, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val noneLabel = stringResource(R.string.common_none)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = TempoTheme.extended.sheetContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(R.string.controls_default_category_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.controls_default_category_sheet_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            ListItem(
                modifier = Modifier.clickable { onSelect(null, noneLabel) },
                leadingContent = {
                    RadioButton(
                        selected = selectedCategoryId == null,
                        onClick = { onSelect(null, noneLabel) }
                    )
                },
                headlineContent = { Text(noneLabel) },
                supportingContent = { Text(stringResource(R.string.controls_default_category_none_desc)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
            categories.forEach { cat ->
                val selected = selectedCategoryId == cat.id
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                ListItem(
                    modifier = Modifier.clickable { onSelect(cat.id, "\"${cat.name}\"") },
                    leadingContent = {
                        RadioButton(
                            selected = selected,
                            onClick = { onSelect(cat.id, "\"${cat.name}\"") }
                        )
                    },
                    headlineContent = {
                        Text(
                            if (cat.enabled) cat.name
                            else "${cat.name} ${stringResource(R.string.common_disabled_paren)}"
                        )
                    },
                    supportingContent = {
                        Text(
                            if (!cat.enabled) stringResource(R.string.controls_default_category_cat_disabled)
                            else cat.dailyLimitMinutes?.let {
                                stringResource(R.string.controls_limit_per_day, LimitEngine.formatDuration(it * 60))
                            } ?: UiStrings.categoryUnlimitedSummary(context, UnlimitedCountingPolicy.resolveCategory(config, cat))
                        )
                    },
                    trailingContent = {
                        CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex, size = 36.dp)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun DeviceLimitOverrideDialog(
    deviceId: String,
    deviceLabel: String,
    isThisDevice: Boolean,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    config: FamilyConfig,
    dayKey: String,
    dayOfWeek: Int,
    initialMode: DeviceLimitMode,
    initialCustomExemptions: LimitExemptions?,
    initialExemptFromGlobal: Boolean,
    onSave: (DeviceLimitMode, LimitExemptions?, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ext = TempoTheme.extended
    val inherited = remember(config, deviceId, dayKey, dayOfWeek) {
        LimitEngine.resolveDeviceLimit(config, deviceId, DeviceLimitMode.Default, dayKey, dayOfWeek)
    }
    var useGeneral by remember { mutableStateOf(initialMode is DeviceLimitMode.Default) }
    var customLimitMinutes by remember {
        mutableStateOf<Int?>(
            when (initialMode) {
                is DeviceLimitMode.Unlimited -> null
                is DeviceLimitMode.Minutes -> LimitSliderPolicy.normalizeStoredLimit(initialMode.minutes)
                is DeviceLimitMode.Default -> LimitSliderPolicy.normalizeStoredLimit(
                    inherited.baseDeviceMinutes ?: config.deviceDailyLimitMinutes ?: config.globalDailyLimitMinutes ?: 90
                )
            }
        )
    }
    var exemptFromGlobal by remember { mutableStateOf(initialExemptFromGlobal) }
    var customExemptions by remember { mutableStateOf(initialCustomExemptions) }
    var showCatsPicker by remember { mutableStateOf(false) }
    var showAppsPicker by remember { mutableStateOf(false) }
    val activeExemptions = customExemptions ?: LimitExemptions(
        categoryIds = config.deviceExemptCategoryIds,
        packages = config.deviceExemptPackages
    )
    val deviceScopeBadge = if (isThisDevice) {
        stringResource(R.string.scope_this_device_only)
    } else {
        stringResource(R.string.scope_named_device_only, deviceLabel)
    }

    val selectedMode = if (useGeneral) {
        DeviceLimitMode.Default
    } else if (customLimitMinutes == null) {
        DeviceLimitMode.Unlimited
    } else {
        DeviceLimitMode.Minutes(customLimitMinutes!!)
    }
    val resolved = LimitEngine.resolveDeviceLimit(config, deviceId, selectedMode, dayKey, dayOfWeek)
    val inheritedBase = inherited.baseDeviceMinutes
    val inheritedGlobal = inherited.effectiveGlobalMinutes
    val followDescription = when (inherited.source) {
        DeviceLimitSource.GENERAL_DEVICE_PER_DAY ->
            if ((inheritedBase ?: 0) <= 0) {
                stringResource(R.string.controls_device_limit_follow_per_day, stringResource(R.string.limit_slider_blocked_value))
            } else {
                stringResource(
                    R.string.controls_device_limit_follow_per_day,
                    LimitEngine.formatDuration((inheritedBase ?: 0) * 60)
                )
            }
        DeviceLimitSource.GENERAL_DEVICE_DEFAULT ->
            if ((inheritedBase ?: 0) <= 0) {
                stringResource(R.string.controls_device_limit_follow_val, stringResource(R.string.limit_slider_blocked_value))
            } else {
                stringResource(
                    R.string.controls_device_limit_follow_val,
                    LimitEngine.formatDuration((inheritedBase ?: 0) * 60)
                )
            }
        DeviceLimitSource.GENERAL_GLOBAL_FALLBACK ->
            stringResource(
                R.string.controls_device_limit_follow_global,
                LimitEngine.formatDuration((inheritedGlobal ?: 0) * 60)
            )
        else -> stringResource(R.string.controls_device_limit_follow_unlim)
    }
    val effDeviceMin = resolved.effectiveDeviceMinutes
    val effGlobalMin = resolved.effectiveGlobalMinutes
    val effectiveValueText = when {
        effDeviceMin != null && effDeviceMin <= 0 -> stringResource(R.string.limit_slider_blocked_value)
        effDeviceMin != null -> stringResource(
            R.string.controls_device_limit_effective_value_per_day,
            LimitEngine.formatDuration(effDeviceMin * 60)
        )
        resolved.source == DeviceLimitSource.GENERAL_GLOBAL_FALLBACK && effGlobalMin != null ->
            stringResource(
                R.string.controls_device_limit_effective_global_only,
                LimitEngine.formatDuration(effGlobalMin * 60)
            )
        else -> UiStrings.deviceUnlimitedSummary(
            context,
            DeviceUnlimitedCountingState(isUnlimited = true, countsInGlobal = !exemptFromGlobal)
        )
    }
    val sourceText = when (resolved.source) {
        DeviceLimitSource.GENERAL_DEVICE_DEFAULT ->
            stringResource(R.string.controls_device_limit_source_general_default)
        DeviceLimitSource.GENERAL_DEVICE_PER_DAY ->
            stringResource(
                R.string.controls_device_limit_source_general_per_day,
                UiStrings.dayFullLabel(context, dayOfWeek)
            )
        DeviceLimitSource.GENERAL_GLOBAL_FALLBACK ->
            stringResource(R.string.controls_device_limit_source_global_fallback)
        DeviceLimitSource.GENERAL_UNLIMITED ->
            stringResource(R.string.controls_device_limit_source_general_unlimited)
        DeviceLimitSource.CUSTOM_DEVICE ->
            stringResource(R.string.controls_device_limit_source_custom)
        DeviceLimitSource.UNLIMITED_DEVICE ->
            stringResource(R.string.controls_device_limit_source_unlimited)
    }
    val customDescText = when {
        customLimitMinutes == null -> stringResource(R.string.controls_device_limit_opt_unlimited)
        customLimitMinutes!! <= 0 -> stringResource(R.string.limit_slider_blocked_value)
        else -> stringResource(
            R.string.controls_device_limit_custom_desc,
            LimitEngine.formatDuration(customLimitMinutes!! * 60)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        title = {
            DetailPageHeader(
                breadcrumb = stringResource(R.string.breadcrumb_controls_device, deviceLabel),
                title = stringResource(R.string.controls_device_limit_dialog_title, deviceLabel),
                subtitle = if (isThisDevice) {
                    stringResource(R.string.detail_subtitle_device_edit_this)
                } else {
                    stringResource(R.string.detail_subtitle_device_edit_other, deviceLabel)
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
                scopeBadge = deviceScopeBadge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ListItem(
                    modifier = Modifier.clickable { useGeneral = true },
                    leadingContent = { RadioButton(selected = useGeneral, onClick = { useGeneral = true }) },
                    headlineContent = { Text(stringResource(R.string.controls_device_limit_opt_general)) },
                    supportingContent = { Text(followDescription) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                ListItem(
                    modifier = Modifier.clickable { useGeneral = false },
                    leadingContent = { RadioButton(selected = !useGeneral, onClick = { useGeneral = false }) },
                    headlineContent = { Text(stringResource(R.string.controls_device_limit_opt_custom)) },
                    supportingContent = { Text(customDescText) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                if (!useGeneral) {
                    UnifiedLimitSlider(
                        limitMinutes = customLimitMinutes,
                        onLimitChange = { customLimitMinutes = it },
                        unlimitedLabel = stringResource(R.string.controls_device_limit_opt_unlimited)
                    )
                }
                if (resolved.effectiveDeviceMinutes == null || exemptFromGlobal) {
                    SurfaceCard(
                        containerColor = ext.cardNestedContainer,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                stringResource(R.string.unlimited_counting_header),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                stringResource(R.string.unlimited_counting_device_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val countsInGlobal = !exemptFromGlobal
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.unlimited_count_in_total_title),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        stringResource(
                                            if (countsInGlobal) R.string.unlimited_count_in_total_on
                                            else R.string.unlimited_count_in_total_off
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(
                                    checked = countsInGlobal,
                                    onCheckedChange = { checked -> exemptFromGlobal = !checked }
                                )
                            }
                        }
                    }
                }
                SurfaceCard(
                    containerColor = TempoTheme.extended.cardNestedContainer,
                    border = BorderStroke(1.dp, TempoTheme.extended.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            stringResource(R.string.controls_device_limit_effective_header),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            effectiveValueText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (effDeviceMin != null && effDeviceMin <= 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            sourceText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (resolved.extraDeviceMinutes > 0 && effDeviceMin != null) {
                            Text(
                                stringResource(
                                    R.string.controls_device_limit_extra_note,
                                    LimitEngine.formatDuration(resolved.extraDeviceMinutes * 60)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (effGlobalMin != null &&
                            resolved.source != DeviceLimitSource.GENERAL_GLOBAL_FALLBACK &&
                            (effDeviceMin == null || effGlobalMin < effDeviceMin)
                        ) {
                            Text(
                                stringResource(
                                    R.string.controls_device_limit_global_note,
                                    LimitEngine.formatDuration(effGlobalMin * 60)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.controls_device_modal_exempt_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (customExemptions != null) {
                                stringResource(R.string.controls_device_modal_exempt_custom, deviceLabel)
                            } else {
                                stringResource(R.string.controls_device_modal_exempt_inherited)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (customExemptions != null) {
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(
                            text = stringResource(R.string.controls_device_modal_exempt_custom_badge),
                            textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    }
                }
                ExemptionSelectorCard(
                    title = stringResource(R.string.controls_device_exempt_categories_title),
                    summaryText = formatCategoryNamesSummary(config, activeExemptions.categoryIds),
                    countBadge = formatExemptCategoriesCount(activeExemptions.categoryIds.size),
                    hasItems = activeExemptions.categoryIds.isNotEmpty(),
                    onClick = { showCatsPicker = true }
                )
                ExemptionSelectorCard(
                    title = stringResource(R.string.controls_device_exempt_apps_title),
                    summaryText = formatPackageNamesSummary(repo, activeExemptions.packages),
                    countBadge = formatExemptAppsCount(activeExemptions.packages.size),
                    hasItems = activeExemptions.packages.isNotEmpty(),
                    onClick = { showAppsPicker = true }
                )
                if (customExemptions != null) {
                    TextButton(
                        onClick = { customExemptions = null },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.controls_device_modal_exempt_reset))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedMode, customExemptions, exemptFromGlobal) }
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )

    if (showCatsPicker) {
        ExemptCategoriesPickerDialog(
            title = stringResource(R.string.controls_device_exempt_categories_title),
            scopeBadge = deviceScopeBadge,
            description = stringResource(R.string.controls_device_modal_exempt_custom, deviceLabel),
            categories = config.categories,
            initialSelectedIds = activeExemptions.categoryIds,
            onSave = { selected ->
                customExemptions = activeExemptions.copy(categoryIds = selected)
                showCatsPicker = false
            },
            onDismiss = { showCatsPicker = false }
        )
    }

    if (showAppsPicker) {
        ExemptAppsPickerDialog(
            title = stringResource(R.string.controls_device_exempt_apps_title),
            scopeBadge = deviceScopeBadge,
            description = stringResource(R.string.controls_device_modal_exempt_custom, deviceLabel),
            repo = repo,
            snapshot = snapshot,
            initialSelectedPackages = activeExemptions.packages,
            onSave = { selected ->
                customExemptions = activeExemptions.copy(packages = selected)
                showAppsPicker = false
            },
            onDismiss = { showAppsPicker = false }
        )
    }
}

@Composable
private fun TimeStepperBox(
    label: String,
    minutes: Int,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit
) {
    SurfaceCard(
        modifier = modifier,
        containerColor = TempoTheme.extended.cardNestedContainer,
        border = BorderStroke(1.dp, TempoTheme.extended.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                LimitEngine.formatMinutesOfDay(minutes),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { onChange((minutes - 30 + 1440) % 1440) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text(stringResource(R.string.common_minus_30_min)) }
                TextButton(
                    onClick = { onChange((minutes + 30) % 1440) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text(stringResource(R.string.common_plus_30_min)) }
            }
        }
    }
}

@Composable
private fun CategoryEditorDialog(
    initial: CategoryRule,
    isNew: Boolean,
    initialExemptFromGlobal: Boolean,
    initialExemptFromDevice: Boolean,
    onSave: (CategoryRule, Boolean, Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var colorHex by remember { mutableStateOf(initial.colorHex) }
    var icon by remember { mutableStateOf(initial.icon) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    var exemptFromGlobal by remember { mutableStateOf(initialExemptFromGlobal) }
    var exemptFromDevice by remember { mutableStateOf(initialExemptFromDevice) }
    var dailyLimit by remember { mutableStateOf<Int?>(LimitSliderPolicy.normalizeStoredLimit(initial.dailyLimitMinutes)) }
    var showPerDay by remember { mutableStateOf(initial.perDayLimits.isNotEmpty()) }
    var perDay by remember { mutableStateOf(initial.perDayLimits.mapValues { (_, v) -> LimitSliderPolicy.normalizeStoredLimit(v) }) }
    var confirmDelete by remember { mutableStateOf(false) }

    val fallbackCatName = stringResource(R.string.common_category)
    val displayName = name.trim().ifEmpty { fallbackCatName }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        title = {
            DetailPageHeader(
                breadcrumb = stringResource(R.string.breadcrumb_controls_category, displayName),
                title = stringResource(
                    if (isNew) R.string.controls_cat_editor_new
                    else R.string.controls_cat_editor_edit
                ),
                subtitle = if (isNew) {
                    stringResource(R.string.detail_subtitle_category_new)
                } else {
                    stringResource(R.string.detail_subtitle_category_edit, displayName)
                },
                icon = {
                    CategoryIconBadge(iconKey = icon, colorHex = colorHex, size = 56.dp)
                },
                scopeBadge = stringResource(R.string.scope_all_devices)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.controls_cat_name_label)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    stringResource(R.string.controls_cat_color),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    SeedDefaults.CATEGORY_COLORS.take(6).forEachIndexed { idx, hex ->
                        val selected = hex == colorHex
                        val cd = stringResource(R.string.common_category_color_cd, idx + 1)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { colorHex = hex }
                                .semantics { contentDescription = cd },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex))
                                    .border(
                                        if (selected) 2.5.dp else 0.dp,
                                        if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.common_selected),
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    stringResource(R.string.controls_cat_icon),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SeedDefaults.CATEGORY_ICONS.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            row.forEach { (key, _) ->
                                val selected = icon == key
                                val iconLabel = UiStrings.categoryIconLabel(context, key)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                        .clickable { icon = key }
                                        .semantics { contentDescription = iconLabel },
                                    contentAlignment = Alignment.Center
                                ) {
                                    CategoryGlyph(
                                        iconKey = key,
                                        tint = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.controls_cat_enabled), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                UnifiedLimitSlider(
                    limitMinutes = dailyLimit,
                    onLimitChange = { dailyLimit = it },
                    label = stringResource(R.string.controls_cat_daily_limit, "").trim().removeSuffix(":")
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (dailyLimit == null) {
                    val ext = TempoTheme.extended
                    SurfaceCard(
                        containerColor = ext.cardNestedContainer,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                stringResource(R.string.unlimited_counting_header),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                stringResource(R.string.unlimited_counting_category_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val countsInGlobal = !exemptFromGlobal
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.unlimited_count_in_total_title), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        stringResource(
                                            if (countsInGlobal) R.string.unlimited_count_in_total_on
                                            else R.string.unlimited_count_in_total_off
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(checked = countsInGlobal, onCheckedChange = { checked -> exemptFromGlobal = !checked })
                            }
                            val countsInDevice = !exemptFromDevice
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.unlimited_count_in_device_title), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        stringResource(
                                            if (countsInDevice) R.string.unlimited_count_in_device_on
                                            else R.string.unlimited_count_in_device_off
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(checked = countsInDevice, onCheckedChange = { checked -> exemptFromDevice = !checked })
                            }
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.controls_cat_exempt_header),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.controls_cat_exempt_global_title), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(R.string.controls_cat_exempt_global_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = exemptFromGlobal, onCheckedChange = { exemptFromGlobal = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.controls_cat_exempt_device_title), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(R.string.controls_cat_exempt_device_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = exemptFromDevice, onCheckedChange = { exemptFromDevice = it })
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showPerDay = !showPerDay },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.controls_per_day_toggle),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showPerDay) Icons.Rounded.KeyboardArrowUp
                        else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                if (showPerDay) {
                    (1..7).forEach { day ->
                        val hasOverride = perDay.containsKey(day)
                        val dayLimit = if (hasOverride) perDay[day] else dailyLimit
                        val dayLabelText = when {
                            dayLimit == null -> "24h · ∞"
                            dayLimit <= 0 -> stringResource(R.string.limit_slider_blocked_value)
                            else -> LimitEngine.formatDuration(dayLimit * 60)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            FilterChip(
                                selected = hasOverride,
                                onClick = {
                                    perDay = if (hasOverride) perDay - day else perDay + (day to dailyLimit)
                                },
                                label = { Text(UiStrings.dayFullLabel(context, day).take(3)) }
                            )
                            if (hasOverride) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = {
                                            perDay = perDay + (day to LimitSliderPolicy.stepDown(dayLimit))
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.common_minus_sign)) }
                                    Text(dayLabelText, style = MaterialTheme.typography.labelLarge)
                                    TextButton(
                                        onClick = {
                                            perDay = perDay + (day to LimitSliderPolicy.stepUp(dayLimit))
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.common_plus_sign)) }
                                }
                            } else {
                                Text(
                                    stringResource(R.string.common_default),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (onDelete != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (!confirmDelete) {
                        TextButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.controls_cat_delete_btn))
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onDelete,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) { Text(stringResource(R.string.common_confirm)) }
                            TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim().ifEmpty { fallbackCatName },
                            colorHex = colorHex,
                            icon = icon,
                            enabled = enabled,
                            dailyLimitMinutes = dailyLimit,
                            perDayLimits = perDay
                        ),
                        exemptFromGlobal,
                        exemptFromDevice
                    )
                }
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
private fun ProfileEditorDialog(
    isSelfMode: Boolean,
    initialName: String,
    initialColor: String,
    initialWarningMinutes: Int,
    onSave: (String, String, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var colorHex by remember { mutableStateOf(initialColor) }
    var warningMin by remember { mutableIntStateOf(initialWarningMinutes) }
    val fallbackName = stringResource(
        if (isSelfMode) R.string.common_profile_default_self
        else R.string.common_profile_default_minor
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
        title = {
            Text(
                stringResource(
                    if (isSelfMode) R.string.controls_profile_dialog_self
                    else R.string.controls_profile_dialog_minor
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.controls_profile_name_label)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.onb_avatar_color),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    SeedDefaults.CATEGORY_COLORS.take(6).forEachIndexed { idx, hex ->
                        val selected = hex == colorHex
                        val cd = stringResource(R.string.common_avatar_color_cd, idx + 1)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { colorHex = hex }
                                .semantics { contentDescription = cd },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(hex))
                                    .border(
                                        if (selected) 2.5.dp else 0.dp,
                                        if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.common_selected),
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.controls_warning_slider, warningMin),
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = warningMin.toFloat().coerceIn(2f, 30f),
                    onValueChange = { warningMin = it.toInt().coerceIn(2, 30) },
                    valueRange = 2f..30f
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim().ifEmpty { fallbackName }, colorHex, warningMin) }
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
private fun ExemptionSelectorCard(
    title: String,
    summaryText: String,
    countBadge: String,
    hasItems: Boolean,
    onClick: () -> Unit
) {
    SurfaceCard(
        modifier = Modifier.clickable(onClick = onClick),
        containerColor = TempoTheme.extended.cardNestedContainer,
        border = BorderStroke(1.dp, TempoTheme.extended.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StatusBadge(
                text = countBadge,
                textColor = if (hasItems) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                backgroundColor = if (hasItems) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun formatCategoryNamesSummary(config: FamilyConfig, selectedIds: Set<String>): String {
    if (selectedIds.isEmpty()) return stringResource(R.string.exempt_picker_none_selected)
    val names = config.categories.filter { it.id in selectedIds }.map { it.name }
    return if (names.isEmpty()) stringResource(R.string.exempt_picker_none_selected) else names.joinToString(", ")
}

@Composable
private fun formatPackageNamesSummary(repo: AppRepository, selectedPackages: Set<String>): String {
    if (selectedPackages.isEmpty()) return stringResource(R.string.exempt_picker_none_selected)
    val labels = remember(selectedPackages) {
        selectedPackages.sorted().take(3).map { repo.getAppLabel(it) }
    }
    return if (selectedPackages.size > 3) {
        labels.joinToString(", ") + "…"
    } else {
        labels.joinToString(", ")
    }
}

@Composable
private fun formatExemptCategoriesCount(count: Int): String =
    if (count == 0) stringResource(R.string.exempt_picker_none_selected)
    else pluralStringResource(R.plurals.exempt_categories_count, count, count)

@Composable
private fun formatExemptAppsCount(count: Int): String =
    if (count == 0) stringResource(R.string.exempt_picker_none_selected)
    else pluralStringResource(R.plurals.exempt_apps_count, count, count)

@Composable
private fun formatExemptionsShortSummary(exemptions: LimitExemptions): String {
    val parts = buildList {
        if (exemptions.categoryIds.isNotEmpty()) {
            add(pluralStringResource(R.plurals.exempt_categories_count, exemptions.categoryIds.size, exemptions.categoryIds.size))
        }
        if (exemptions.packages.isNotEmpty()) {
            add(pluralStringResource(R.plurals.exempt_apps_count, exemptions.packages.size, exemptions.packages.size))
        }
    }
    return if (parts.isEmpty()) stringResource(R.string.exempt_picker_none_selected) else parts.joinToString(" · ")
}

@Composable
private fun ExemptCategoriesPickerDialog(
    title: String,
    scopeBadge: String,
    description: String,
    categories: List<CategoryRule>,
    initialSelectedIds: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(initialSelectedIds) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                StatusBadge(
                    text = scopeBadge,
                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (categories.isEmpty()) {
                    Text(
                        stringResource(R.string.exempt_picker_categories_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    categories.forEach { cat ->
                        val checked = selected.contains(cat.id)
                        ListItem(
                            modifier = Modifier.clickable {
                                selected = if (checked) selected - cat.id else selected + cat.id
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { next ->
                                        selected = if (next) selected + cat.id else selected - cat.id
                                    }
                                )
                            },
                            headlineContent = { Text(cat.name) },
                            trailingContent = {
                                CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex, size = 34.dp)
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selected) }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
private fun ExemptAppsPickerDialog(
    title: String,
    scopeBadge: String,
    description: String,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    initialSelectedPackages: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val config = snapshot.config
    val ext = TempoTheme.extended
    val isParentMode = snapshot.deviceRole == DeviceRole.PARENT
    var selected by remember { mutableStateOf(initialSelectedPackages) }
    var search by remember { mutableStateOf("") }
    var loadedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    LaunchedEffect(isParentMode, config, initialSelectedPackages) {
        val installed = if (isParentMode) emptyList() else repo.loadLaunchableApps()
        val installedSet = installed.map { it.packageName }.toSet()
        val extraPkgs = (
            config.categories.flatMap { it.packages } +
                config.appOverrides.keys +
                config.exemptPackages +
                config.globalExemptPackages +
                config.deviceExemptPackages +
                config.categoryExemptPackages +
                config.deviceExemptionsByDevice.values.flatMap { it.packages } +
                config.downtime.exemptPackages +
                initialSelectedPackages +
                snapshot.remoteTotals?.byPackageSeconds?.keys.orEmpty() +
                snapshot.cachedStatsReport?.byPackage?.keys.orEmpty()
            ).distinct().filterNot { it in installedSet }
        val extras = extraPkgs.map { pkg ->
            InstalledAppItem(packageName = pkg, label = repo.getAppLabel(pkg), installed = false)
        }
        loadedApps = (installed + extras).sortedWith(
            compareByDescending<InstalledAppItem> { it.packageName in initialSelectedPackages || it.packageName in config.exemptPackages }
                .thenBy { it.label.lowercase() }
        )
    }

    val filtered = remember(loadedApps, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) loadedApps
        else loadedApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                StatusBadge(
                    text = scopeBadge,
                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.exempt_picker_always_free_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.success
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.apps_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = if (search.isNotEmpty()) {
                        {
                            TextButton(onClick = { search = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.apps_clear_search_cd))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (filtered.isEmpty()) {
                        Text(
                            stringResource(R.string.exempt_picker_apps_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        filtered.forEach { app ->
                            val alwaysFree = config.exemptPackages.contains(app.packageName)
                            val checked = alwaysFree || selected.contains(app.packageName)
                            val icon = remember(app.packageName) { repo.getAppIconBitmap(app.packageName) }
                            ListItem(
                                modifier = Modifier.clickable(enabled = !alwaysFree) {
                                    selected = if (selected.contains(app.packageName)) {
                                        selected - app.packageName
                                    } else {
                                        selected + app.packageName
                                    }
                                },
                                leadingContent = {
                                    Checkbox(
                                        checked = checked,
                                        enabled = !alwaysFree,
                                        onCheckedChange = if (!alwaysFree) {
                                            { next ->
                                                selected = if (next) selected + app.packageName else selected - app.packageName
                                            }
                                        } else null
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        app.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                supportingContent = {
                                    if (alwaysFree) {
                                        StatusBadge(
                                            text = stringResource(R.string.exempt_picker_always_free_badge),
                                            textColor = ext.onSuccessContainer,
                                            backgroundColor = ext.successContainer
                                        )
                                    } else {
                                        Text(
                                            app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                trailingContent = {
                                    AppIconImage(bitmap = icon, label = app.label, size = 32.dp)
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selected) }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

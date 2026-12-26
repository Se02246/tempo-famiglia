package it.mereu.tempofamiglia.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.InstalledAppItem
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.CategoryAssignmentSource
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.LimitSliderPolicy
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.UnlimitedCountingPolicy
import it.mereu.tempofamiglia.domain.UsageProgressPolicy
import it.mereu.tempofamiglia.domain.UsageProgressStatus
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.DetailPageHeader
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.components.UnifiedLimitSlider
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import androidx.compose.foundation.BorderStroke

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    requirePin: (() -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val config = snapshot.config
    val ext = TempoTheme.extended
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0 = all, 1 = categorized, 2 = app limit
    var selectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var showAddManual by remember { mutableStateOf(false) }

    val isParentMode = snapshot.deviceRole == DeviceRole.PARENT
    LaunchedEffect(isParentMode) {
        installedApps = if (isParentMode) emptyList() else repo.loadLaunchableApps()
    }

    val sortedInstalled = remember(installedApps, config, isParentMode) {
        if (isParentMode) {
            emptyList()
        } else {
            installedApps.sortedWith(
                compareByDescending<InstalledAppItem> {
                    LimitEngine.findCategoryForPackage(config, it.packageName) != null ||
                        config.appOverrides.containsKey(it.packageName) ||
                        config.exemptPackages.contains(it.packageName)
                }.thenBy { it.label.lowercase() }
            )
        }
    }

    val uninstalledApps = remember(installedApps, config, isParentMode) {
        if (isParentMode) {
            emptyList()
        } else {
            val installedSet = installedApps.map { it.packageName }.toSet()
            SeedDefaults.uninstalledConfiguredPackages(config, installedSet)
                .map { pkg -> InstalledAppItem(packageName = pkg, label = repo.getAppLabel(pkg), installed = false) }
                .sortedBy { it.label.lowercase() }
        }
    }

    val parentApps = remember(config, isParentMode, snapshot.remoteTotals, snapshot.cachedStatsReport) {
        if (!isParentMode) {
            emptyList()
        } else {
            val remotePkgs = (
                snapshot.remoteTotals?.byPackageSeconds?.keys.orEmpty() +
                    snapshot.cachedStatsReport?.byPackage?.keys.orEmpty()
                )
            val allPkgs = (
                config.categories.flatMap { it.packages } +
                    config.appOverrides.keys +
                    config.exemptPackages +
                    config.globalExemptPackages +
                    config.deviceExemptPackages +
                    config.categoryExemptPackages +
                    config.downtime.exemptPackages +
                    remotePkgs
                ).distinct()
            allPkgs
                .map { pkg -> InstalledAppItem(packageName = pkg, label = repo.getAppLabel(pkg), installed = false) }
                .sortedWith(
                    compareByDescending<InstalledAppItem> {
                        LimitEngine.findCategoryForPackage(config, it.packageName) != null ||
                            config.appOverrides.containsKey(it.packageName) ||
                            config.exemptPackages.contains(it.packageName)
                    }.thenBy { it.label.lowercase() }
                )
        }
    }

    val suggestedSeedApps = remember(installedApps, config, snapshot.dismissedSeedPackages, isParentMode) {
        if (isParentMode) {
            emptyList()
        } else {
            installedApps.mapNotNull { app ->
                SeedDefaults.suggestedSeedCategory(config, app.packageName, snapshot.dismissedSeedPackages)
                    ?.let { app to it }
            }.sortedBy { it.first.label.lowercase() }
        }
    }

    fun matchesFilterAndSearch(item: InstalledAppItem): Boolean {
        val q = search.trim().lowercase()
        val cat = LimitEngine.findCategoryForPackage(config, item.packageName)
        val hasOverride = config.appOverrides.containsKey(item.packageName)
        val matchesFilter = when (filterMode) {
            1 -> cat != null
            2 -> hasOverride
            else -> true
        }
        val matchesSearch = q.isEmpty() ||
            item.label.lowercase().contains(q) ||
            item.packageName.lowercase().contains(q)
        return matchesFilter && matchesSearch
    }

    val filteredInstalled = remember(sortedInstalled, search, filterMode, config) {
        sortedInstalled.filter(::matchesFilterAndSearch)
    }
    val filteredUninstalled = remember(uninstalledApps, search, filterMode, config) {
        uninstalledApps.filter(::matchesFilterAndSearch)
    }
    val filteredParent = remember(parentApps, search, filterMode, config) {
        parentApps.filter(::matchesFilterAndSearch)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.apps_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(
                                if (isParentMode) R.string.apps_subtitle_parent
                                else R.string.apps_subtitle_controlled
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { requirePin { showAddManual = true } },
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .heightIn(min = 40.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.apps_add_package_btn))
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
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(stringResource(R.string.apps_search_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.apps_search_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.apps_clear_search_cd)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ext.inputContainer,
                    unfocusedContainerColor = ext.inputContainer,
                    unfocusedBorderColor = ext.cardBorder,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filters = listOf(
                    0 to stringResource(R.string.apps_filter_all),
                    1 to stringResource(R.string.apps_filter_assigned),
                    2 to stringResource(R.string.apps_filter_override)
                )
                filters.forEach { (mode, label) ->
                    val selected = filterMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { filterMode = mode },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ext.cardContainer
                        ),
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else null,
                        label = { Text(label) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isParentMode && search.isBlank() && filterMode == 0 && suggestedSeedApps.isNotEmpty()) {
                    item(key = "seed_suggestions") {
                        SurfaceCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    stringResource(R.string.apps_suggested_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    stringResource(R.string.apps_suggested_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                suggestedSeedApps.forEachIndexed { idx, (app, cat) ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    }
                                    val icon = remember(app.packageName) { repo.getAppIconBitmap(app.packageName) }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AppIconImage(bitmap = icon, label = app.label, size = 32.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                app.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "→ ${cat.name}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                requirePin {
                                                    repo.setAppAssignment(app.packageName, AppAssignmentMode.Category(cat.id))
                                                    onShowMessage(
                                                        context.getString(
                                                            R.string.apps_suggested_assigned_snack,
                                                            app.label,
                                                            cat.name
                                                        )
                                                    )
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.heightIn(min = 36.dp)
                                        ) {
                                            Text(stringResource(R.string.apps_suggested_assign_btn))
                                        }
                                        IconButton(
                                            onClick = {
                                                requirePin { repo.dismissSeedSuggestion(app.packageName) }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.apps_suggested_dismiss_cd),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isParentMode) {
                    if (filteredInstalled.isEmpty() && filteredUninstalled.isEmpty()) {
                        item {
                            SurfaceCard {
                                Text(
                                    stringResource(R.string.apps_empty),
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredInstalled, key = { it.packageName }) { app ->
                            AppRowCard(
                                app = app,
                                config = config,
                                summary = summary,
                                repo = repo,
                                isUninstalledHere = false,
                                onClick = { requirePin { selectedApp = app } },
                                onQuickRemove = {
                                    requirePin {
                                        repo.removeAppAssignment(app.packageName)
                                        onShowMessage(
                                            context.getString(R.string.apps_removed_assignment_snack, app.label)
                                        )
                                    }
                                }
                            )
                        }
                        if (filteredUninstalled.isNotEmpty()) {
                            item(key = "uninstalled_header") {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    SectionHeader(title = stringResource(R.string.apps_uninstalled_section_title))
                                    Text(
                                        stringResource(R.string.apps_uninstalled_section_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(filteredUninstalled, key = { "uninstalled:${it.packageName}" }) { app ->
                                AppRowCard(
                                    app = app,
                                    config = config,
                                    summary = summary,
                                    repo = repo,
                                    isUninstalledHere = true,
                                    onClick = { requirePin { selectedApp = app } },
                                    onQuickRemove = {
                                        requirePin {
                                            repo.removeAppAssignment(app.packageName)
                                            onShowMessage(
                                                context.getString(R.string.apps_deleted_package_snack, app.label)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    if (filteredParent.isEmpty()) {
                        item {
                            SurfaceCard {
                                Text(
                                    stringResource(R.string.apps_empty),
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredParent, key = { it.packageName }) { app ->
                            AppRowCard(
                                app = app,
                                config = config,
                                summary = summary,
                                repo = repo,
                                isUninstalledHere = false,
                                onClick = { requirePin { selectedApp = app } },
                                onQuickRemove = {
                                    requirePin {
                                        repo.removeAppAssignment(app.packageName)
                                        onShowMessage(
                                            context.getString(R.string.apps_removed_assignment_snack, app.label)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    selectedApp?.let { app ->
        val explicitCatId = config.categories.firstOrNull { it.packages.contains(app.packageName) }?.id
        val initialMode = when {
            explicitCatId != null -> AppAssignmentMode.Category(explicitCatId)
            config.exemptPackages.contains(app.packageName) -> AppAssignmentMode.Exempt
            else -> AppAssignmentMode.Default
        }
        val defaultCat = config.defaultCategoryId?.let { id -> config.categories.firstOrNull { it.id == id } }
        val currentOverride = config.appOverrides[app.packageName]
        val isExplicitlyConfigured = SeedDefaults.isExplicitlyConfiguredPackage(config, app.packageName)
        val isUninstalledManual = !isParentMode && !app.installed
        AppAssignmentBottomSheet(
            app = app,
            repo = repo,
            categories = config.categories,
            defaultCategory = defaultCat,
            globalExemptCategoryIds = config.globalExemptCategoryIds,
            deviceExemptCategoryIds = config.deviceExemptCategoryIds,
            downtimeExemptCategoryIds = config.downtime.exemptCategoryIds,
            initialMode = initialMode,
            initialOverrideMinutes = currentOverride,
            initialExemptFromGlobal = config.globalExemptPackages.contains(app.packageName),
            initialExemptFromDevice = config.deviceExemptPackages.contains(app.packageName),
            initialExemptFromCategory = config.categoryExemptPackages.contains(app.packageName),
            initialDowntimeExempt = config.downtime.exemptPackages.contains(app.packageName),
            isExplicitlyConfigured = isExplicitlyConfigured,
            isUninstalledManual = isUninstalledManual,
            onSave = { mode, overrideMin, exGlobal, exDevice, exCategory, nightExempt ->
                requirePin {
                    repo.updateAppSettings(
                        packageName = app.packageName,
                        mode = mode,
                        overrideMinutes = overrideMin,
                        exemptFromDowntime = nightExempt,
                        exemptFromGlobal = exGlobal,
                        exemptFromDevice = exDevice,
                        exemptFromCategory = exCategory
                    )
                    selectedApp = null
                    onShowMessage(context.getString(R.string.apps_saved_snack, app.label))
                }
            },
            onRemove = {
                repo.removeAppAssignment(app.packageName)
                selectedApp = null
                onShowMessage(
                    context.getString(
                        if (isUninstalledManual) R.string.apps_deleted_package_snack
                        else R.string.apps_removed_assignment_snack,
                        app.label
                    )
                )
            },
            onDismiss = { selectedApp = null }
        )
    }

    if (showAddManual) {
        var manualPkg by remember { mutableStateOf("") }
        var manualMode by remember {
            mutableStateOf<AppAssignmentMode>(
                config.categories.firstOrNull()?.let { AppAssignmentMode.Category(it.id) }
                    ?: AppAssignmentMode.Exempt
            )
        }
        val defaultCat = config.defaultCategoryId?.let { id -> config.categories.firstOrNull { it.id == id } }
        val defaultLabel = defaultCat?.name ?: stringResource(R.string.common_none)
        AlertDialog(
            onDismissRequest = { showAddManual = false },
            containerColor = TempoTheme.extended.dialogContainer,
            title = { Text(stringResource(R.string.apps_manual_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.apps_manual_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = manualPkg,
                        onValueChange = { manualPkg = it.trim() },
                        label = { Text(stringResource(R.string.apps_manual_label)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ListItem(
                        modifier = Modifier.clickable { manualMode = AppAssignmentMode.Default },
                        leadingContent = {
                            RadioButton(
                                selected = manualMode is AppAssignmentMode.Default,
                                onClick = { manualMode = AppAssignmentMode.Default }
                            )
                        },
                        headlineContent = { Text(stringResource(R.string.apps_manual_default, defaultLabel)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    ListItem(
                        modifier = Modifier.clickable { manualMode = AppAssignmentMode.Exempt },
                        leadingContent = {
                            RadioButton(
                                selected = manualMode is AppAssignmentMode.Exempt,
                                onClick = { manualMode = AppAssignmentMode.Exempt }
                            )
                        },
                        headlineContent = { Text(stringResource(R.string.apps_manual_exempt)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    config.categories.forEach { cat ->
                        val catMode = AppAssignmentMode.Category(cat.id)
                        ListItem(
                            modifier = Modifier.clickable { manualMode = catMode },
                            leadingContent = {
                                RadioButton(
                                    selected = manualMode == catMode,
                                    onClick = { manualMode = catMode }
                                )
                            },
                            headlineContent = { Text(cat.name) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (manualPkg.isNotBlank()) {
                            repo.setAppAssignment(manualPkg, manualMode)
                            onShowMessage(context.getString(R.string.apps_manual_added, manualPkg))
                        }
                        showAddManual = false
                    }
                ) { Text(stringResource(R.string.common_add)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddManual = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@Composable
private fun AppRowCard(
    app: InstalledAppItem,
    config: FamilyConfig,
    summary: DailySummary,
    repo: AppRepository,
    isUninstalledHere: Boolean,
    onClick: () -> Unit,
    onQuickRemove: () -> Unit
) {
    val context = LocalContext.current
    val ext = TempoTheme.extended
    val resolved = LimitEngine.resolveCategoryStatus(config, app.packageName)
    val overrideMin = config.appOverrides[app.packageName]
    val unlimitedState = UnlimitedCountingPolicy.resolveApp(config, app.packageName)
    val isExplicitlyConfigured = SeedDefaults.isExplicitlyConfiguredPackage(config, app.packageName)
    val icon = remember(app.packageName) { repo.getAppIconBitmap(app.packageName) }

    SurfaceCard(
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        ListItem(
            leadingContent = {
                AppIconImage(bitmap = icon, label = app.label, size = 40.dp)
            },
            headlineContent = {
                Text(
                    app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            supportingContent = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (overrideMin == null) {
                        val hasExemption = !unlimitedState.countsInGlobal ||
                            !unlimitedState.countsInDevice ||
                            (unlimitedState.assignedCategory != null && !unlimitedState.countsInCategory)
                        Text(
                            text = UiStrings.appUnlimitedSummary(context, unlimitedState),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasExemption) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        when (resolved.source) {
                            CategoryAssignmentSource.EXPLICIT -> {
                                val cat = resolved.category!!
                                val col = parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                                val label = if (cat.enabled) cat.name
                                else "${cat.name} ${stringResource(R.string.common_disabled_short)}"
                                StatusBadge(
                                    text = label,
                                    textColor = if (cat.enabled) col
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    backgroundColor = if (cat.enabled) harmonizedCategoryContainer(col, ext.isDark)
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                            CategoryAssignmentSource.DEFAULT -> {
                                val cat = resolved.category!!
                                val col = parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                                StatusBadge(
                                    text = "${cat.name} ${stringResource(R.string.common_default_short)}",
                                    textColor = col,
                                    backgroundColor = harmonizedCategoryContainer(col, ext.isDark)
                                )
                            }
                            CategoryAssignmentSource.DEFAULT_DISABLED -> {
                                val cat = resolved.category!!
                                StatusBadge(
                                    text = "${cat.name} ${stringResource(R.string.common_disabled_short)}",
                                    textColor = ext.onWarningContainer,
                                    backgroundColor = ext.warningContainer
                                )
                            }
                            CategoryAssignmentSource.EXEMPT -> {
                                StatusBadge(
                                    text = stringResource(R.string.apps_status_free),
                                    textColor = ext.onSuccessContainer,
                                    backgroundColor = ext.successContainer
                                )
                            }
                            CategoryAssignmentSource.NONE -> {
                                StatusBadge(
                                    text = stringResource(R.string.common_none),
                                    textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            }
                        }
                        if (overrideMin != null) {
                            if (overrideMin <= 0) {
                                StatusBadge(
                                    text = stringResource(R.string.controls_blocked_badge),
                                    textColor = MaterialTheme.colorScheme.onErrorContainer,
                                    backgroundColor = MaterialTheme.colorScheme.errorContainer
                                )
                            } else {
                                StatusBadge(
                                    text = stringResource(
                                        R.string.apps_override_badge,
                                        LimitEngine.formatDuration(overrideMin * 60)
                                    ),
                                    textColor = ext.onWarningContainer,
                                    backgroundColor = ext.warningContainer
                                )
                            }
                        }
                        if (resolved.source != CategoryAssignmentSource.EXEMPT) {
                            val exGlobal = config.globalExemptPackages.contains(app.packageName)
                            val exDevice = config.deviceExemptPackages.contains(app.packageName)
                            val assignedCategory = resolved.category?.takeIf {
                                resolved.source == CategoryAssignmentSource.EXPLICIT ||
                                    resolved.source == CategoryAssignmentSource.DEFAULT
                            }
                            val exCategory = assignedCategory != null && config.categoryExemptPackages.contains(app.packageName)
                            val exNightDirect = config.downtime.exemptPackages.contains(app.packageName)
                            val exNightCat = assignedCategory != null &&
                                config.downtime.exemptCategoryIds.contains(assignedCategory.id)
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
                            if (exCategory) {
                                StatusBadge(
                                    text = stringResource(R.string.apps_badge_exempt_category),
                                    textColor = ext.onSuccessContainer,
                                    backgroundColor = ext.successContainer
                                )
                            }
                            if (exNightDirect || exNightCat) {
                                StatusBadge(
                                    text = stringResource(R.string.apps_badge_exempt_night),
                                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                        }
                    }
                    if (isExplicitlyConfigured) {
                        IconButton(onClick = onQuickRemove) {
                            Icon(
                                imageVector = if (isUninstalledHere) Icons.Rounded.Delete else Icons.Rounded.Close,
                                contentDescription = stringResource(
                                    if (isUninstalledHere) R.string.apps_delete_package_cd
                                    else R.string.apps_remove_assignment_cd
                                ),
                                tint = if (isUninstalledHere) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
        if (overrideMin != null) {
            val usedSec = summary.byPackage[app.packageName]?.usedSeconds ?: 0
            val appProgress = UsageProgressPolicy.compute(
                usedSeconds = usedSec,
                limitSeconds = overrideMin * 60,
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppAssignmentBottomSheet(
    app: InstalledAppItem,
    repo: AppRepository,
    categories: List<CategoryRule>,
    defaultCategory: CategoryRule?,
    globalExemptCategoryIds: Set<String>,
    deviceExemptCategoryIds: Set<String>,
    downtimeExemptCategoryIds: Set<String>,
    initialMode: AppAssignmentMode,
    initialOverrideMinutes: Int?,
    initialExemptFromGlobal: Boolean,
    initialExemptFromDevice: Boolean,
    initialExemptFromCategory: Boolean,
    initialDowntimeExempt: Boolean,
    isExplicitlyConfigured: Boolean,
    isUninstalledManual: Boolean,
    onSave: (AppAssignmentMode, Int?, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var chosenMode by remember { mutableStateOf(initialMode) }
    var overrideMinutes by remember { mutableStateOf<Int?>(LimitSliderPolicy.normalizeStoredLimit(initialOverrideMinutes)) }
    var exemptFromGlobal by remember { mutableStateOf(initialExemptFromGlobal) }
    var exemptFromDevice by remember { mutableStateOf(initialExemptFromDevice) }
    var exemptFromCategory by remember { mutableStateOf(initialExemptFromCategory) }
    var nightExempt by remember { mutableStateOf(initialDowntimeExempt) }
    val appIcon = remember(app.packageName) { repo.getAppIconBitmap(app.packageName) }
    val ext = TempoTheme.extended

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
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DetailPageHeader(
                breadcrumb = stringResource(R.string.breadcrumb_apps, app.label),
                title = app.label,
                subtitle = stringResource(R.string.detail_subtitle_app_edit),
                icon = { AppIconImage(bitmap = appIcon, label = app.label, size = 56.dp) },
                scopeBadge = stringResource(R.string.scope_all_devices),
                extraContent = {
                    Text(
                        app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                stringResource(R.string.apps_sheet_category_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            val defaultSubtitle = when {
                defaultCategory == null -> stringResource(R.string.apps_sheet_follows_none)
                !defaultCategory.enabled -> stringResource(R.string.apps_sheet_follows_disabled, defaultCategory.name)
                else -> stringResource(R.string.apps_sheet_follows, defaultCategory.name)
            }
            Column {
                ListItem(
                    modifier = Modifier.clickable { chosenMode = AppAssignmentMode.Default },
                    leadingContent = {
                        RadioButton(
                            selected = chosenMode is AppAssignmentMode.Default,
                            onClick = { chosenMode = AppAssignmentMode.Default }
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.apps_sheet_default_title)) },
                    supportingContent = { Text(defaultSubtitle) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                ListItem(
                    modifier = Modifier.clickable { chosenMode = AppAssignmentMode.Exempt },
                    leadingContent = {
                        RadioButton(
                            selected = chosenMode is AppAssignmentMode.Exempt,
                            onClick = { chosenMode = AppAssignmentMode.Exempt }
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.apps_manual_exempt)) },
                    supportingContent = { Text(stringResource(R.string.apps_sheet_exempt_desc)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                categories.forEach { cat ->
                    val mode = AppAssignmentMode.Category(cat.id)
                    ListItem(
                        modifier = Modifier.clickable { chosenMode = mode },
                        leadingContent = {
                            RadioButton(
                                selected = chosenMode == mode,
                                onClick = { chosenMode = mode }
                            )
                        },
                        headlineContent = {
                            Text(
                                if (cat.enabled) cat.name
                                else "${cat.name} ${stringResource(R.string.common_disabled_paren)}"
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.apps_sheet_override_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.apps_sheet_override_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            UnifiedLimitSlider(
                limitMinutes = overrideMinutes,
                onLimitChange = { overrideMinutes = it },
                unlimitedLabel = stringResource(R.string.limit_slider_app_unlimited)
            )

            val effectiveCategory = when (val m = chosenMode) {
                is AppAssignmentMode.Category -> categories.firstOrNull { it.id == m.categoryId }
                is AppAssignmentMode.Default -> defaultCategory?.takeIf { it.enabled }
                is AppAssignmentMode.Exempt -> null
            }
            val isAlwaysFree = chosenMode is AppAssignmentMode.Exempt
            val globalExemptViaCat = !isAlwaysFree && effectiveCategory != null &&
                globalExemptCategoryIds.contains(effectiveCategory.id)
            val deviceExemptViaCat = !isAlwaysFree && effectiveCategory != null &&
                deviceExemptCategoryIds.contains(effectiveCategory.id)

            if (overrideMinutes == null) {
                SurfaceCard(
                    containerColor = ext.cardNestedContainer,
                    border = BorderStroke(1.dp, ext.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            stringResource(R.string.unlimited_counting_header),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            stringResource(
                                if (isAlwaysFree) R.string.unlimited_count_always_free_note
                                else R.string.unlimited_counting_app_desc
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val countTotalChecked = !isAlwaysFree && !globalExemptViaCat && !exemptFromGlobal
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
                                    when {
                                        isAlwaysFree -> stringResource(R.string.unlimited_count_in_total_off)
                                        globalExemptViaCat -> stringResource(
                                            R.string.unlimited_count_exempt_via_category,
                                            effectiveCategory!!.name
                                        )
                                        countTotalChecked -> stringResource(R.string.unlimited_count_in_total_on)
                                        else -> stringResource(R.string.unlimited_count_in_total_off)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = countTotalChecked,
                                enabled = !isAlwaysFree && !globalExemptViaCat,
                                onCheckedChange = { checked -> exemptFromGlobal = !checked }
                            )
                        }
                        val countDeviceChecked = !isAlwaysFree && !deviceExemptViaCat && !exemptFromDevice
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.unlimited_count_in_device_title),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    when {
                                        isAlwaysFree -> stringResource(R.string.unlimited_count_in_device_off)
                                        deviceExemptViaCat -> stringResource(
                                            R.string.unlimited_count_exempt_via_category,
                                            effectiveCategory!!.name
                                        )
                                        countDeviceChecked -> stringResource(R.string.unlimited_count_in_device_on)
                                        else -> stringResource(R.string.unlimited_count_in_device_off)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = countDeviceChecked,
                                enabled = !isAlwaysFree && !deviceExemptViaCat,
                                onCheckedChange = { checked -> exemptFromDevice = !checked }
                            )
                        }
                        if (effectiveCategory != null) {
                            val countCatChecked = !isAlwaysFree && !exemptFromCategory
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        stringResource(
                                            R.string.unlimited_count_in_category_title,
                                            effectiveCategory.name
                                        ),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        stringResource(
                                            if (countCatChecked) R.string.unlimited_count_in_category_on
                                            else R.string.unlimited_count_in_category_off,
                                            effectiveCategory.name
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(
                                    checked = countCatChecked,
                                    enabled = !isAlwaysFree,
                                    onCheckedChange = { checked -> exemptFromCategory = !checked }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val exemptViaCategory = !isAlwaysFree && effectiveCategory != null &&
                downtimeExemptCategoryIds.contains(effectiveCategory.id)
            Text(
                stringResource(R.string.apps_sheet_night_exempt_header),
                style = MaterialTheme.typography.titleSmall
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            stringResource(R.string.apps_sheet_night_exempt_title),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        when {
                            isAlwaysFree || nightExempt -> StatusBadge(
                                text = stringResource(R.string.apps_sheet_night_exempt_badge),
                                textColor = ext.onSuccessContainer,
                                backgroundColor = ext.successContainer
                            )
                            exemptViaCategory -> StatusBadge(
                                text = stringResource(R.string.apps_sheet_night_exempt_badge_cat),
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }
                    Text(
                        when {
                            isAlwaysFree -> stringResource(R.string.apps_sheet_night_exempt_always_free)
                            exemptViaCategory -> stringResource(
                                R.string.apps_sheet_night_exempt_via_category,
                                effectiveCategory!!.name
                            )
                            nightExempt -> stringResource(R.string.apps_sheet_night_exempt_active_desc)
                            else -> stringResource(R.string.apps_sheet_night_exempt_inactive_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = isAlwaysFree || nightExempt,
                    enabled = !isAlwaysFree,
                    onCheckedChange = { nightExempt = it }
                )
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onSave(
                        chosenMode,
                        overrideMinutes,
                        exemptFromGlobal,
                        exemptFromDevice,
                        exemptFromCategory,
                        nightExempt
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(stringResource(R.string.common_save))
            }
            if (isExplicitlyConfigured) {
                OutlinedButton(
                    onClick = onRemove,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (isUninstalledManual) R.string.apps_sheet_delete_package
                            else R.string.apps_sheet_remove_assignment
                        )
                    )
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    }
}

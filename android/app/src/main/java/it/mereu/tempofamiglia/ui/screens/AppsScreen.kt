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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.InstalledAppItem
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.CategoryAssignmentSource
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    requirePin: (() -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val config = snapshot.config
    val ext = TempoTheme.extended
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0 = tutte, 1 = assegnate, 2 = con limite app
    var selectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var showAddManual by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        installedApps = repo.loadLaunchableApps()
    }

    val mergedApps = remember(installedApps, config) {
        val installedMap = installedApps.associateBy { it.packageName }
        val configuredPkgs = (
            config.categories.flatMap { it.packages } +
                config.appOverrides.keys +
                config.exemptPackages
            ).distinct()
        val extraConfigured = configuredPkgs
            .filterNot { installedMap.containsKey(it) }
            .map { pkg -> InstalledAppItem(packageName = pkg, label = repo.getAppLabel(pkg), installed = false) }
        (installedApps + extraConfigured).sortedWith(
            compareByDescending<InstalledAppItem> {
                LimitEngine.findCategoryForPackage(config, it.packageName) != null ||
                    config.appOverrides.containsKey(it.packageName) ||
                    config.exemptPackages.contains(it.packageName)
            }.thenBy { it.label.lowercase() }
        )
    }

    val filtered = remember(mergedApps, search, filterMode, config) {
        val q = search.trim().lowercase()
        mergedApps.filter { item ->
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
            matchesFilter && matchesSearch
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("App", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Ogni app può appartenere a una sola categoria.",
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
                        Text("Package")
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
                placeholder = { Text("Cerca app o package name…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Cerca",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancella ricerca"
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
                val filters = listOf(0 to "Tutte", 1 to "In categoria", 2 to "Limite app")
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
                if (filtered.isEmpty()) {
                    item {
                        SurfaceCard {
                            Text(
                                "Nessuna app trovata con questo filtro.",
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.packageName }) { app ->
                        val resolved = LimitEngine.resolveCategoryStatus(config, app.packageName)
                        val overrideMin = config.appOverrides[app.packageName]
                        val icon = remember(app.packageName) { repo.getAppIconBitmap(app.packageName) }

                        SurfaceCard(
                            modifier = Modifier.clickable { requirePin { selectedApp = app } }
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
                                    Text(
                                        buildString {
                                            append(app.packageName)
                                            if (!app.installed) append(" · non installata qui")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingContent = {
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        when (resolved.source) {
                                            CategoryAssignmentSource.EXPLICIT -> {
                                                val cat = resolved.category!!
                                                val col = parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                                                val label = if (cat.enabled) cat.name else "${cat.name} (disatt.)"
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
                                                    text = "${cat.name} (predef.)",
                                                    textColor = col,
                                                    backgroundColor = harmonizedCategoryContainer(col, ext.isDark)
                                                )
                                            }
                                            CategoryAssignmentSource.DEFAULT_DISABLED -> {
                                                val cat = resolved.category!!
                                                StatusBadge(
                                                    text = "${cat.name} (disatt.)",
                                                    textColor = ext.onWarningContainer,
                                                    backgroundColor = ext.warningContainer
                                                )
                                            }
                                            CategoryAssignmentSource.EXEMPT -> {
                                                StatusBadge(
                                                    text = "Libera",
                                                    textColor = ext.onSuccessContainer,
                                                    backgroundColor = ext.successContainer
                                                )
                                            }
                                            CategoryAssignmentSource.NONE -> {
                                                StatusBadge(
                                                    text = "Nessuna",
                                                    textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                                )
                                            }
                                        }
                                        if (overrideMin != null) {
                                            StatusBadge(
                                                text = "Max ${LimitEngine.formatDuration(overrideMin * 60)}",
                                                textColor = ext.onWarningContainer,
                                                backgroundColor = ext.warningContainer
                                            )
                                        }
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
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
        AppAssignmentBottomSheet(
            app = app,
            categories = config.categories,
            defaultCategory = defaultCat,
            initialMode = initialMode,
            initialOverrideMinutes = currentOverride,
            onSave = { mode, overrideMin ->
                repo.setAppAssignment(app.packageName, mode)
                repo.setAppOverride(app.packageName, overrideMin)
                selectedApp = null
                onShowMessage("Impostazioni salvate per ${app.label}.")
            },
            onDismiss = { selectedApp = null }
        )
    }

    if (showAddManual) {
        var manualPkg by remember { mutableStateOf("") }
        var manualMode by remember { mutableStateOf<AppAssignmentMode>(AppAssignmentMode.Default) }
        val defaultCat = config.defaultCategoryId?.let { id -> config.categories.firstOrNull { it.id == id } }
        AlertDialog(
            onDismissRequest = { showAddManual = false },
            containerColor = TempoTheme.extended.dialogContainer,
            title = { Text("Aggiungi package manualmente") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Utile per app già installate su un altro dispositivo della famiglia (es. com.roblox.client).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = manualPkg,
                        onValueChange = { manualPkg = it.trim() },
                        label = { Text("Package name") },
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
                        headlineContent = { Text("Predefinita (${defaultCat?.name ?: "Nessuna"})") },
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
                        headlineContent = { Text("Nessuna (sempre libera)") },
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
                            onShowMessage("Package $manualPkg aggiunto.")
                        }
                        showAddManual = false
                    }
                ) { Text("Aggiungi") }
            },
            dismissButton = {
                TextButton(onClick = { showAddManual = false }) { Text("Annulla") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppAssignmentBottomSheet(
    app: InstalledAppItem,
    categories: List<CategoryRule>,
    defaultCategory: CategoryRule?,
    initialMode: AppAssignmentMode,
    initialOverrideMinutes: Int?,
    onSave: (AppAssignmentMode, Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var chosenMode by remember { mutableStateOf(initialMode) }
    var hasOverride by remember { mutableStateOf(initialOverrideMinutes != null) }
    var overrideMinutes by remember { mutableIntStateOf(initialOverrideMinutes ?: 30) }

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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(app.label, style = MaterialTheme.typography.headlineSmall)
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                "Categoria assegnata",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            val defaultSubtitle = when {
                defaultCategory == null -> "Segue: Nessuna"
                !defaultCategory.enabled -> "Segue: ${defaultCategory.name} (disattiva)"
                else -> "Segue: ${defaultCategory.name}"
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
                    headlineContent = { Text("Predefinita") },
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
                    headlineContent = { Text("Nessuna (sempre libera)") },
                    supportingContent = { Text("Esentata anche dalla categoria predefinita.") },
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
                        headlineContent = { Text(cat.name + if (!cat.enabled) " (disattiva)" else "") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Limite singola app", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Si applica in modo indipendente dalla categoria.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = hasOverride, onCheckedChange = { hasOverride = it })
            }

            if (hasOverride) {
                Text(
                    "Massimo: ${LimitEngine.formatDuration(overrideMinutes * 60)}/giorno",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Slider(
                    value = overrideMinutes.toFloat().coerceIn(5f, 240f),
                    onValueChange = { overrideMinutes = ((it / 5f).toInt() * 5).coerceIn(5, 240) },
                    valueRange = 5f..240f
                )
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onSave(chosenMode, if (hasOverride) overrideMinutes else null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Salva")
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
            ) {
                Text("Annulla")
            }
        }
    }
}

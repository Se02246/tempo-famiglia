package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.InstalledAppItem
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.CategoryAssignmentSource
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.FamilyCard
import it.mereu.tempofamiglia.ui.components.StatusPill
import it.mereu.tempofamiglia.ui.theme.TempoColors
import it.mereu.tempofamiglia.ui.theme.parseHexColor

@Composable
fun AppsScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    requirePin: (() -> Unit) -> Unit
) {
    val config = snapshot.config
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("App", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TempoColors.TextPrimary)
                Text("Ogni app può appartenere a una sola categoria.", fontSize = 12.sp, color = TempoColors.TextSecondary)
            }
            OutlinedButton(
                onClick = { requirePin { showAddManual = true } },
                shape = RoundedCornerShape(20.dp)
            ) { Text("+ Package") }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Cerca app o package name…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = filterMode == 0, onClick = { filterMode = 0 }, label = { Text("Tutte") })
            FilterChip(selected = filterMode == 1, onClick = { filterMode = 1 }, label = { Text("In categoria") })
            FilterChip(selected = filterMode == 2, onClick = { filterMode = 2 }, label = { Text("Limite app") })
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filtered.isEmpty()) {
                FamilyCard {
                    Text(
                        "Nessuna app trovata con questo filtro.",
                        modifier = Modifier.padding(16.dp),
                        fontSize = 13.sp,
                        color = TempoColors.TextSecondary
                    )
                }
            } else {
                filtered.forEach { app ->
                    val resolved = LimitEngine.resolveCategoryStatus(config, app.packageName)
                    val overrideMin = config.appOverrides[app.packageName]
                    val icon = remember(app.packageName) { repo.getAppIconBitmap(app.packageName) }

                    FamilyCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { requirePin { selectedApp = app } }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(bitmap = icon, label = app.label, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    app.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append(app.packageName)
                                        if (!app.installed) append(" · non installata qui")
                                    },
                                    fontSize = 11.sp,
                                    color = TempoColors.TextTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                when (resolved.source) {
                                    CategoryAssignmentSource.EXPLICIT -> {
                                        val cat = resolved.category!!
                                        val col = parseHexColor(cat.colorHex)
                                        val label = if (cat.enabled) cat.name else "${cat.name} (disattiva)"
                                        StatusPill(label, if (cat.enabled) col else TempoColors.TextSecondary, if (cat.enabled) col.copy(alpha = 0.14f) else TempoColors.SurfaceTint)
                                    }
                                    CategoryAssignmentSource.DEFAULT -> {
                                        val cat = resolved.category!!
                                        val col = parseHexColor(cat.colorHex)
                                        StatusPill("${cat.name} (predefinita)", col, col.copy(alpha = 0.12f))
                                    }
                                    CategoryAssignmentSource.DEFAULT_DISABLED -> {
                                        val cat = resolved.category!!
                                        StatusPill("${cat.name} (predef. disattiva)", TempoColors.Warning, TempoColors.WarningContainer)
                                    }
                                    CategoryAssignmentSource.EXEMPT -> {
                                        StatusPill("Nessuna (libera)", TempoColors.Success, TempoColors.SuccessContainer)
                                    }
                                    CategoryAssignmentSource.NONE -> {
                                        StatusPill("Nessuna", TempoColors.TextSecondary, TempoColors.SurfaceTint)
                                    }
                                }
                                if (overrideMin != null) {
                                    StatusPill(
                                        "Max ${LimitEngine.formatDuration(overrideMin * 60)}",
                                        TempoColors.Warning,
                                        TempoColors.WarningContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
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
        AppAssignmentDialog(
            app = app,
            categories = config.categories,
            defaultCategory = defaultCat,
            initialMode = initialMode,
            initialOverrideMinutes = currentOverride,
            onSave = { mode, overrideMin ->
                repo.setAppAssignment(app.packageName, mode)
                repo.setAppOverride(app.packageName, overrideMin)
                selectedApp = null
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
            containerColor = TempoColors.Surface,
            title = { Text("Aggiungi package manualmente", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Utile per app già installate su un altro dispositivo della famiglia (es. com.roblox.client).",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = manualPkg,
                        onValueChange = { manualPkg = it.trim() },
                        label = { Text("Package name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { manualMode = AppAssignmentMode.Default },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = manualMode is AppAssignmentMode.Default, onClick = { manualMode = AppAssignmentMode.Default })
                        Text(
                            "Predefinita (${defaultCat?.name ?: "Nessuna"})",
                            fontSize = 14.sp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { manualMode = AppAssignmentMode.Exempt },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = manualMode is AppAssignmentMode.Exempt, onClick = { manualMode = AppAssignmentMode.Exempt })
                        Text("Nessuna (sempre libera)", fontSize = 14.sp)
                    }
                    config.categories.forEach { cat ->
                        val catMode = AppAssignmentMode.Category(cat.id)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { manualMode = catMode },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = manualMode == catMode, onClick = { manualMode = catMode })
                            Text(cat.name, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (manualPkg.isNotBlank()) {
                            repo.setAppAssignment(manualPkg, manualMode)
                        }
                        showAddManual = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text("Aggiungi") }
            },
            dismissButton = {
                TextButton(onClick = { showAddManual = false }) { Text("Annulla") }
            }
        )
    }
}

@Composable
private fun AppAssignmentDialog(
    app: InstalledAppItem,
    categories: List<it.mereu.tempofamiglia.domain.CategoryRule>,
    defaultCategory: it.mereu.tempofamiglia.domain.CategoryRule?,
    initialMode: AppAssignmentMode,
    initialOverrideMinutes: Int?,
    onSave: (AppAssignmentMode, Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var chosenMode by remember { mutableStateOf(initialMode) }
    var hasOverride by remember { mutableStateOf(initialOverrideMinutes != null) }
    var overrideMinutes by remember { mutableIntStateOf(initialOverrideMinutes ?: 30) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoColors.Surface,
        title = { Text(app.label, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(app.packageName, fontSize = 11.sp, color = TempoColors.TextTertiary)
                HorizontalDivider(color = TempoColors.Divider)
                Text("Categoria assegnata", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

                val defaultSubtitle = when {
                    defaultCategory == null -> "Segue: Nessuna"
                    !defaultCategory.enabled -> "Segue: ${defaultCategory.name} (disattiva)"
                    else -> "Segue: ${defaultCategory.name}"
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { chosenMode = AppAssignmentMode.Default },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = chosenMode is AppAssignmentMode.Default, onClick = { chosenMode = AppAssignmentMode.Default })
                    Column {
                        Text("Predefinita", fontSize = 14.sp)
                        Text(defaultSubtitle, fontSize = 11.sp, color = TempoColors.TextSecondary)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable { chosenMode = AppAssignmentMode.Exempt },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = chosenMode is AppAssignmentMode.Exempt, onClick = { chosenMode = AppAssignmentMode.Exempt })
                    Column {
                        Text("Nessuna (sempre libera)", fontSize = 14.sp)
                        Text("Esentata anche dalla categoria predefinita.", fontSize = 11.sp, color = TempoColors.TextSecondary)
                    }
                }

                categories.forEach { cat ->
                    val mode = AppAssignmentMode.Category(cat.id)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { chosenMode = mode },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = chosenMode == mode, onClick = { chosenMode = mode })
                        Text(cat.name + if (!cat.enabled) " (disattiva)" else "", fontSize = 14.sp)
                    }
                }

                HorizontalDivider(color = TempoColors.Divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Limite singola app", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Si applica in modo indipendente dalla categoria.", fontSize = 11.sp, color = TempoColors.TextSecondary)
                    }
                    Switch(checked = hasOverride, onCheckedChange = { hasOverride = it })
                }

                if (hasOverride) {
                    Text(
                        "Massimo: ${LimitEngine.formatDuration(overrideMinutes * 60)}/giorno",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Slider(
                        value = overrideMinutes.toFloat().coerceIn(5f, 240f),
                        onValueChange = { overrideMinutes = ((it / 5f).toInt() * 5).coerceIn(5, 240) },
                        valueRange = 5f..240f
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(chosenMode, if (hasOverride) overrideMinutes else null) },
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

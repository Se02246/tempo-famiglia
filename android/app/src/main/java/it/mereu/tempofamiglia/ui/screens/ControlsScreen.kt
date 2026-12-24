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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.DeviceLimitMode
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.ui.components.CategoryGlyph
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.ChangePinDialog
import it.mereu.tempofamiglia.ui.components.OutlinedSectionCard
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ControlsScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    permissions: PermissionSnapshot,
    parentUnlocked: Boolean,
    requirePin: (() -> Unit) -> Unit,
    onRequestExtraTime: (ExtraTimeTarget, String) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenForgotPin: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val config = snapshot.config
    val ext = TempoTheme.extended

    var editingCategory by remember { mutableStateOf<CategoryRule?>(null) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var showDefaultCategorySheet by remember { mutableStateOf(false) }
    var showDevicePerDay by remember { mutableStateOf(config.devicePerDayLimits.isNotEmpty()) }
    var editingDeviceOverride by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Controlli", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (parentUnlocked) "Area sbloccata: modifiche abilitate."
                            else "Sola lettura: modifiche protette da PIN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (!parentUnlocked) {
                        FilledTonalButton(
                            onClick = { requirePin {} },
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .heightIn(min = 40.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sblocca")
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
            // Categorie CRUD
            SectionHeader(
                title = "Categorie e limiti",
                trailing = {
                    FilledTonalButton(
                        onClick = { requirePin { showNewCategoryDialog = true } },
                        modifier = Modifier.heightIn(min = 40.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Nuova")
                    }
                }
            )

            SurfaceCard {
                config.categories.forEachIndexed { idx, cat ->
                    val limitText = cat.dailyLimitMinutes?.let { "${LimitEngine.formatDuration(it * 60)}/giorno" }
                        ?: "Illimitato"
                    val customDays = if (cat.perDayLimits.isNotEmpty()) {
                        " · ${cat.perDayLimits.size} giorni pers."
                    } else ""
                    ListItem(
                        modifier = Modifier.clickable { requirePin { editingCategory = cat } },
                        leadingContent = { CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex) },
                        headlineContent = {
                            Text(cat.name, style = MaterialTheme.typography.titleSmall)
                        },
                        supportingContent = {
                            Text(
                                "$limitText · ${cat.packages.size} app$customDays",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = cat.enabled,
                                onCheckedChange = { enabled ->
                                    requirePin { repo.toggleCategory(cat.id, enabled) }
                                }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    if (idx < config.categories.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
            }

            // Categoria predefinita per le app nuove o senza categoria
            val defaultCat = config.defaultCategoryId?.let { id -> config.categories.firstOrNull { it.id == id } }
            OutlinedSectionCard(
                modifier = Modifier.clickable { requirePin { showDefaultCategorySheet = true } }
            ) {
                ListItem(
                    headlineContent = {
                        Text("Categoria predefinita", style = MaterialTheme.typography.titleSmall)
                    },
                    supportingContent = {
                        Text(
                            "Le app nuove o senza categoria seguono questa categoria.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    trailingContent = {
                        when {
                            defaultCat == null -> StatusBadge(
                                "Nessuna",
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            !defaultCat.enabled -> StatusBadge(
                                "${defaultCat.name} (disattiva)",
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
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

            // Limite giornaliero totale (somma tra tutti i dispositivi)
            SectionHeader(title = "Limite giornaliero totale")
            SurfaceCard {
                val isUnlimited = config.globalDailyLimitMinutes == null
                val currentMin = config.globalDailyLimitMinutes ?: 180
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
                            Text(
                                "Somma dell'uso su tutti i dispositivi",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                if (isUnlimited) "Illimitato (attivi solo i limiti di categoria, dispositivo o app)"
                                else "${LimitEngine.formatDuration(currentMin * 60)} in totale sommando tablet e telefoni",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Illimitato",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = isUnlimited,
                                onCheckedChange = { unlim ->
                                    requirePin { repo.updateGlobalLimit(if (unlim) null else 180) }
                                }
                            )
                        }
                    }
                    if (!isUnlimited) {
                        Slider(
                            value = currentMin.toFloat().coerceIn(15f, 480f),
                            onValueChange = { v ->
                                requirePin {
                                    val snapped = ((v / 15f).toInt() * 15).coerceIn(15, 480)
                                    repo.updateGlobalLimit(snapped)
                                }
                            },
                            valueRange = 15f..480f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { requirePin { repo.updateGlobalLimit((currentMin - 15).coerceAtLeast(15)) } },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("−15m") }
                            Text(
                                LimitEngine.formatDuration(currentMin * 60),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FilledTonalButton(
                                onClick = { requirePin { repo.updateGlobalLimit((currentMin + 15).coerceAtMost(720)) } },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("+15m") }
                        }
                    }
                }
            }

            // Limite per dispositivo
            SectionHeader(title = "Limite per dispositivo")
            SurfaceCard {
                val isDevUnlimited = config.deviceDailyLimitMinutes == null
                val devDefaultMin = config.deviceDailyLimitMinutes ?: 120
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
                            Text(
                                "Predefinito per ogni dispositivo",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                if (isDevUnlimited) "Illimitato per singolo dispositivo"
                                else "${LimitEngine.formatDuration(devDefaultMin * 60)}/giorno su ciascun dispositivo",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Illimitato",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = isDevUnlimited,
                                onCheckedChange = { unlim ->
                                    requirePin {
                                        repo.updateDeviceDefaultLimit(
                                            limitMinutes = if (unlim) null else 120,
                                            perDayLimits = if (unlim) emptyMap() else config.devicePerDayLimits
                                        )
                                    }
                                }
                            )
                        }
                    }
                    if (!isDevUnlimited) {
                        Slider(
                            value = devDefaultMin.toFloat().coerceIn(15f, 480f),
                            onValueChange = { v ->
                                requirePin {
                                    val snapped = ((v / 15f).toInt() * 15).coerceIn(15, 480)
                                    repo.updateDeviceDefaultLimit(snapped, config.devicePerDayLimits)
                                }
                            },
                            valueRange = 15f..480f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    requirePin {
                                        repo.updateDeviceDefaultLimit(
                                            (devDefaultMin - 15).coerceAtLeast(15),
                                            config.devicePerDayLimits
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("−15m") }
                            Text(
                                LimitEngine.formatDuration(devDefaultMin * 60),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FilledTonalButton(
                                onClick = {
                                    requirePin {
                                        repo.updateDeviceDefaultLimit(
                                            (devDefaultMin + 15).coerceAtMost(720),
                                            config.devicePerDayLimits
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("+15m") }
                        }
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
                                "Limiti diversi per giorno",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                imageVector = if (showDevicePerDay) Icons.Rounded.KeyboardArrowUp
                                else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (showDevicePerDay) "Nascondi giorni" else "Mostra giorni",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (showDevicePerDay) {
                            (1..7).forEach { day ->
                                val hasOverride = config.devicePerDayLimits.containsKey(day)
                                val dayMin = config.devicePerDayLimits[day] ?: devDefaultMin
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
                                                else config.devicePerDayLimits + (day to devDefaultMin)
                                                repo.updateDeviceDefaultLimit(devDefaultMin, next)
                                            }
                                        },
                                        label = { Text(LimitEngine.dayFullLabel(day).take(3)) }
                                    )
                                    if (hasOverride) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = {
                                                    requirePin {
                                                        repo.updateDeviceDefaultLimit(
                                                            devDefaultMin,
                                                            config.devicePerDayLimits + (day to (dayMin - 15).coerceAtLeast(15))
                                                        )
                                                    }
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("−15") }
                                            Text(
                                                "${dayMin}m",
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                            TextButton(
                                                onClick = {
                                                    requirePin {
                                                        repo.updateDeviceDefaultLimit(
                                                            devDefaultMin,
                                                            config.devicePerDayLimits + (day to (dayMin + 15).coerceAtMost(720))
                                                        )
                                                    }
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("+15") }
                                        }
                                    } else {
                                        Text(
                                            "Predefinito",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        "Personalizza singolo dispositivo",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    val dayKey = LocalStore.currentRomeDayKey()
                    val dayOfWeek = LocalStore.currentRomeDayOfWeek()
                    val knownDevices = buildList {
                        add(snapshot.deviceId to "${snapshot.deviceName} (questo)")
                        snapshot.devices
                            .filter { it.deviceId != snapshot.deviceId }
                            .forEach { add(it.deviceId to it.deviceName) }
                    }
                    knownDevices.forEach { (devId, devLabel) ->
                        val usedSec = summary.byDeviceSeconds[devId] ?: 0
                        val effMin = LimitEngine.effectiveDeviceLimitMinutes(config, devId, dayKey, dayOfWeek)
                        val hasOverride = config.deviceLimitOverrides.containsKey(devId)
                        val overrideVal = config.deviceLimitOverrides[devId]
                        val pillText = when {
                            hasOverride && overrideVal == null -> "Illimitato (pers.)"
                            hasOverride && overrideVal != null -> "${LimitEngine.formatDuration(overrideVal * 60)} (pers.)"
                            effMin == null -> "Predef. (Illimitato)"
                            else -> "Predef. (${LimitEngine.formatDuration(effMin * 60)})"
                        }
                        SurfaceCard(
                            modifier = Modifier.clickable { requirePin { editingDeviceOverride = devId to devLabel } },
                            containerColor = TempoTheme.extended.cardNestedContainer,
                            border = BorderStroke(1.dp, TempoTheme.extended.cardBorder)
                        ) {
                            ListItem(
                                headlineContent = {
                                    Text(devLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                },
                                supportingContent = {
                                    Text(
                                        "Oggi: ${LimitEngine.formatDuration(usedSec)}" +
                                            (effMin?.let { " / ${LimitEngine.formatDuration(it * 60)}" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                trailingContent = {
                                    StatusBadge(
                                        text = pillText,
                                        textColor = if (hasOverride) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        backgroundColor = if (hasOverride) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerLowest
                                    )
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                }
            }

            // Orario di riposo / Downtime
            SectionHeader(title = "Orario di riposo")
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
                            Text("Blocco notturno / pausa", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${LimitEngine.formatMinutesOfDay(dt.startMinutes)} → ${LimitEngine.formatMinutesOfDay(dt.endMinutes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Durante il riposo vengono bloccate tutte le app tranne sistema/emergenze/Impostazioni, Family Link e le categorie esentate.",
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
                            label = "Inizio",
                            minutes = dt.startMinutes,
                            modifier = Modifier.weight(1f),
                            onChange = { next -> requirePin { repo.updateDowntime(dt.copy(startMinutes = next)) } }
                        )
                        TimeStepperBox(
                            label = "Fine",
                            minutes = dt.endMinutes,
                            modifier = Modifier.weight(1f),
                            onChange = { next -> requirePin { repo.updateDowntime(dt.copy(endMinutes = next)) } }
                        )
                    }

                    Text(
                        "Giorni attivi",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        (1..7).forEach { day ->
                            val selected = dt.daysOfWeek.contains(day)
                            val dayName = LimitEngine.dayFullLabel(day)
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
                                    .semantics {
                                        contentDescription = "$dayName, ${if (selected) "attivo" else "non attivo"}"
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = LimitEngine.dayShortLabel(day),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (config.categories.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            "Categorie esentate dal riposo",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            config.categories.forEach { cat ->
                                val exempt = dt.exemptCategoryIds.contains(cat.id)
                                ListItem(
                                    modifier = Modifier.clickable {
                                        requirePin {
                                            val next = if (exempt) dt.exemptCategoryIds - cat.id
                                            else dt.exemptCategoryIds + cat.id
                                            repo.updateDowntime(dt.copy(exemptCategoryIds = next))
                                        }
                                    },
                                    leadingContent = {
                                        Checkbox(
                                            checked = exempt,
                                            onCheckedChange = { checked ->
                                                requirePin {
                                                    val next = if (checked) dt.exemptCategoryIds + cat.id
                                                    else dt.exemptCategoryIds - cat.id
                                                    repo.updateDowntime(dt.copy(exemptCategoryIds = next))
                                                }
                                            }
                                        )
                                    },
                                    headlineContent = { Text(cat.name) },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                            }
                        }
                    }
                }
            }

            // Azioni rapide di oggi
            SectionHeader(title = "Azioni di oggi")
            SurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onRequestExtraTime(ExtraTimeTarget.Global, "Totale tutti i dispositivi") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tempo extra totale (tutti i dispositivi)")
                    }
                    FilledTonalButton(
                        onClick = {
                            onRequestExtraTime(ExtraTimeTarget.Device(snapshot.deviceId), snapshot.deviceName)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tempo extra per questo dispositivo")
                    }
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
                        Text("Azzera utilizzo di oggi")
                    }
                }
            }

            // Profilo, avvisi e permessi
            SectionHeader(title = "Profilo e sicurezza")
            SurfaceCard {
                ListItem(
                    modifier = Modifier.clickable { requirePin { showProfileDialog = true } },
                    leadingContent = {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text("Profilo bambina e soglia avviso") },
                    supportingContent = {
                        Text("${config.childName} · Avviso a ${config.warningThresholdMinutes} min dalla fine")
                    },
                    trailingContent = {
                        Text(
                            "Modifica",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                ListItem(
                    modifier = Modifier.clickable { requirePin { showChangePinDialog = true } },
                    leadingContent = {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text("PIN genitore") },
                    supportingContent = { Text("Salvato come hash salato PBKDF2") },
                    trailingContent = {
                        Text(
                            "Cambia",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                Box(modifier = Modifier.padding(start = 52.dp, bottom = 4.dp)) {
                    TextButton(
                        onClick = onOpenForgotPin,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("PIN dimenticato? Recupera con codice famiglia")
                    }
                }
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
                    headlineContent = { Text("Checklist permessi e protezione") },
                    supportingContent = {
                        Text(
                            if (permissions.allCoreGranted) "Tutti i permessi principali attivi"
                            else "Mancano: ${permissions.missingCoreLabels.joinToString(", ")}",
                            color = if (permissions.allCoreGranted) ext.success else MaterialTheme.colorScheme.error
                        )
                    },
                    trailingContent = {
                        StatusBadge(
                            text = if (permissions.allCoreGranted) "OK" else "Verifica",
                            textColor = if (permissions.allCoreGranted) ext.onSuccessContainer
                            else MaterialTheme.colorScheme.onErrorContainer,
                            backgroundColor = if (permissions.allCoreGranted) ext.successContainer
                            else MaterialTheme.colorScheme.errorContainer
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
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
            onSave = {
                repo.upsertCategory(it)
                showNewCategoryDialog = false
                onShowMessage("Categoria \"${it.name}\" creata.")
            },
            onDelete = null,
            onDismiss = { showNewCategoryDialog = false }
        )
    }

    editingCategory?.let { cat ->
        CategoryEditorDialog(
            initial = cat,
            isNew = false,
            onSave = {
                repo.upsertCategory(it)
                editingCategory = null
                onShowMessage("Categoria \"${it.name}\" aggiornata.")
            },
            onDelete = {
                repo.deleteCategory(cat.id)
                editingCategory = null
                onShowMessage("Categoria \"${cat.name}\" eliminata.")
            },
            onDismiss = { editingCategory = null }
        )
    }

    if (showProfileDialog) {
        ProfileEditorDialog(
            initialName = config.childName,
            initialColor = config.avatarColorHex,
            initialWarningMinutes = config.warningThresholdMinutes,
            onSave = { name, color, warning ->
                repo.updateProfile(name, color, warning)
                showProfileDialog = false
                onShowMessage("Profilo aggiornato.")
            },
            onDismiss = { showProfileDialog = false }
        )
    }

    if (showChangePinDialog) {
        ChangePinDialog(
            verifyCurrent = { repo.store.verifyPin(it) },
            getLockoutRemainingSeconds = { repo.store.getPinLockoutRemainingSeconds() },
            onSaveNewPin = {
                repo.store.setPin(it)
                onShowMessage("PIN genitore aggiornato.")
            },
            onDismiss = { showChangePinDialog = false }
        )
    }

    if (showDefaultCategorySheet) {
        DefaultCategoryBottomSheet(
            categories = config.categories,
            selectedCategoryId = config.defaultCategoryId,
            onSelect = { catId, label ->
                repo.setDefaultCategory(catId)
                showDefaultCategorySheet = false
                onShowMessage("Categoria predefinita impostata su $label.")
            },
            onDismiss = { showDefaultCategorySheet = false }
        )
    }

    editingDeviceOverride?.let { (devId, devLabel) ->
        val hasOverride = config.deviceLimitOverrides.containsKey(devId)
        val overrideVal = config.deviceLimitOverrides[devId]
        val initialMode = when {
            !hasOverride -> DeviceLimitMode.Default
            overrideVal == null -> DeviceLimitMode.Unlimited
            else -> DeviceLimitMode.Minutes(overrideVal)
        }
        DeviceLimitOverrideDialog(
            deviceLabel = devLabel,
            defaultMinutes = config.deviceDailyLimitMinutes,
            initialMode = initialMode,
            onSave = { mode ->
                repo.setDeviceLimitOverride(devId, mode)
                editingDeviceOverride = null
                onShowMessage("Limite aggiornato per $devLabel.")
            },
            onDismiss = { editingDeviceOverride = null }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Azzera utilizzo di oggi?") },
            text = { Text("I contatori e i tempi extra di oggi verranno riportati a zero.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        scope.launch {
                            val err = repo.resetTodayUsage()
                            onShowMessage(err ?: "Utilizzo di oggi azzerato.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Azzera") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Annulla") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultCategoryBottomSheet(
    categories: List<CategoryRule>,
    selectedCategoryId: String?,
    onSelect: (categoryId: String?, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                Text("Categoria predefinita", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Le app nuove o senza assegnazione esplicita seguiranno questa categoria.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            ListItem(
                modifier = Modifier.clickable { onSelect(null, "Nessuna") },
                leadingContent = {
                    RadioButton(
                        selected = selectedCategoryId == null,
                        onClick = { onSelect(null, "Nessuna") }
                    )
                },
                headlineContent = { Text("Nessuna") },
                supportingContent = { Text("Le app non assegnate restano libere.") },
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
                        Text(cat.name + if (!cat.enabled) " (disattiva)" else "")
                    },
                    supportingContent = {
                        Text(
                            if (!cat.enabled) "Finché è disattiva non limiterà le app che la seguono."
                            else cat.dailyLimitMinutes?.let { "${LimitEngine.formatDuration(it * 60)}/giorno" }
                                ?: "Illimitato"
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
    deviceLabel: String,
    defaultMinutes: Int?,
    initialMode: DeviceLimitMode,
    onSave: (DeviceLimitMode) -> Unit,
    onDismiss: () -> Unit
) {
    var modeType by remember {
        mutableIntStateOf(
            when (initialMode) {
                is DeviceLimitMode.Default -> 0
                is DeviceLimitMode.Unlimited -> 1
                is DeviceLimitMode.Minutes -> 2
            }
        )
    }
    var minutes by remember {
        mutableIntStateOf(
            if (initialMode is DeviceLimitMode.Minutes) initialMode.minutes
            else (defaultMinutes ?: 90)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        title = { Text("Limite per $deviceLabel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ListItem(
                    modifier = Modifier.clickable { modeType = 0 },
                    leadingContent = { RadioButton(selected = modeType == 0, onClick = { modeType = 0 }) },
                    headlineContent = { Text("Predefinito") },
                    supportingContent = {
                        Text(
                            defaultMinutes?.let { "Segue il predefinito (${LimitEngine.formatDuration(it * 60)}/giorno)" }
                                ?: "Segue il predefinito (Illimitato)"
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                ListItem(
                    modifier = Modifier.clickable { modeType = 1 },
                    leadingContent = { RadioButton(selected = modeType == 1, onClick = { modeType = 1 }) },
                    headlineContent = { Text("Illimitato") },
                    supportingContent = {
                        Text("Nessun limite di dispositivo anche se esiste un predefinito.")
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                ListItem(
                    modifier = Modifier.clickable { modeType = 2 },
                    leadingContent = { RadioButton(selected = modeType == 2, onClick = { modeType = 2 }) },
                    headlineContent = { Text("Limite personalizzato") },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                if (modeType == 2) {
                    Slider(
                        value = minutes.toFloat().coerceIn(15f, 480f),
                        onValueChange = { minutes = ((it / 15f).toInt() * 15).coerceIn(15, 480) },
                        valueRange = 15f..480f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { minutes = (minutes - 15).coerceAtLeast(15) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("−15m") }
                        Text(
                            LimitEngine.formatDuration(minutes * 60),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(
                            onClick = { minutes = (minutes + 15).coerceAtMost(720) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("+15m") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = when (modeType) {
                        1 -> DeviceLimitMode.Unlimited
                        2 -> DeviceLimitMode.Minutes(minutes)
                        else -> DeviceLimitMode.Default
                    }
                    onSave(result)
                }
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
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
                ) { Text("−30m") }
                TextButton(
                    onClick = { onChange((minutes + 30) % 1440) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) { Text("+30m") }
            }
        }
    }
}

@Composable
private fun CategoryEditorDialog(
    initial: CategoryRule,
    isNew: Boolean,
    onSave: (CategoryRule) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var colorHex by remember { mutableStateOf(initial.colorHex) }
    var icon by remember { mutableStateOf(initial.icon) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    var unlimited by remember { mutableStateOf(initial.dailyLimitMinutes == null) }
    var dailyMinutes by remember { mutableIntStateOf(initial.dailyLimitMinutes ?: 60) }
    var showPerDay by remember { mutableStateOf(initial.perDayLimits.isNotEmpty()) }
    var perDay by remember { mutableStateOf(initial.perDayLimits) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        title = { Text(if (isNew) "Nuova categoria" else "Modifica categoria") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome categoria (es. Giochi, Studio)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    "Colore",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    SeedDefaults.CATEGORY_COLORS.take(6).forEachIndexed { idx, hex ->
                        val selected = hex == colorHex
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { colorHex = hex }
                                .semantics { contentDescription = "Colore categoria ${idx + 1}" },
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
                                        contentDescription = "Selezionato",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    "Icona",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SeedDefaults.CATEGORY_ICONS.chunked(4).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            row.forEach { (key, iconLabel) ->
                                val selected = icon == key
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
                    Text("Categoria attiva", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tempo illimitato", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = unlimited, onCheckedChange = { unlimited = it })
                }

                if (!unlimited) {
                    Text(
                        "Limite giornaliero: ${LimitEngine.formatDuration(dailyMinutes * 60)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Slider(
                        value = dailyMinutes.toFloat().coerceIn(5f, 360f),
                        onValueChange = { dailyMinutes = ((it / 5f).toInt() * 5).coerceIn(5, 360) },
                        valueRange = 5f..360f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { dailyMinutes = (dailyMinutes - 5).coerceAtLeast(5) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("−5m") }
                        Text("$dailyMinutes min", style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(
                            onClick = { dailyMinutes = (dailyMinutes + 5).coerceAtMost(720) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("+5m") }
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
                            "Limiti diversi per giorno",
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
                            val dayMin = perDay[day] ?: dailyMinutes
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                FilterChip(
                                    selected = hasOverride,
                                    onClick = {
                                        perDay = if (hasOverride) perDay - day else perDay + (day to dailyMinutes)
                                    },
                                    label = { Text(LimitEngine.dayFullLabel(day).take(3)) }
                                )
                                if (hasOverride) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = {
                                                perDay = perDay + (day to (dayMin - 15).coerceAtLeast(5))
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("−") }
                                        Text("${dayMin}m", style = MaterialTheme.typography.labelLarge)
                                        TextButton(
                                            onClick = {
                                                perDay = perDay + (day to (dayMin + 15).coerceAtMost(720))
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) { Text("+") }
                                    }
                                } else {
                                    Text(
                                        "Predefinito",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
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
                            Text("Elimina categoria")
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onDelete,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) { Text("Conferma") }
                            TextButton(onClick = { confirmDelete = false }) { Text("Annulla") }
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
                            name = name.trim().ifEmpty { "Categoria" },
                            colorHex = colorHex,
                            icon = icon,
                            enabled = enabled,
                            dailyLimitMinutes = if (unlimited) null else dailyMinutes,
                            perDayLimits = if (unlimited) emptyMap() else perDay
                        )
                    )
                }
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

@Composable
private fun ProfileEditorDialog(
    initialName: String,
    initialColor: String,
    initialWarningMinutes: Int,
    onSave: (String, String, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var colorHex by remember { mutableStateOf(initialColor) }
    var warningMin by remember { mutableIntStateOf(initialWarningMinutes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
        title = { Text("Profilo bambina") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Colore avatar",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    SeedDefaults.CATEGORY_COLORS.take(6).forEachIndexed { idx, hex ->
                        val selected = hex == colorHex
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { colorHex = hex }
                                .semantics { contentDescription = "Colore avatar ${idx + 1}" },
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
                                        contentDescription = "Selezionato",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    "Avviso \"quasi finito\": $warningMin min prima",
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
                onClick = { onSave(name.trim().ifEmpty { "Bambina" }, colorHex, warningMin) }
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

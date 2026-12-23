package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import it.mereu.tempofamiglia.ui.components.FamilyCard
import it.mereu.tempofamiglia.ui.components.StatusPill
import it.mereu.tempofamiglia.ui.theme.TempoColors
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch
import java.util.UUID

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
    onOpenForgotPin: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val config = snapshot.config

    var editingCategory by remember { mutableStateOf<CategoryRule?>(null) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var showDefaultCategoryDialog by remember { mutableStateOf(false) }
    var showDevicePerDay by remember { mutableStateOf(config.devicePerDayLimits.isNotEmpty()) }
    var editingDeviceOverride by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Controlli", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TempoColors.TextPrimary)
                Text(
                    if (parentUnlocked) "Area sbloccata: modifiche abilitate."
                    else "Vista in sola lettura: ogni modifica richiede il PIN.",
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )
            }
            if (!parentUnlocked) {
                OutlinedButton(onClick = { requirePin {} }, shape = RoundedCornerShape(20.dp)) {
                    Text("Sblocca")
                }
            }
        }

        if (feedback != null) {
            FamilyCard(containerColor = TempoColors.PrimaryContainer.copy(alpha = 0.6f)) {
                Text(
                    feedback!!,
                    modifier = Modifier.padding(12.dp),
                    fontSize = 13.sp,
                    color = TempoColors.OnPrimaryContainer
                )
            }
        }

        // Categorie CRUD
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Categorie e limiti", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { requirePin { showNewCategoryDialog = true } }) {
                Text("+ Nuova categoria", fontWeight = FontWeight.SemiBold)
            }
        }

        config.categories.forEach { cat ->
            FamilyCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { requirePin { editingCategory = cat } }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cat.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        val limitText = cat.dailyLimitMinutes?.let { "${LimitEngine.formatDuration(it * 60)}/giorno" } ?: "Illimitato"
                        val customDays = if (cat.perDayLimits.isNotEmpty()) " · ${cat.perDayLimits.size} giorni personalizzati" else ""
                        Text(
                            "$limitText · ${cat.packages.size} app$customDays",
                            fontSize = 12.sp,
                            color = TempoColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = cat.enabled,
                        onCheckedChange = { enabled ->
                            requirePin { repo.toggleCategory(cat.id, enabled) }
                        }
                    )
                }
            }
        }

        // Categoria predefinita per le app nuove o senza categoria
        val defaultCat = config.defaultCategoryId?.let { id -> config.categories.firstOrNull { it.id == id } }
        FamilyCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { requirePin { showDefaultCategoryDialog = true } }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Categoria predefinita", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Le app nuove o senza categoria seguono questa categoria.",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                }
                Spacer(Modifier.width(10.dp))
                when {
                    defaultCat == null -> StatusPill("Nessuna", TempoColors.TextSecondary, TempoColors.SurfaceTint)
                    !defaultCat.enabled -> StatusPill("${defaultCat.name} (disattiva)", TempoColors.Warning, TempoColors.WarningContainer)
                    else -> {
                        val col = parseHexColor(defaultCat.colorHex)
                        StatusPill(defaultCat.name, col, col.copy(alpha = 0.14f))
                    }
                }
            }
        }

        // Limite giornaliero totale (somma tra tutti i dispositivi)
        Text("Limite giornaliero totale", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            val isUnlimited = config.globalDailyLimitMinutes == null
            val currentMin = config.globalDailyLimitMinutes ?: 180
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Somma dell'uso su tutti i dispositivi", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (isUnlimited) "Illimitato (attivi solo i limiti di categoria, dispositivo o app)"
                            else "${LimitEngine.formatDuration(currentMin * 60)} in totale sommando tablet e telefoni",
                            fontSize = 12.sp,
                            color = TempoColors.TextSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Illimitato", fontSize = 12.sp, color = TempoColors.TextSecondary)
                        Spacer(Modifier.width(6.dp))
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
                        OutlinedButton(onClick = { requirePin { repo.updateGlobalLimit((currentMin - 15).coerceAtLeast(15)) } }) {
                            Text("−15m")
                        }
                        Text(LimitEngine.formatDuration(currentMin * 60), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        OutlinedButton(onClick = { requirePin { repo.updateGlobalLimit((currentMin + 15).coerceAtMost(720)) } }) {
                            Text("+15m")
                        }
                    }
                }
            }
        }

        // Limite per dispositivo (predefinito + personalizzato per singolo dispositivo)
        Text("Limite per dispositivo", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            val isDevUnlimited = config.deviceDailyLimitMinutes == null
            val devDefaultMin = config.deviceDailyLimitMinutes ?: 120
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Predefinito per ogni dispositivo", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (isDevUnlimited) "Illimitato per singolo dispositivo"
                            else "${LimitEngine.formatDuration(devDefaultMin * 60)}/giorno su ciascun dispositivo",
                            fontSize = 12.sp,
                            color = TempoColors.TextSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Illimitato", fontSize = 12.sp, color = TempoColors.TextSecondary)
                        Spacer(Modifier.width(6.dp))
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
                        OutlinedButton(onClick = { requirePin { repo.updateDeviceDefaultLimit((devDefaultMin - 15).coerceAtLeast(15), config.devicePerDayLimits) } }) {
                            Text("−15m")
                        }
                        Text(LimitEngine.formatDuration(devDefaultMin * 60), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        OutlinedButton(onClick = { requirePin { repo.updateDeviceDefaultLimit((devDefaultMin + 15).coerceAtMost(720), config.devicePerDayLimits) } }) {
                            Text("+15m")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showDevicePerDay = !showDevicePerDay },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Limiti diversi per giorno", fontSize = 13.sp, color = TempoColors.Primary, fontWeight = FontWeight.SemiBold)
                        Text(if (showDevicePerDay) "Nascondi" else "Mostra", fontSize = 12.sp, color = TempoColors.Primary)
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
                                    label = { Text(LimitEngine.dayFullLabel(day).take(3), fontSize = 12.sp) }
                                )
                                if (hasOverride) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = {
                                            requirePin {
                                                repo.updateDeviceDefaultLimit(devDefaultMin, config.devicePerDayLimits + (day to (dayMin - 15).coerceAtLeast(15)))
                                            }
                                        }) { Text("−") }
                                        Text("${dayMin}m", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        TextButton(onClick = {
                                            requirePin {
                                                repo.updateDeviceDefaultLimit(devDefaultMin, config.devicePerDayLimits + (day to (dayMin + 15).coerceAtMost(720)))
                                            }
                                        }) { Text("+") }
                                    }
                                } else {
                                    Text("Predefinito", fontSize = 11.sp, color = TempoColors.TextTertiary)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = TempoColors.Divider)
                Text("Personalizza singolo dispositivo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(TempoColors.SurfaceVariant)
                            .clickable { requirePin { editingDeviceOverride = devId to devLabel } }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(devLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "Oggi: ${LimitEngine.formatDuration(usedSec)}" +
                                    (effMin?.let { " / ${LimitEngine.formatDuration(it * 60)}" } ?: ""),
                                fontSize = 11.sp,
                                color = TempoColors.TextSecondary
                            )
                        }
                        StatusPill(
                            pillText,
                            if (hasOverride) TempoColors.Primary else TempoColors.TextSecondary,
                            if (hasOverride) TempoColors.PrimaryContainer else TempoColors.SurfaceTint
                        )
                    }
                }
            }
        }

        // Orario di riposo / Downtime
        Text("Orario di riposo", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            val dt = config.downtime
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Blocco notturno / pausa", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${LimitEngine.formatMinutesOfDay(dt.startMinutes)} → ${LimitEngine.formatMinutesOfDay(dt.endMinutes)}",
                            fontSize = 12.sp,
                            color = TempoColors.TextSecondary
                        )
                        Text(
                            "Durante il riposo vengono bloccate tutte le app tranne sistema/emergenze/Impostazioni, Family Link e le categorie esentate qui sotto.",
                            fontSize = 11.sp,
                            color = TempoColors.TextTertiary
                        )
                    }
                    Switch(
                        checked = dt.enabled,
                        onCheckedChange = { enabled ->
                            requirePin { repo.updateDowntime(dt.copy(enabled = enabled)) }
                        }
                    )
                }

                // Stepper inizio/fine
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

                Text("Giorni attivi", fontSize = 12.sp, color = TempoColors.TextSecondary, fontWeight = FontWeight.Medium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (1..7).forEach { day ->
                        val selected = dt.daysOfWeek.contains(day)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (selected) TempoColors.Primary else TempoColors.SurfaceTint)
                                .clickable {
                                    requirePin {
                                        val nextDays = if (selected) dt.daysOfWeek - day else dt.daysOfWeek + day
                                        repo.updateDowntime(dt.copy(daysOfWeek = nextDays))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                LimitEngine.dayShortLabel(day),
                                color = if (selected) Color.White else TempoColors.TextSecondary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                if (config.categories.isNotEmpty()) {
                    HorizontalDivider(color = TempoColors.Divider)
                    Text("Categorie esentate dal riposo", fontSize = 12.sp, color = TempoColors.TextSecondary, fontWeight = FontWeight.Medium)
                    config.categories.forEach { cat ->
                        val exempt = dt.exemptCategoryIds.contains(cat.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    requirePin {
                                        val next = if (exempt) dt.exemptCategoryIds - cat.id else dt.exemptCategoryIds + cat.id
                                        repo.updateDowntime(dt.copy(exemptCategoryIds = next))
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = exempt,
                                onCheckedChange = { checked ->
                                    requirePin {
                                        val next = if (checked) dt.exemptCategoryIds + cat.id else dt.exemptCategoryIds - cat.id
                                        repo.updateDowntime(dt.copy(exemptCategoryIds = next))
                                    }
                                }
                            )
                            Text(cat.name, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        // Azioni rapide di oggi
        Text("Azioni di oggi", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { onRequestExtraTime(ExtraTimeTarget.Global, "Totale tutti i dispositivi") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tempo extra totale (tutti i dispositivi)")
                }
                OutlinedButton(
                    onClick = { onRequestExtraTime(ExtraTimeTarget.Device(snapshot.deviceId), snapshot.deviceName) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tempo extra per questo dispositivo")
                }
                OutlinedButton(
                    onClick = { requirePin { showResetConfirm = true } },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TempoColors.Danger)
                ) {
                    Text("Azzera utilizzo di oggi")
                }
            }
        }

        // Profilo, avvisi e permessi
        Text("Profilo e sicurezza", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { requirePin { showProfileDialog = true } },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Profilo bambina e soglia avviso", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${config.childName} · Avviso a ${config.warningThresholdMinutes} min dalla fine",
                            fontSize = 12.sp,
                            color = TempoColors.TextSecondary
                        )
                    }
                    Text("Modifica", color = TempoColors.Primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = TempoColors.Divider)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { requirePin { showChangePinDialog = true } },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("PIN genitore", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Salvato come hash salato PBKDF2", fontSize = 12.sp, color = TempoColors.TextSecondary)
                    }
                    Text("Cambia", color = TempoColors.Primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onOpenForgotPin) {
                    Text("PIN dimenticato? Recupera con codice famiglia", fontSize = 12.sp, color = TempoColors.Primary)
                }
                HorizontalDivider(color = TempoColors.Divider)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPermissions),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Checklist permessi e protezione", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (permissions.allCoreGranted) "Tutti i permessi principali attivi"
                            else "Mancano: ${permissions.missingCoreLabels.joinToString(", ")}",
                            fontSize = 12.sp,
                            color = if (permissions.allCoreGranted) TempoColors.Success else TempoColors.Danger
                        )
                    }
                    StatusPill(
                        if (permissions.allCoreGranted) "OK" else "Verifica",
                        if (permissions.allCoreGranted) TempoColors.Success else TempoColors.Danger,
                        if (permissions.allCoreGranted) TempoColors.SuccessContainer else TempoColors.DangerContainer
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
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
                feedback = "Categoria \"${it.name}\" creata."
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
                feedback = "Categoria \"${it.name}\" aggiornata."
            },
            onDelete = {
                repo.deleteCategory(cat.id)
                editingCategory = null
                feedback = "Categoria \"${cat.name}\" eliminata."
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
                feedback = "Profilo aggiornato."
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
                feedback = "PIN genitore aggiornato."
            },
            onDismiss = { showChangePinDialog = false }
        )
    }

    if (showDefaultCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showDefaultCategoryDialog = false },
            containerColor = TempoColors.Surface,
            title = { Text("Categoria predefinita", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Le app nuove o senza assegnazione esplicita seguiranno questa categoria.",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                repo.setDefaultCategory(null)
                                showDefaultCategoryDialog = false
                                feedback = "Categoria predefinita impostata su Nessuna."
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.defaultCategoryId == null,
                            onClick = {
                                repo.setDefaultCategory(null)
                                showDefaultCategoryDialog = false
                                feedback = "Categoria predefinita impostata su Nessuna."
                            }
                        )
                        Column {
                            Text("Nessuna", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Le app non assegnate restano libere.", fontSize = 11.sp, color = TempoColors.TextSecondary)
                        }
                    }
                    config.categories.forEach { cat ->
                        val selected = config.defaultCategoryId == cat.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    repo.setDefaultCategory(cat.id)
                                    showDefaultCategoryDialog = false
                                    feedback = "Categoria predefinita impostata su \"${cat.name}\"."
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    repo.setDefaultCategory(cat.id)
                                    showDefaultCategoryDialog = false
                                    feedback = "Categoria predefinita impostata su \"${cat.name}\"."
                                }
                            )
                            Column {
                                Text(
                                    cat.name + if (!cat.enabled) " (disattiva)" else "",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (!cat.enabled) "Finché è disattiva non limiterà le app che la seguono."
                                    else cat.dailyLimitMinutes?.let { "${LimitEngine.formatDuration(it * 60)}/giorno" } ?: "Illimitato",
                                    fontSize = 11.sp,
                                    color = TempoColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDefaultCategoryDialog = false }) { Text("Chiudi") }
            }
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
                feedback = "Limite aggiornato per $devLabel."
            },
            onDismiss = { editingDeviceOverride = null }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = TempoColors.Surface,
            title = { Text("Azzera utilizzo di oggi?", fontWeight = FontWeight.SemiBold) },
            text = { Text("I contatori e i tempi extra di oggi verranno riportati a zero.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        scope.launch {
                            val err = repo.resetTodayUsage()
                            feedback = err ?: "Utilizzo di oggi azzerato."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Danger)
                ) { Text("Azzera") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Annulla") }
            }
        )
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
        containerColor = TempoColors.Surface,
        title = { Text("Limite per $deviceLabel", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { modeType = 0 },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = modeType == 0, onClick = { modeType = 0 })
                    Column {
                        Text("Predefinito", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            defaultMinutes?.let { "Segue il predefinito (${LimitEngine.formatDuration(it * 60)}/giorno)" }
                                ?: "Segue il predefinito (Illimitato)",
                            fontSize = 11.sp,
                            color = TempoColors.TextSecondary
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { modeType = 1 },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = modeType == 1, onClick = { modeType = 1 })
                    Column {
                        Text("Illimitato", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Nessun limite di dispositivo anche se esiste un predefinito.", fontSize = 11.sp, color = TempoColors.TextSecondary)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { modeType = 2 },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = modeType == 2, onClick = { modeType = 2 })
                    Text("Limite personalizzato", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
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
                        OutlinedButton(onClick = { minutes = (minutes - 15).coerceAtLeast(15) }) { Text("−15m") }
                        Text(LimitEngine.formatDuration(minutes * 60), fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { minutes = (minutes + 15).coerceAtMost(720) }) { Text("+15m") }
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
                },
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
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
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(TempoColors.SurfaceVariant)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 11.sp, color = TempoColors.TextSecondary)
        Text(LimitEngine.formatMinutesOfDay(minutes), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { onChange((minutes - 30 + 1440) % 1440) }) { Text("−30m", fontSize = 11.sp) }
            TextButton(onClick = { onChange((minutes + 30) % 1440) }) { Text("+30m", fontSize = 11.sp) }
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
        containerColor = TempoColors.Surface,
        title = { Text(if (isNew) "Nuova categoria" else "Modifica categoria", fontWeight = FontWeight.SemiBold) },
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
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Colore", fontSize = 12.sp, color = TempoColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeedDefaults.CATEGORY_COLORS.forEach { hex ->
                        val selected = hex == colorHex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(hex))
                                .border(
                                    if (selected) 2.5.dp else 0.dp,
                                    if (selected) TempoColors.TextPrimary else Color.Transparent,
                                    CircleShape
                                )
                                .clickable { colorHex = hex }
                        )
                    }
                }

                Text("Icona", fontSize = 12.sp, color = TempoColors.TextSecondary)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SeedDefaults.CATEGORY_ICONS.chunked(4).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { (key, _) ->
                                val selected = icon == key
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) TempoColors.PrimaryContainer else TempoColors.SurfaceTint)
                                        .clickable { icon = key },
                                    contentAlignment = Alignment.Center
                                ) {
                                    CategoryGlyph(
                                        iconKey = key,
                                        tint = if (selected) TempoColors.Primary else TempoColors.TextSecondary,
                                        modifier = Modifier.size(20.dp)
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
                    Text("Categoria attiva", fontSize = 14.sp)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tempo illimitato", fontSize = 14.sp)
                    Switch(checked = unlimited, onCheckedChange = { unlimited = it })
                }

                if (!unlimited) {
                    Text(
                        "Limite giornaliero: ${LimitEngine.formatDuration(dailyMinutes * 60)}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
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
                        OutlinedButton(onClick = { dailyMinutes = (dailyMinutes - 5).coerceAtLeast(5) }) { Text("−5m") }
                        Text("$dailyMinutes min", fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { dailyMinutes = (dailyMinutes + 5).coerceAtMost(720) }) { Text("+5m") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showPerDay = !showPerDay },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Limiti diversi per giorno", fontSize = 13.sp, color = TempoColors.Primary, fontWeight = FontWeight.SemiBold)
                        Text(if (showPerDay) "Nascondi" else "Mostra", fontSize = 12.sp, color = TempoColors.Primary)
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
                                    label = { Text(LimitEngine.dayFullLabel(day).take(3), fontSize = 12.sp) }
                                )
                                if (hasOverride) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = {
                                            perDay = perDay + (day to (dayMin - 15).coerceAtLeast(5))
                                        }) { Text("−") }
                                        Text("${dayMin}m", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        TextButton(onClick = {
                                            perDay = perDay + (day to (dayMin + 15).coerceAtMost(720))
                                        }) { Text("+") }
                                    }
                                } else {
                                    Text("Predefinito", fontSize = 11.sp, color = TempoColors.TextTertiary)
                                }
                            }
                        }
                    }
                }

                if (onDelete != null) {
                    HorizontalDivider(color = TempoColors.Divider)
                    if (!confirmDelete) {
                        TextButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = TempoColors.Danger)
                        ) {
                            Text("Elimina categoria")
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onDelete,
                                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Danger)
                            ) { Text("Conferma elimina") }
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
                },
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) {
                Text("Salva")
            }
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
        containerColor = TempoColors.Surface,
        title = { Text("Profilo bambina", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Colore avatar", fontSize = 12.sp, color = TempoColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeedDefaults.CATEGORY_COLORS.take(6).forEach { hex ->
                        val selected = hex == colorHex
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(hex))
                                .border(
                                    if (selected) 2.5.dp else 0.dp,
                                    if (selected) TempoColors.TextPrimary else Color.Transparent,
                                    CircleShape
                                )
                                .clickable { colorHex = hex }
                        )
                    }
                }
                Text("Avviso \"quasi finito\": $warningMin min prima", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Slider(
                    value = warningMin.toFloat().coerceIn(2f, 30f),
                    onValueChange = { warningMin = it.toInt().coerceIn(2, 30) },
                    valueRange = 2f..30f
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim().ifEmpty { "Bambina" }, colorHex, warningMin) },
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

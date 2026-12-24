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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.OutlinedSectionCard
import it.mereu.tempofamiglia.ui.components.PeriodBarChart
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.components.UsageRing
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    permissions: PermissionSnapshot,
    parentUnlocked: Boolean,
    onToggleParentLock: () -> Unit,
    onOpenPermissions: () -> Unit,
    onRequestExtraTime: (ExtraTimeTarget, String) -> Unit,
    onOpenDetail: (StatsDestination) -> Unit,
    onNavigateDevices: () -> Unit
) {
    val config = snapshot.config
    val ext = TempoTheme.extended
    val downtimeActive = LimitEngine.isInDowntime(
        config.downtime,
        LocalStore.currentRomeDayOfWeek(),
        LocalStore.currentRomeMinuteOfDay()
    )
    var statsRange by remember { mutableIntStateOf(7) }
    val statsReport = remember(
        snapshot.cachedStatsReport,
        snapshot.localRecords,
        snapshot.deltas,
        statsRange,
        snapshot.todayDayKey
    ) {
        repo.currentStatsReport(statsRange, snapshot)
    }

    val topApps = remember(summary.byPackage) {
        summary.byPackage.values
            .filter { it.usedSeconds > 0 || it.limitSeconds != null }
            .sortedByDescending { it.usedSeconds }
            .take(8)
    }

    val syncLabel = when {
        !snapshot.isPaired -> "Modalità locale"
        snapshot.syncStatus.syncing -> "Sincronizzazione…"
        snapshot.syncStatus.lastError != null -> "Offline · coda attiva"
        else -> "Sincronizzato"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChildAvatar(name = config.childName, colorHex = config.avatarColorHex, size = 40.dp)
                        Column {
                            Text(
                                text = config.childName,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$syncLabel · Oggi",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (snapshot.syncStatus.lastError != null) ext.warning
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    AssistChip(
                        onClick = onToggleParentLock,
                        label = {
                            Text(
                                if (parentUnlocked) "Blocca" else "PIN",
                                maxLines = 1
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (parentUnlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                                contentDescription = if (parentUnlocked) "Area genitore sbloccata" else "Area genitore bloccata",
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
            // Banner permessi mancanti / revocati
            if (!permissions.allCoreGranted) {
                SurfaceCard(
                    modifier = Modifier.clickable(onClick = onOpenPermissions),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                "Permessi incompleti (${permissions.missingCoreLabels.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        },
                        supportingContent = {
                            Text(
                                "Mancano: ${permissions.missingCoreLabels.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = "Attenzione permessi",
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        trailingContent = {
                            StatusBadge(
                                text = "Sistema",
                                textColor = MaterialTheme.colorScheme.error,
                                backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            // Hero card con anello di utilizzo totale
            ElevatedHeroCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (downtimeActive) {
                        StatusBadge(
                            text = "Riposo attivo (${LimitEngine.formatMinutesOfDay(config.downtime.startMinutes)}–${LimitEngine.formatMinutesOfDay(config.downtime.endMinutes)})",
                            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }

                    val ringColor = when {
                        summary.globalBlocked -> MaterialTheme.colorScheme.error
                        summary.globalLimitSeconds != null && summary.globalRemainingSeconds != null &&
                            summary.globalRemainingSeconds <= config.warningThresholdMinutes * 60 -> ext.warning
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val subtitle = if (summary.globalLimitSeconds != null) {
                        "su ${LimitEngine.formatDuration(summary.globalLimitSeconds)}\ntotale dispositivi"
                    } else {
                        "totale oggi\ntutti i dispositivi"
                    }

                    UsageRing(
                        usedSeconds = summary.totalSeconds,
                        limitSeconds = summary.globalLimitSeconds,
                        accentColor = ringColor,
                        centerTitle = LimitEngine.formatDuration(summary.totalSeconds),
                        centerSubtitle = subtitle
                    )

                    if (summary.globalLimitSeconds != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (summary.globalBlocked) "Limite totale raggiunto"
                                else "Restano ${LimitEngine.formatDuration(summary.globalRemainingSeconds ?: 0)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (summary.globalBlocked) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                            if (summary.globalExtraSeconds > 0) {
                                StatusBadge(
                                    text = "+${LimitEngine.formatDuration(summary.globalExtraSeconds)} extra",
                                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { onRequestExtraTime(ExtraTimeTarget.Global, "Totale tutti i dispositivi") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Tempo extra totale")
                        }
                    }
                }
            }

            // Card limite di QUESTO dispositivo (visibile quando è attivo un limite dispositivo)
            if (summary.currentDeviceLimitSeconds != null) {
                val devLimit = summary.currentDeviceLimitSeconds
                val devUsed = summary.currentDeviceUsedSeconds
                val devRemaining = summary.currentDeviceRemainingSeconds ?: 0
                val devProgress = if (devLimit <= 0) 1f else devUsed.toFloat() / devLimit.toFloat()
                val devWarning = !summary.currentDeviceBlocked && devRemaining <= config.warningThresholdMinutes * 60
                val devAccent = when {
                    summary.currentDeviceBlocked -> MaterialTheme.colorScheme.error
                    devWarning -> ext.warning
                    else -> MaterialTheme.colorScheme.primary
                }
                OutlinedSectionCard(
                    modifier = Modifier.clickable { onOpenDetail(StatsDestination.Device(snapshot.deviceId)) }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    "Questo dispositivo (${snapshot.deviceName})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "${LimitEngine.formatDuration(devUsed)} / ${LimitEngine.formatDuration(devLimit)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            when {
                                summary.currentDeviceBlocked -> StatusBadge(
                                    "Bloccato",
                                    MaterialTheme.colorScheme.onErrorContainer,
                                    MaterialTheme.colorScheme.errorContainer
                                )
                                devWarning -> StatusBadge(
                                    "Quasi finito",
                                    ext.onWarningContainer,
                                    ext.warningContainer
                                )
                                summary.currentDeviceExtraSeconds > 0 -> StatusBadge(
                                    "+${LimitEngine.formatDuration(summary.currentDeviceExtraSeconds)}",
                                    MaterialTheme.colorScheme.onPrimaryContainer,
                                    MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                        }
                        HorizontalUsageBar(progress = devProgress, color = devAccent)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (summary.currentDeviceBlocked) "Limite di questo dispositivo raggiunto"
                                else "Restano ${LimitEngine.formatDuration(devRemaining)} su questo dispositivo",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (summary.currentDeviceBlocked) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    onRequestExtraTime(ExtraTimeTarget.Device(snapshot.deviceId), snapshot.deviceName)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("+ Extra")
                            }
                        }
                    }
                }
            }

            // Categorie
            SectionHeader(title = "Categorie di oggi")

            if (summary.byCategory.isEmpty()) {
                SurfaceCard {
                    Text(
                        "Nessuna categoria configurata. Vai in Controlli per crearne una.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    summary.byCategory.values.forEach { cat ->
                        val accent = when {
                            !cat.enabled -> MaterialTheme.colorScheme.outline
                            cat.blocked -> MaterialTheme.colorScheme.error
                            cat.warning -> ext.warning
                            else -> parseHexColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                        }
                        val progress = when {
                            cat.limitSeconds == null -> if (cat.usedSeconds > 0) 0.15f else 0f
                            cat.limitSeconds <= 0 -> 1f
                            else -> cat.usedSeconds.toFloat() / cat.limitSeconds.toFloat()
                        }
                        SurfaceCard(
                            modifier = Modifier.clickable { onOpenDetail(StatsDestination.Category(cat.categoryId)) }
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            cat.name,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        val detail = when {
                                            !cat.enabled -> "Categoria in pausa (non bloccante)"
                                            cat.limitSeconds == null -> "${LimitEngine.formatDuration(cat.usedSeconds)} · Illimitato"
                                            else -> "${LimitEngine.formatDuration(cat.usedSeconds)} / ${LimitEngine.formatDuration(cat.limitSeconds)}"
                                        }
                                        Text(
                                            detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    when {
                                        !cat.enabled -> StatusBadge(
                                            "Disattiva",
                                            MaterialTheme.colorScheme.onSurfaceVariant,
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                        cat.blocked -> StatusBadge(
                                            "Bloccata",
                                            MaterialTheme.colorScheme.onErrorContainer,
                                            MaterialTheme.colorScheme.errorContainer
                                        )
                                        cat.warning -> StatusBadge(
                                            "Quasi finita",
                                            ext.onWarningContainer,
                                            ext.warningContainer
                                        )
                                        cat.extraSeconds > 0 -> StatusBadge(
                                            "+${LimitEngine.formatDuration(cat.extraSeconds)}",
                                            MaterialTheme.colorScheme.onPrimaryContainer,
                                            MaterialTheme.colorScheme.primaryContainer
                                        )
                                    }
                                }

                                if (cat.enabled && cat.limitSeconds != null) {
                                    HorizontalUsageBar(progress = progress, color = accent)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (cat.blocked) "Tutte le app della categoria sono bloccate"
                                            else "Restano ${LimitEngine.formatDuration(cat.remainingSeconds ?: 0)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (cat.blocked) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                onRequestExtraTime(ExtraTimeTarget.Category(cat.categoryId), cat.name)
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp)
                                        ) {
                                            Text("+ Extra")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Uso per app
            if (topApps.isNotEmpty()) {
                SectionHeader(title = "App usate oggi")
                SurfaceCard {
                    topApps.forEachIndexed { idx, appTotal ->
                        val label = remember(appTotal.packageName) { repo.getAppLabel(appTotal.packageName) }
                        val icon = remember(appTotal.packageName) { repo.getAppIconBitmap(appTotal.packageName) }
                        val catName = appTotal.categoryId?.let { summary.byCategory[it]?.name }
                        val supporting = listOfNotNull(
                            catName,
                            appTotal.limitSeconds?.let { "Limite ${LimitEngine.formatDuration(it)}" }
                        ).joinToString(" · ").ifEmpty { appTotal.packageName }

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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        LimitEngine.formatDuration(appTotal.usedSeconds),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (appTotal.blocked) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (appTotal.blocked) {
                                        Text(
                                            "Bloccata",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                        if (idx < topApps.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }

            // Statistiche e storico (7 / 30 giorni)
            SectionHeader(
                title = "Statistiche e storico",
                trailing = {
                    val options = listOf(7 to "7g", 30 to "30g")
                    SingleChoiceSegmentedButtonRow {
                        options.forEachIndexed { index, (days, label) ->
                            SegmentedButton(
                                selected = statsRange == days,
                                onClick = { statsRange = days },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                                colors = SegmentedButtonDefaults.colors(
                                    inactiveContainerColor = ext.cardContainer
                                ),
                                label = { Text(label) }
                            )
                        }
                    }
                }
            )
            if (statsReport.isLocalOnly || snapshot.syncStatus.lastError != null) {
                Text(
                    if (!snapshot.isPaired) "Dati locali (solo questo dispositivo)."
                    else "Modalità offline: mostrati gli ultimi dati sincronizzati.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SurfaceCard {
                Column(modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {
                    val chartEntries = statsReport.daysList.map { d ->
                        val lbl = StatsEngine.formatDayLabel(d.dayKey, statsReport.todayKey).let {
                            if (it == "Oggi") "Ogg" else if (it == "Ieri") "Ier" else d.dayKey.takeLast(2)
                        }
                        lbl to d.totalSeconds
                    }
                    PeriodBarChart(entries = chartEntries)
                }
                Spacer(Modifier.height(8.dp))
                val recentDays = statsReport.daysList.reversed().take(7)
                recentDays.forEachIndexed { idx, d ->
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    ListItem(
                        modifier = Modifier.clickable { onOpenDetail(StatsDestination.Day(d.dayKey)) },
                        headlineContent = {
                            Text(
                                StatsEngine.formatDayLabel(d.dayKey, statsReport.todayKey),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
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
                                    contentDescription = "Apri dettaglio giorno",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            // Dispositivi oggi
            val deviceRows = buildList {
                add(snapshot.deviceId to "${snapshot.deviceName} (questo)")
                snapshot.devices
                    .filter { it.deviceId != snapshot.deviceId }
                    .forEach { add(it.deviceId to it.deviceName) }
            }
            SectionHeader(title = "Dispositivi oggi")
            SurfaceCard {
                deviceRows.forEachIndexed { idx, (devId, devLabel) ->
                    val used = summary.byDeviceSeconds[devId] ?: 0
                    ListItem(
                        modifier = Modifier.clickable { onOpenDetail(StatsDestination.Device(devId)) },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        headlineContent = {
                            Text(devLabel, style = MaterialTheme.typography.bodyLarge)
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    LimitEngine.formatDuration(used),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowRight,
                                    contentDescription = "Apri dettaglio dispositivo",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    if (idx < deviceRows.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
            }

            // Scorciatoia gestione account/dispositivi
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
                            "Famiglia e sincronizzazione",
                            style = MaterialTheme.typography.titleSmall
                        )
                    },
                    supportingContent = {
                        val subtitle = if (!snapshot.isPaired) {
                            "Modalità locale. Tocca per creare o collegare una famiglia."
                        } else {
                            "Famiglia sincronizzata"
                        }
                        Text(subtitle, style = MaterialTheme.typography.bodySmall)
                    },
                    trailingContent = {
                        StatusBadge(
                            text = if (snapshot.isPaired) "Apri" else "Collega",
                            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

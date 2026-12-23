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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.sp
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
import it.mereu.tempofamiglia.ui.components.FamilyCard
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.PeriodBarChart
import it.mereu.tempofamiglia.ui.components.StatusPill
import it.mereu.tempofamiglia.ui.components.UsageRing
import it.mereu.tempofamiglia.ui.theme.TempoColors
import it.mereu.tempofamiglia.ui.theme.parseHexColor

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
    val downtimeActive = LimitEngine.isInDowntime(
        config.downtime,
        LocalStore.currentRomeDayOfWeek(),
        LocalStore.currentRomeMinuteOfDay()
    )
    var statsRange by remember { mutableIntStateOf(7) }
    val statsReport = remember(snapshot.cachedStatsReport, snapshot.localRecords, snapshot.deltas, statsRange, snapshot.todayDayKey) {
        repo.currentStatsReport(statsRange, snapshot)
    }

    val topApps = remember(summary.byPackage) {
        summary.byPackage.values
            .filter { it.usedSeconds > 0 || it.limitSeconds != null }
            .sortedByDescending { it.usedSeconds }
            .take(8)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header stile Family Link
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChildAvatar(name = config.childName, colorHex = config.avatarColorHex, size = 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = config.childName,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TempoColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val syncLabel = when {
                    !snapshot.isPaired -> "Modalità locale"
                    snapshot.syncStatus.syncing -> "Sincronizzazione…"
                    snapshot.syncStatus.lastError != null -> "Offline · coda attiva"
                    else -> "Sincronizzato"
                }
                Text(
                    text = "$syncLabel · Oggi",
                    fontSize = 12.sp,
                    color = if (snapshot.syncStatus.lastError != null) TempoColors.Warning else TempoColors.TextSecondary
                )
            }
            StatusPill(
                text = if (parentUnlocked) "Genitore" else "Sola lettura",
                textColor = if (parentUnlocked) TempoColors.Success else TempoColors.TextSecondary,
                backgroundColor = if (parentUnlocked) TempoColors.SuccessContainer else TempoColors.SurfaceTint
            )
            TextButton(onClick = onToggleParentLock) {
                Text(if (parentUnlocked) "Blocca" else "PIN", fontWeight = FontWeight.SemiBold)
            }
        }

        // Banner permessi mancanti / revocati
        if (!permissions.allCoreGranted) {
            FamilyCard(
                modifier = Modifier.clickable(onClick = onOpenPermissions),
                containerColor = TempoColors.DangerContainer.copy(alpha = 0.65f),
                borderColor = TempoColors.Danger.copy(alpha = 0.3f)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Permessi incompleti (${permissions.missingCoreLabels.size})",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = TempoColors.Danger
                        )
                        Text(
                            "Mancano: ${permissions.missingCoreLabels.joinToString(", ")}",
                            fontSize = 12.sp,
                            color = TempoColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusPill("Sistema", TempoColors.Danger, Color.White)
                }
            }
        }

        // Hero card con anello di utilizzo totale
        FamilyCard(containerColor = TempoColors.SurfaceVariant) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (downtimeActive) {
                    StatusPill(
                        text = "Riposo attivo (${LimitEngine.formatMinutesOfDay(config.downtime.startMinutes)}–${LimitEngine.formatMinutesOfDay(config.downtime.endMinutes)})",
                        textColor = TempoColors.OnPrimaryContainer,
                        backgroundColor = TempoColors.PrimaryContainer
                    )
                    Spacer(Modifier.height(10.dp))
                }

                val ringColor = when {
                    summary.globalBlocked -> TempoColors.Danger
                    summary.globalLimitSeconds != null && summary.globalRemainingSeconds != null &&
                        summary.globalRemainingSeconds <= config.warningThresholdMinutes * 60 -> TempoColors.Warning
                    else -> TempoColors.Primary
                }
                val subtitle = if (summary.globalLimitSeconds != null) {
                    "su ${LimitEngine.formatDuration(summary.globalLimitSeconds)}\ntotale tutti i dispositivi"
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
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (summary.globalBlocked) "Limite totale dispositivi raggiunto"
                            else "Restano ${LimitEngine.formatDuration(summary.globalRemainingSeconds ?: 0)}",
                            fontSize = 13.sp,
                            color = if (summary.globalBlocked) TempoColors.Danger else TempoColors.TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                        if (summary.globalExtraSeconds > 0) {
                            StatusPill(
                                "+${LimitEngine.formatDuration(summary.globalExtraSeconds)} extra",
                                TempoColors.Primary,
                                TempoColors.PrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onRequestExtraTime(ExtraTimeTarget.Global, "Totale tutti i dispositivi") },
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text("+ Tempo extra totale")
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
                summary.currentDeviceBlocked -> TempoColors.Danger
                devWarning -> TempoColors.Warning
                else -> TempoColors.Primary
            }
            FamilyCard(modifier = Modifier.clickable { onOpenDetail(StatsDestination.Device(snapshot.deviceId)) }) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Questo dispositivo (${snapshot.deviceName})",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TempoColors.TextPrimary
                            )
                            Text(
                                "${LimitEngine.formatDuration(devUsed)} / ${LimitEngine.formatDuration(devLimit)}",
                                fontSize = 13.sp,
                                color = TempoColors.TextSecondary
                            )
                        }
                        when {
                            summary.currentDeviceBlocked -> StatusPill("Bloccato", TempoColors.Danger, TempoColors.DangerContainer)
                            devWarning -> StatusPill("Quasi finito", TempoColors.Warning, TempoColors.WarningContainer)
                            summary.currentDeviceExtraSeconds > 0 -> StatusPill("+${LimitEngine.formatDuration(summary.currentDeviceExtraSeconds)}", TempoColors.Primary, TempoColors.PrimaryContainer)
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
                            fontSize = 12.sp,
                            color = if (summary.currentDeviceBlocked) TempoColors.Danger else TempoColors.TextSecondary
                        )
                        TextButton(onClick = { onRequestExtraTime(ExtraTimeTarget.Device(snapshot.deviceId), snapshot.deviceName) }) {
                            Text("+15m / extra", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Categorie
        Text(
            "Categorie di oggi",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = TempoColors.TextPrimary,
            modifier = Modifier.padding(top = 4.dp)
        )

        if (summary.byCategory.isEmpty()) {
            FamilyCard {
                Text(
                    "Nessuna categoria configurata. Vai in Controlli per crearne una.",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 13.sp,
                    color = TempoColors.TextSecondary
                )
            }
        } else {
            summary.byCategory.values.forEach { cat ->
                val accent = when {
                    !cat.enabled -> TempoColors.TextTertiary
                    cat.blocked -> TempoColors.Danger
                    cat.warning -> TempoColors.Warning
                    else -> parseHexColor(cat.colorHex, TempoColors.Primary)
                }
                val progress = when {
                    cat.limitSeconds == null -> if (cat.usedSeconds > 0) 0.15f else 0f
                    cat.limitSeconds <= 0 -> 1f
                    else -> cat.usedSeconds.toFloat() / cat.limitSeconds.toFloat()
                }
                FamilyCard(modifier = Modifier.clickable { onOpenDetail(StatsDestination.Category(cat.categoryId)) }) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CategoryIconBadge(iconKey = cat.icon, colorHex = cat.colorHex)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TempoColors.TextPrimary)
                                val detail = when {
                                    !cat.enabled -> "Categoria in pausa (non bloccante)"
                                    cat.limitSeconds == null -> "${LimitEngine.formatDuration(cat.usedSeconds)} · Illimitato"
                                    else -> "${LimitEngine.formatDuration(cat.usedSeconds)} / ${LimitEngine.formatDuration(cat.limitSeconds)}"
                                }
                                Text(detail, fontSize = 13.sp, color = TempoColors.TextSecondary)
                            }
                            when {
                                !cat.enabled -> StatusPill("Disattiva", TempoColors.TextSecondary, TempoColors.SurfaceTint)
                                cat.blocked -> StatusPill("Bloccata", TempoColors.Danger, TempoColors.DangerContainer)
                                cat.warning -> StatusPill("Quasi finita", TempoColors.Warning, TempoColors.WarningContainer)
                                cat.extraSeconds > 0 -> StatusPill("+${LimitEngine.formatDuration(cat.extraSeconds)}", TempoColors.Primary, TempoColors.PrimaryContainer)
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
                                    fontSize = 12.sp,
                                    color = if (cat.blocked) TempoColors.Danger else TempoColors.TextSecondary
                                )
                                TextButton(onClick = { onRequestExtraTime(ExtraTimeTarget.Category(cat.categoryId), cat.name) }) {
                                    Text("+15m / extra", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Uso per app
        if (topApps.isNotEmpty()) {
            Text(
                "App usate oggi",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = TempoColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
            FamilyCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    topApps.forEach { appTotal ->
                        val label = remember(appTotal.packageName) { repo.getAppLabel(appTotal.packageName) }
                        val icon = remember(appTotal.packageName) { repo.getAppIconBitmap(appTotal.packageName) }
                        val catName = appTotal.categoryId?.let { summary.byCategory[it]?.name }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDetail(StatsDestination.App(appTotal.packageName)) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(bitmap = icon, label = label, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(
                                        catName,
                                        appTotal.limitSeconds?.let { "Limite ${LimitEngine.formatDuration(it)}" }
                                    ).joinToString(" · ").ifEmpty { appTotal.packageName },
                                    fontSize = 11.sp,
                                    color = TempoColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    LimitEngine.formatDuration(appTotal.usedSeconds),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (appTotal.blocked) TempoColors.Danger else TempoColors.TextPrimary
                                )
                                if (appTotal.blocked) {
                                    Text("Bloccata", fontSize = 10.sp, color = TempoColors.Danger)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Statistiche e storico (7 / 30 giorni, ogni giorno è toccabile)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Statistiche e storico", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TempoColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = statsRange == 7, onClick = { statsRange = 7 }, label = { Text("7g", fontSize = 11.sp) })
                FilterChip(selected = statsRange == 30, onClick = { statsRange = 30 }, label = { Text("30g", fontSize = 11.sp) })
            }
        }
        if (statsReport.isLocalOnly || snapshot.syncStatus.lastError != null) {
            Text(
                if (!snapshot.isPaired) "Dati locali (solo questo dispositivo)."
                else "Modalità offline: mostrati gli ultimi dati sincronizzati.",
                fontSize = 11.sp,
                color = TempoColors.TextSecondary
            )
        }
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val chartEntries = statsReport.daysList.map { d ->
                    val lbl = StatsEngine.formatDayLabel(d.dayKey, statsReport.todayKey).let {
                        if (it == "Oggi") "Ogg" else if (it == "Ieri") "Ier" else d.dayKey.takeLast(2)
                    }
                    lbl to d.totalSeconds
                }
                PeriodBarChart(entries = chartEntries)

                val recentDays = statsReport.daysList.reversed().take(7)
                recentDays.forEach { d ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDetail(StatsDestination.Day(d.dayKey)) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            StatsEngine.formatDayLabel(d.dayKey, statsReport.todayKey),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TempoColors.TextPrimary
                        )
                        Text(
                            "${LimitEngine.formatDuration(d.totalSeconds)}  ›",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TempoColors.Primary
                        )
                    }
                }
            }
        }

        // Dispositivi oggi (toccabili per dettaglio)
        val deviceRows = buildList {
            add(snapshot.deviceId to "${snapshot.deviceName} (questo)")
            snapshot.devices
                .filter { it.deviceId != snapshot.deviceId }
                .forEach { add(it.deviceId to it.deviceName) }
        }
        Text("Dispositivi oggi", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TempoColors.TextPrimary)
        FamilyCard {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                deviceRows.forEach { (devId, devLabel) ->
                    val used = summary.byDeviceSeconds[devId] ?: 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDetail(StatsDestination.Device(devId)) }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(devLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${LimitEngine.formatDuration(used)}  ›", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TempoColors.Primary)
                    }
                }
            }
        }

        // Scorciatoia gestione account/dispositivi
        FamilyCard(modifier = Modifier.clickable(onClick = onNavigateDevices)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Account e sincronizzazione", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    val subtitle = if (!snapshot.isPaired) {
                        "Modalità locale. Tocca per collegare l'email."
                    } else {
                        snapshot.accountEmail.ifBlank { "Sincronizzato" }
                    }
                    Text(subtitle, fontSize = 12.sp, color = TempoColors.TextSecondary)
                }
                StatusPill(
                    if (snapshot.isPaired) "Apri" else "Accedi",
                    TempoColors.Primary,
                    TempoColors.PrimaryContainer
                )
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

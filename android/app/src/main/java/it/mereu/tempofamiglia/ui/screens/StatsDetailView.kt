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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.DailySummary
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.ui.components.AppIconImage
import it.mereu.tempofamiglia.ui.components.CategoryIconBadge
import it.mereu.tempofamiglia.ui.components.FamilyCard
import it.mereu.tempofamiglia.ui.components.HorizontalUsageBar
import it.mereu.tempofamiglia.ui.components.PeriodBarChart
import it.mereu.tempofamiglia.ui.components.StatusPill
import it.mereu.tempofamiglia.ui.theme.TempoColors
import it.mereu.tempofamiglia.ui.theme.parseHexColor

sealed class StatsDestination {
    data class Category(val categoryId: String) : StatsDestination()
    data class Device(val deviceId: String) : StatsDestination()
    data class Day(val dayKey: String) : StatsDestination()
    data class App(val packageName: String) : StatsDestination()
}

@Composable
fun StatsDetailView(
    destination: StatsDestination,
    repo: AppRepository,
    snapshot: StoreSnapshot,
    summary: DailySummary,
    onBack: () -> Unit,
    onNavigate: (StatsDestination) -> Unit
) {
    var rangeDays by remember { mutableIntStateOf(7) }
    val report = remember(snapshot.cachedStatsReport, snapshot.localRecords, snapshot.deltas, rangeDays, snapshot.todayDayKey) {
        repo.currentStatsReport(rangeDays, snapshot)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) {
                Text("← Indietro", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            if (report.isLocalOnly) {
                StatusPill("Dati locali", TempoColors.TextSecondary, TempoColors.SurfaceTint)
            }
        }

        if (destination !is StatsDestination.Day) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = rangeDays == 7, onClick = { rangeDays = 7 }, label = { Text("7 giorni") })
                FilterChip(selected = rangeDays == 30, onClick = { rangeDays = 30 }, label = { Text("30 giorni") })
            }
        }

        when (destination) {
            is StatsDestination.Category -> {
                val catTotal = summary.byCategory[destination.categoryId]
                val catRule = snapshot.config.categories.firstOrNull { it.id == destination.categoryId }
                val catStats = report.byCategory[destination.categoryId]
                val title = catTotal?.name ?: catRule?.name ?: catStats?.name ?: destination.categoryId

                FamilyCard(containerColor = TempoColors.SurfaceVariant) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryIconBadge(
                            iconKey = catRule?.icon ?: "other",
                            colorHex = catRule?.colorHex ?: "#1A73E8",
                            size = 48.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            val todayText = if (catTotal?.limitSeconds != null) {
                                "Oggi: ${LimitEngine.formatDuration(catTotal.usedSeconds)} / ${LimitEngine.formatDuration(catTotal.limitSeconds)}"
                            } else {
                                "Oggi: ${LimitEngine.formatDuration(catTotal?.usedSeconds ?: 0)}"
                            }
                            Text(todayText, fontSize = 13.sp, color = TempoColors.TextSecondary)
                            Text(
                                "Totale ${rangeDays}g: ${LimitEngine.formatDuration(catStats?.totalSeconds ?: 0)}",
                                fontSize = 12.sp,
                                color = TempoColors.Primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Grafico giornaliero
                Text("Andamento ultimi $rangeDays giorni", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                FamilyCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val chartData = report.daysList.map { d ->
                            val lbl = StatsEngine.formatDayLabel(d.dayKey, report.todayKey).let {
                                if (it == "Oggi") "Ogg" else if (it == "Ieri") "Ier" else d.dayKey.takeLast(2)
                            }
                            lbl to (catStats?.byDay?.get(d.dayKey) ?: d.byCategory[destination.categoryId] ?: 0)
                        }
                        PeriodBarChart(entries = chartData)
                    }
                }

                // Ripartizione per dispositivo
                val devEntries = (catStats?.byDevice ?: emptyMap()).entries.sortedByDescending { it.value }
                if (devEntries.isNotEmpty()) {
                    Text("Per dispositivo (${rangeDays}g)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FamilyCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val maxDev = devEntries.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
                            devEntries.forEach { (devId, secs) ->
                                val devName = report.byDevice[devId]?.deviceName
                                    ?: snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName
                                    ?: if (devId == snapshot.deviceId) snapshot.deviceName else devId
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onNavigate(StatsDestination.Device(devId)) }
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(devName, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    HorizontalUsageBar(secs.toFloat() / maxDev.toFloat(), TempoColors.Primary, 6.dp)
                                }
                            }
                        }
                    }
                }

                // App nella categoria
                val pkgs = ((catStats?.byPackage?.keys ?: emptySet()) + (catRule?.packages ?: emptyList())).distinct()
                Text("App in $title", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                FamilyCard {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (pkgs.isEmpty()) {
                            Text("Nessuna app registrata in questa categoria.", fontSize = 13.sp, color = TempoColors.TextSecondary)
                        } else {
                            pkgs.sortedByDescending { catStats?.byPackage?.get(it) ?: 0 }.forEach { pkg ->
                                val label = remember(pkg) { repo.getAppLabel(pkg) }
                                val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                val todayApp = summary.byPackage[pkg]?.usedSeconds ?: 0
                                val periodApp = catStats?.byPackage?.get(pkg) ?: 0
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onNavigate(StatsDestination.App(pkg)) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(icon, label, 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Oggi: ${LimitEngine.formatDuration(todayApp)}", fontSize = 11.sp, color = TempoColors.TextSecondary)
                                    }
                                    Text(LimitEngine.formatDuration(periodApp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            is StatsDestination.Device -> {
                val devStats = report.byDevice[destination.deviceId]
                val devName = devStats?.deviceName
                    ?: snapshot.devices.firstOrNull { it.deviceId == destination.deviceId }?.deviceName
                    ?: if (destination.deviceId == snapshot.deviceId) snapshot.deviceName else destination.deviceId
                val todayUsed = summary.byDeviceSeconds[destination.deviceId] ?: 0

                FamilyCard(containerColor = TempoColors.SurfaceVariant) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(devName, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Oggi: ${LimitEngine.formatDuration(todayUsed)}", fontSize = 13.sp, color = TempoColors.TextSecondary)
                        Text(
                            "Totale ${rangeDays}g: ${LimitEngine.formatDuration(devStats?.totalSeconds ?: 0)}",
                            fontSize = 12.sp,
                            color = TempoColors.Primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Text("Storico giornaliero (${rangeDays}g)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                FamilyCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val chartData = report.daysList.map { d ->
                            val lbl = StatsEngine.formatDayLabel(d.dayKey, report.todayKey).let {
                                if (it == "Oggi") "Ogg" else if (it == "Ieri") "Ier" else d.dayKey.takeLast(2)
                            }
                            lbl to (devStats?.byDay?.get(d.dayKey) ?: d.byDevice[destination.deviceId] ?: 0)
                        }
                        PeriodBarChart(entries = chartData)
                    }
                }

                val catEntries = (devStats?.byCategory ?: emptyMap()).entries.sortedByDescending { it.value }
                if (catEntries.isNotEmpty()) {
                    Text("Categorie su questo dispositivo (${rangeDays}g)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FamilyCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val maxC = catEntries.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
                            catEntries.forEach { (catId, secs) ->
                                val cRule = snapshot.config.categories.firstOrNull { it.id == catId }
                                val col = parseHexColor(cRule?.colorHex)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onNavigate(StatsDestination.Category(catId)) }
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(cRule?.name ?: report.byCategory[catId]?.name ?: catId, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    HorizontalUsageBar(secs.toFloat() / maxC.toFloat(), col, 6.dp)
                                }
                            }
                        }
                    }
                }

                val pkgEntries = (devStats?.byPackage ?: emptyMap()).entries.sortedByDescending { it.value }.take(12)
                if (pkgEntries.isNotEmpty()) {
                    Text("App più usate (${rangeDays}g)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FamilyCard {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            pkgEntries.forEach { (pkg, secs) ->
                                val label = remember(pkg) { repo.getAppLabel(pkg) }
                                val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onNavigate(StatsDestination.App(pkg)) },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(icon, label, 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            is StatsDestination.Day -> {
                val fullReport = remember(snapshot.cachedStatsReport, snapshot.localRecords, snapshot.deltas, snapshot.todayDayKey) {
                    repo.currentStatsReport(30, snapshot)
                }
                val dayEntry = fullReport.daysList.firstOrNull { it.dayKey == destination.dayKey }
                val dayTitle = "${StatsEngine.formatDayLabel(destination.dayKey, fullReport.todayKey)} (${destination.dayKey})"

                FamilyCard(containerColor = TempoColors.SurfaceVariant) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(dayTitle, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Totale: ${LimitEngine.formatDuration(dayEntry?.totalSeconds ?: 0)}",
                            fontSize = 14.sp,
                            color = TempoColors.Primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (dayEntry == null || dayEntry.totalSeconds == 0) {
                    FamilyCard {
                        Text("Nessun utilizzo registrato in questo giorno.", modifier = Modifier.padding(16.dp), fontSize = 13.sp, color = TempoColors.TextSecondary)
                    }
                } else {
                    if (dayEntry.byCategory.isNotEmpty()) {
                        Text("Categorie", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        FamilyCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                dayEntry.byCategory.entries.sortedByDescending { it.value }.forEach { (catId, secs) ->
                                    val cName = snapshot.config.categories.firstOrNull { it.id == catId }?.name
                                        ?: fullReport.byCategory[catId]?.name ?: catId
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { onNavigate(StatsDestination.Category(catId)) },
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cName, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    if (dayEntry.byDevice.isNotEmpty()) {
                        Text("Dispositivi", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        FamilyCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                dayEntry.byDevice.entries.sortedByDescending { it.value }.forEach { (devId, secs) ->
                                    val dName = fullReport.byDevice[devId]?.deviceName
                                        ?: snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName
                                        ?: if (devId == snapshot.deviceId) snapshot.deviceName else devId
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { onNavigate(StatsDestination.Device(devId)) },
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(dName, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    if (dayEntry.byPackage.isNotEmpty()) {
                        Text("App", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        FamilyCard {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                dayEntry.byPackage.entries.sortedByDescending { it.value }.forEach { (pkg, secs) ->
                                    val label = remember(pkg) { repo.getAppLabel(pkg) }
                                    val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { onNavigate(StatsDestination.App(pkg)) },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppIconImage(icon, label, 34.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is StatsDestination.App -> {
                val pkg = destination.packageName
                val label = remember(pkg) { repo.getAppLabel(pkg) }
                val icon = remember(pkg) { repo.getAppIconBitmap(pkg) }
                val pkgStats = report.byPackage[pkg]
                val todayUsed = summary.byPackage[pkg]?.usedSeconds ?: 0
                val resolved = LimitEngine.resolveCategoryStatus(snapshot.config, pkg)

                FamilyCard(containerColor = TempoColors.SurfaceVariant) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIconImage(icon, label, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(pkg, fontSize = 11.sp, color = TempoColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Oggi: ${LimitEngine.formatDuration(todayUsed)} · Totale ${rangeDays}g: ${LimitEngine.formatDuration(pkgStats?.totalSeconds ?: 0)}",
                                fontSize = 12.sp,
                                color = TempoColors.Primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (resolved.category != null) {
                    StatusPill(
                        "Categoria: ${resolved.category.name}",
                        parseHexColor(resolved.category.colorHex),
                        parseHexColor(resolved.category.colorHex).copy(alpha = 0.14f)
                    )
                }

                Text("Andamento ultimi $rangeDays giorni", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                FamilyCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val chartData = report.daysList.map { d ->
                            val lbl = StatsEngine.formatDayLabel(d.dayKey, report.todayKey).let {
                                if (it == "Oggi") "Ogg" else if (it == "Ieri") "Ier" else d.dayKey.takeLast(2)
                            }
                            lbl to (pkgStats?.byDay?.get(d.dayKey) ?: d.byPackage[pkg] ?: 0)
                        }
                        PeriodBarChart(entries = chartData)
                    }
                }

                val devEntries = (pkgStats?.byDevice ?: emptyMap()).entries.sortedByDescending { it.value }
                if (devEntries.isNotEmpty()) {
                    Text("Per dispositivo (${rangeDays}g)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FamilyCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            devEntries.forEach { (devId, secs) ->
                                val dName = report.byDevice[devId]?.deviceName
                                    ?: snapshot.devices.firstOrNull { it.deviceId == devId }?.deviceName
                                    ?: if (devId == snapshot.deviceId) snapshot.deviceName else devId
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { onNavigate(StatsDestination.Device(devId)) },
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(dName, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text(LimitEngine.formatDuration(secs), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }
}

package it.mereu.tempofamiglia.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.domain.ChartBucketPoint
import it.mereu.tempofamiglia.domain.ChartGranularity
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PeriodComparison
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsPeriod
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun StatsPeriodSelector(
    selected: StatsPeriod,
    onSelect: (StatsPeriod) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        StatsPeriod.DAYS_7 to stringResource(R.string.common_days_range_7),
        StatsPeriod.DAYS_30 to stringResource(R.string.common_days_range_30),
        StatsPeriod.DAYS_90 to stringResource(R.string.common_days_range_90),
        StatsPeriod.ALL to stringResource(R.string.common_period_all)
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (period, label) ->
            SegmentedButton(
                selected = selected == period,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    inactiveContainerColor = TempoTheme.extended.cardContainer,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurface
                ),
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

private fun formatCompactDuration(seconds: Int): String {
    if (seconds <= 0) return "0m"
    val totalMin = seconds / 60
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h == 0 && totalMin == 0 -> "<1m"
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h${m}"
    }
}

private fun formatAxisDuration(seconds: Int): String {
    if (seconds <= 0) return "0"
    if (seconds < 60) return "${seconds}s"
    val mins = seconds / 60
    val h = mins / 60
    val m = mins % 60
    return when {
        h == 0 -> "${mins}m"
        m == 0 -> "${h}h"
        else -> "${h}h${m}"
    }
}

private fun formatShortDate(dayKey: String): String {
    val d = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: return dayKey
    return "%02d/%02d".format(d.dayOfMonth, d.monthValue)
}

private fun formatChartXAxisLabel(
    context: android.content.Context,
    point: ChartBucketPoint,
    todayKey: String,
    totalPoints: Int
): String = when (point.granularity) {
    ChartGranularity.DAY -> if (totalPoints <= 7) {
        UiStrings.formatChartDayLabel(context, point.startDayKey, todayKey)
    } else {
        formatShortDate(point.startDayKey)
    }
    ChartGranularity.WEEK -> formatShortDate(point.startDayKey)
    ChartGranularity.MONTH -> {
        val d = runCatching { LocalDate.parse(point.startDayKey) }.getOrNull()
        if (d != null) "%02d/%02d".format(d.monthValue, d.year % 100) else point.startDayKey.take(7)
    }
}

private fun formatBucketHeaderLabel(
    context: android.content.Context,
    point: ChartBucketPoint,
    todayKey: String
): String = when (point.granularity) {
    ChartGranularity.DAY -> {
        val label = UiStrings.formatDayLabel(context, point.startDayKey, todayKey)
        val shortDate = formatShortDate(point.startDayKey)
        if (label == shortDate) label else "$label · $shortDate"
    }
    ChartGranularity.WEEK -> "${formatShortDate(point.startDayKey)} – ${formatShortDate(point.endDayKey)}"
    ChartGranularity.MONTH -> {
        val d = runCatching { LocalDate.parse(point.startDayKey) }.getOrNull()
        if (d != null) "%02d/%d".format(d.monthValue, d.year) else point.startDayKey.take(7)
    }
}

private fun formatDeltaBadge(comparison: PeriodComparison): String {
    val sign = when {
        comparison.deltaSeconds > 0 -> "+"
        comparison.deltaSeconds < 0 -> "-"
        else -> ""
    }
    val absDur = LimitEngine.formatDuration(abs(comparison.deltaSeconds))
    return if (comparison.deltaPercent != null) {
        val pctSign = if (comparison.deltaPercent > 0) "+" else ""
        "$pctSign${comparison.deltaPercent}% ($sign$absDur)"
    } else if (comparison.currentTotalSeconds > 0) {
        "+$absDur"
    } else {
        "0%"
    }
}

private fun indexForX(x: Float, width: Float, count: Int): Int {
    if (count <= 0 || width <= 0f) return 0
    val raw = ((x / width) * count).toInt()
    return raw.coerceIn(0, count - 1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveStatsChart(
    points: List<ChartBucketPoint>,
    todayKey: String,
    modifier: Modifier = Modifier,
    comparison: PeriodComparison? = null,
    compareEnabled: Boolean = false,
    onCompareToggle: ((Boolean) -> Unit)? = null,
    barColor: Color = MaterialTheme.colorScheme.primary,
    categoryColors: Map<String, Color> = emptyMap(),
    categoryNames: Map<String, String> = emptyMap(),
    deviceNames: Map<String, String> = emptyMap(),
    stackedByCategory: Boolean = false,
    showLegend: Boolean = false,
    onOpenDay: ((String) -> Unit)? = null,
    onOpenPeriodRange: ((String, String) -> Unit)? = null,
    onOpenCategory: ((String) -> Unit)? = null,
    onOpenDevice: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = TempoTheme.extended
    val primary = MaterialTheme.colorScheme.primary
    val compareLineColor = MaterialTheme.colorScheme.tertiary
    val avgLineColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
    val emptyBarColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val uncategorizedColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    val uncategorizedLabel = stringResource(R.string.stats_uncategorized)
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface

    if (points.isEmpty()) {
        Text(
            text = stringResource(R.string.chart_no_data),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 24.dp)
        )
        return
    }

    val totalSeconds = remember(points) { points.sumOf { it.totalSeconds } }
    val totalDaysCount = remember(points) { points.sumOf { it.dayCount }.coerceAtLeast(1) }
    val avgDailySeconds = totalSeconds / totalDaysCount
    val avgBucketSeconds = remember(points) {
        if (points.isEmpty()) 0 else totalSeconds / points.size
    }

    val defaultSelectedIdx = remember(points) {
        val lastActive = points.indexOfLast { it.totalSeconds > 0 }
        if (lastActive >= 0) lastActive else points.lastIndex
    }
    var selectedIndex by remember(points) { mutableIntStateOf(defaultSelectedIdx) }
    val safeSelectedIndex = selectedIndex.coerceIn(0, points.lastIndex)
    val selectedPoint = points[safeSelectedIndex]

    val rawMax = remember(points, compareEnabled) {
        val barMax = points.maxOfOrNull { it.totalSeconds } ?: 0
        val prevMax = if (compareEnabled) {
            points.maxOfOrNull { it.previousTotalSeconds ?: 0 } ?: 0
        } else 0
        maxOf(barMax, prevMax, avgBucketSeconds)
    }
    val yAxisMax = remember(rawMax) { StatsEngine.niceYAxisMaxSeconds(rawMax) }
    val showTopValues = points.size <= 7
    val xLabelIndices = remember(points) {
        if (points.size <= 7) {
            points.indices.toSet()
        } else {
            val step = ((points.size - 1) / 4f).coerceAtLeast(1f)
            buildSet {
                add(0)
                for (i in 1..3) add((i * step).toInt().coerceIn(0, points.lastIndex))
                add(points.lastIndex)
            }
        }
    }

    val stackedLegendEntries = remember(points, stackedByCategory, categoryColors) {
        if (!stackedByCategory) emptyList()
        else {
            val totals = mutableMapOf<String, Int>()
            points.forEach { pt ->
                pt.byCategory.forEach { (catId, secs) ->
                    if (secs > 0) totals[catId] = (totals[catId] ?: 0) + secs
                }
            }
            totals.entries.sortedByDescending { it.value }
        }
    }
    val sortedCategoryOrder = remember(stackedLegendEntries) {
        stackedLegendEntries.map { it.key }
    }

    val chartHintCd = stringResource(R.string.chart_scrub_hint)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // KPI header + compare toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = LimitEngine.formatDuration(totalSeconds),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(
                        R.string.chart_daily_average,
                        LimitEngine.formatDuration(avgDailySeconds)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (comparison != null && onCompareToggle != null) {
                FilterChip(
                    selected = compareEnabled,
                    onClick = { onCompareToggle(!compareEnabled) },
                    label = {
                        Text(
                            text = stringResource(R.string.chart_compare_toggle),
                            maxLines = 1
                        )
                    },
                    leadingIcon = if (compareEnabled) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    } else null
                )
            }
        }

        if (comparison != null && compareEnabled) {
            val deltaText = formatDeltaBadge(comparison)
            val (bgColor, fgColor) = when {
                comparison.deltaSeconds > 0 -> ext.warningContainer to ext.onWarningContainer
                comparison.deltaSeconds < 0 -> ext.successContainer to ext.onSuccessContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusBadge(
                    text = deltaText,
                    textColor = fgColor,
                    backgroundColor = bgColor
                )
                Text(
                    text = stringResource(
                        R.string.chart_vs_previous_total,
                        LimitEngine.formatDuration(comparison.previousTotalSeconds)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Main chart plot with Y-axis, gridlines, bars, comparison line, tap & scrub
        Column(modifier = Modifier.fillMaxWidth()) {
            if (showTopValues) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp, bottom = 4.dp)
                ) {
                    points.forEachIndexed { idx, pt ->
                        val isSel = idx == safeSelectedIndex
                        Text(
                            text = formatCompactDuration(pt.totalSeconds),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.sp
                            ),
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSel) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Y-Axis labels
                Column(
                    modifier = Modifier
                        .width(38.dp)
                        .fillMaxHeight()
                        .padding(end = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = formatAxisDuration(yAxisMax),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = formatAxisDuration(yAxisMax / 2),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                // Canvas plot area (separate pointerInput blocks for tap & horizontal scrub!)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp)
                        .semantics { contentDescription = chartHintCd }
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                selectedIndex = indexForX(offset.x, size.width.toFloat(), points.size)
                            }
                        }
                        .pointerInput(points) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    selectedIndex = indexForX(offset.x, size.width.toFloat(), points.size)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    selectedIndex = indexForX(change.position.x, size.width.toFloat(), points.size)
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val count = points.size
                        val slotW = w / count
                        val barW = (slotW * (if (count <= 7) 0.56f else if (count <= 16) 0.66f else 0.74f))
                            .coerceIn(3.dp.toPx(), 34.dp.toPx())
                        val gridStroke = 1.dp.toPx()
                        val dashGrid = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                        val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())

                        // Horizontal gridlines (0%, 50%, 100%)
                        drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), strokeWidth = gridStroke)
                        drawLine(gridColor, Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = gridStroke, pathEffect = dashGrid)
                        drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = gridStroke)

                        // Average reference line
                        if (avgBucketSeconds > 0 && yAxisMax > 0) {
                            val avgFrac = (avgBucketSeconds.toFloat() / yAxisMax.toFloat()).coerceIn(0f, 1f)
                            val avgY = h - h * avgFrac
                            drawLine(
                                color = avgLineColor,
                                start = Offset(0f, avgY),
                                end = Offset(w, avgY),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                            )
                        }

                        // Selected slot X-axis cursor position (no full-height ghost column)
                        val selCenterX = safeSelectedIndex * slotW + slotW / 2f
                        val selBorderColor = if (stackedByCategory) primary else onSurfaceColor.copy(alpha = 0.65f)

                        // Bars
                        points.forEachIndexed { idx, pt ->
                            val isSelected = idx == safeSelectedIndex
                            val alpha = if (isSelected) 1f else 0.52f
                            val x = idx * slotW + (slotW - barW) / 2f

                            if (pt.totalSeconds <= 0) {
                                val minH = 3.dp.toPx()
                                drawRoundRect(
                                    color = if (isSelected) primary.copy(alpha = 0.75f) else emptyBarColor,
                                    topLeft = Offset(x, h - minH),
                                    size = Size(barW, minH),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                )
                            } else {
                                val totalFrac = StatsEngine.barHeightFraction(pt.totalSeconds, yAxisMax)
                                val totalBarH = (h * totalFrac).coerceAtLeast(4.dp.toPx())
                                val topY = h - totalBarH

                                if (stackedByCategory && pt.byCategory.isNotEmpty()) {
                                    var curBottom = h
                                    var catSum = 0
                                    val presentCats = sortedCategoryOrder.filter { (pt.byCategory[it] ?: 0) > 0 } +
                                        pt.byCategory.keys.filter { it !in sortedCategoryOrder && (pt.byCategory[it] ?: 0) > 0 }

                                    presentCats.forEach { catId ->
                                        val segSecs = pt.byCategory[catId] ?: 0
                                        if (segSecs <= 0) return@forEach
                                        catSum += segSecs
                                        val segH = (segSecs.toFloat() / pt.totalSeconds.toFloat()) * totalBarH
                                        val fallbackSegColor = if (catId == StatsEngine.UNCATEGORIZED_CATEGORY_ID) uncategorizedColor else barColor
                                        val segColor = (categoryColors[catId] ?: fallbackSegColor).copy(alpha = alpha)
                                        drawRect(
                                            color = segColor,
                                            topLeft = Offset(x, (curBottom - segH).coerceAtLeast(topY)),
                                            size = Size(barW, segH.coerceAtLeast(1f))
                                        )
                                        curBottom -= segH
                                    }
                                    val remainder = (pt.totalSeconds - catSum).coerceAtLeast(0)
                                    if (remainder > 0 && curBottom > topY) {
                                        drawRect(
                                            color = uncategorizedColor.copy(alpha = alpha),
                                            topLeft = Offset(x, topY),
                                            size = Size(barW, (curBottom - topY).coerceAtLeast(1f))
                                        )
                                    }
                                } else {
                                    drawRoundRect(
                                        color = barColor.copy(alpha = alpha),
                                        topLeft = Offset(x, topY),
                                        size = Size(barW, totalBarH),
                                        cornerRadius = corner
                                    )
                                }

                                if (isSelected) {
                                    drawRoundRect(
                                        color = selBorderColor,
                                        topLeft = Offset(x - 1.dp.toPx(), topY - 1.dp.toPx()),
                                        size = Size(barW + 2.dp.toPx(), totalBarH + 2.dp.toPx()),
                                        cornerRadius = corner,
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                }
                            }
                        }

                        // Comparison dashed line + points
                        if (compareEnabled && points.any { it.previousTotalSeconds != null }) {
                            val linePath = Path()
                            var started = false
                            val lineCenters = mutableListOf<Offset>()
                            points.forEachIndexed { idx, pt ->
                                val prevSecs = pt.previousTotalSeconds ?: return@forEachIndexed
                                val frac = (prevSecs.toFloat() / yAxisMax.toFloat()).coerceIn(0f, 1f)
                                val cx = idx * slotW + slotW / 2f
                                val cy = h - h * frac
                                val offset = Offset(cx, cy)
                                lineCenters.add(offset)
                                if (!started) {
                                    linePath.moveTo(cx, cy)
                                    started = true
                                } else {
                                    linePath.lineTo(cx, cy)
                                }
                            }
                            if (lineCenters.size >= 2) {
                                drawPath(
                                    path = linePath,
                                    color = compareLineColor,
                                    style = Stroke(
                                        width = 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                                    )
                                )
                            }
                            val dotRadius = if (count <= 14) 3.5.dp.toPx() else 2.2.dp.toPx()
                            lineCenters.forEach { center ->
                                drawCircle(color = ext.cardContainer, radius = dotRadius + 1.5.dp.toPx(), center = center)
                                drawCircle(color = compareLineColor, radius = dotRadius, center = center)
                            }
                        }

                        // Small triangle/dot cursor on X-axis for selected slot
                        drawCircle(color = primary, radius = 3.dp.toPx(), center = Offset(selCenterX, h))
                    }
                }
            }

            // X-Axis labels
            if (points.size <= 7) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp, top = 6.dp)
                ) {
                    points.forEachIndexed { idx, pt ->
                        val isSel = idx == safeSelectedIndex
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = formatChartXAxisLabel(context, pt, todayKey, points.size),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 0.sp
                                ),
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSel) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible,
                                modifier = if (isSel) {
                                    Modifier
                                        .background(primary.copy(alpha = 0.12f), CircleShape)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                } else {
                                    Modifier.padding(vertical = 2.dp)
                                }
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    xLabelIndices.sorted().forEach { idx ->
                        val pt = points[idx]
                        val isSel = idx == safeSelectedIndex
                        Text(
                            text = formatChartXAxisLabel(context, pt, todayKey, points.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.sp
                            ),
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSel) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.chart_scrub_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        // Interactive selected point detail panel
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = ext.cardNestedContainer
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = { if (safeSelectedIndex > 0) selectedIndex = safeSelectedIndex - 1 },
                            enabled = safeSelectedIndex > 0,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.chart_prev_point_cd)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = formatBucketHeaderLabel(context, selectedPoint, todayKey),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedPoint.dayCount > 1) {
                                Text(
                                    text = stringResource(
                                        R.string.chart_bucket_meta,
                                        LimitEngine.formatDuration(selectedPoint.averageDailySeconds),
                                        selectedPoint.dayCount
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (safeSelectedIndex < points.lastIndex) selectedIndex = safeSelectedIndex + 1 },
                            enabled = safeSelectedIndex < points.lastIndex,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.chart_next_point_cd)
                            )
                        }
                    }
                    Text(
                        text = LimitEngine.formatDuration(selectedPoint.totalSeconds),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = primary
                    )
                }

                if (compareEnabled && selectedPoint.previousTotalSeconds != null) {
                    val pointCmp = StatsEngine.computeComparison(
                        currentSeconds = selectedPoint.totalSeconds,
                        previousSeconds = selectedPoint.previousTotalSeconds
                    )
                    Text(
                        text = stringResource(
                            R.string.chart_point_compare,
                            LimitEngine.formatDuration(selectedPoint.previousTotalSeconds),
                            formatDeltaBadge(pointCmp)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = compareLineColor,
                        fontWeight = FontWeight.Medium
                    )
                }

                val topCats = selectedPoint.byCategory.entries
                    .filter { it.value > 0 }
                    .sortedByDescending { it.value }
                    .take(3)
                if (topCats.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        topCats.forEach { (catId, secs) ->
                            val isUncat = catId == StatsEngine.UNCATEGORIZED_CATEGORY_ID
                            val cName = categoryNames[catId] ?: if (isUncat) uncategorizedLabel else catId
                            val cColor = categoryColors[catId] ?: if (isUncat) uncategorizedColor else primary
                            Surface(
                                shape = CircleShape,
                                color = ext.cardContainer,
                                modifier = if (onOpenCategory != null) {
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable { onOpenCategory(catId) }
                                } else Modifier
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(cColor)
                                    )
                                    Text(
                                        text = "$cName: ${LimitEngine.formatDuration(secs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                val topDevs = selectedPoint.byDevice.entries
                    .filter { it.value > 0 }
                    .sortedByDescending { it.value }
                    .take(2)
                if (topDevs.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        topDevs.forEach { (devId, secs) ->
                            val dName = deviceNames[devId] ?: devId
                            Surface(
                                shape = CircleShape,
                                color = ext.cardContainer,
                                modifier = if (onOpenDevice != null) {
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable { onOpenDevice(devId) }
                                } else Modifier
                            ) {
                                Text(
                                    text = "$dName: ${LimitEngine.formatDuration(secs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                if (selectedPoint.granularity == ChartGranularity.DAY && onOpenDay != null) {
                    TextButton(
                        onClick = { onOpenDay(selectedPoint.startDayKey) },
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.chart_open_day_detail))
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else if (selectedPoint.granularity != ChartGranularity.DAY && onOpenPeriodRange != null) {
                    TextButton(
                        onClick = { onOpenPeriodRange(selectedPoint.startDayKey, selectedPoint.endDayKey) },
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.chart_open_period_days))
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Legend (categories + average + comparison line)
        if (showLegend) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (stackedByCategory && stackedLegendEntries.isNotEmpty()) {
                    stackedLegendEntries.forEach { (catId, secs) ->
                        val isUncat = catId == StatsEngine.UNCATEGORIZED_CATEGORY_ID
                        val cName = categoryNames[catId] ?: if (isUncat) uncategorizedLabel else catId
                        val cColor = categoryColors[catId] ?: if (isUncat) uncategorizedColor else primary
                        val pct = if (totalSeconds > 0) ((secs * 100f) / totalSeconds).toInt() else 0
                        Row(
                            modifier = if (onOpenCategory != null) {
                                Modifier
                                    .clip(CircleShape)
                                    .clickable { onOpenCategory(catId) }
                                    .padding(vertical = 2.dp, horizontal = 4.dp)
                            } else Modifier,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(cColor)
                            )
                            Text(
                                text = "$cName ($pct%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (avgBucketSeconds > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(2.dp)
                                .background(avgLineColor)
                        )
                        Text(
                            text = stringResource(R.string.chart_legend_average),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (compareEnabled && comparison != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(2.dp)
                                .background(compareLineColor)
                        )
                        Text(
                            text = stringResource(R.string.chart_legend_previous),
                            style = MaterialTheme.typography.labelSmall,
                            color = compareLineColor
                        )
                    }
                }
            }
        }
    }
}

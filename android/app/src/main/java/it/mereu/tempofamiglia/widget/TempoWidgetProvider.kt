package it.mereu.tempofamiglia.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import it.mereu.tempofamiglia.MainActivity
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.LocalStore
import it.mereu.tempofamiglia.domain.WidgetFormatter
import it.mereu.tempofamiglia.domain.WidgetStatus
import it.mereu.tempofamiglia.ui.UiStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TempoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId, appWidgetManager.getAppWidgetOptions(widgetId))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateSingleWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    companion object {
        private val DEVICE_ROW_IDS = listOf(
            Quad(R.id.widget_dev_1, R.id.widget_dev_1_name, R.id.widget_dev_1_time, R.id.widget_dev_1_bar),
            Quad(R.id.widget_dev_2, R.id.widget_dev_2_name, R.id.widget_dev_2_time, R.id.widget_dev_2_bar),
            Quad(R.id.widget_dev_3, R.id.widget_dev_3_name, R.id.widget_dev_3_time, R.id.widget_dev_3_bar)
        )

        private val ROW_IDS = listOf(
            Quad(R.id.widget_row_1, R.id.widget_row_1_name, R.id.widget_row_1_time, R.id.widget_row_1_bar),
            Quad(R.id.widget_row_2, R.id.widget_row_2_name, R.id.widget_row_2_time, R.id.widget_row_2_bar),
            Quad(R.id.widget_row_3, R.id.widget_row_3_name, R.id.widget_row_3_time, R.id.widget_row_3_bar),
            Quad(R.id.widget_row_4, R.id.widget_row_4_name, R.id.widget_row_4_time, R.id.widget_row_4_bar)
        )

        private data class Quad(
            val container: Int,
            val name: Int,
            val time: Int,
            val bar: Int
        )

        fun refreshAll(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appContext)
                val cn = ComponentName(appContext, TempoWidgetProvider::class.java)
                val ids = mgr.getAppWidgetIds(cn)
                if (ids.isEmpty()) return
                for (id in ids) {
                    updateSingleWidget(appContext, mgr, id, mgr.getAppWidgetOptions(id))
                }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            options: Bundle?
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_tempo_famiglia)
            runCatching {
                val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)?.takeIf { it > 0 } ?: 250
                val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 140)?.takeIf { it > 0 } ?: 140
                val sizeTier = WidgetFormatter.resolveSizeTier(minWidthDp, minHeightDp)
                val wStrings = UiStrings.widgetStrings(context)

                val repo = AppRepository.get(context)
                val snap = repo.state.value
                val summary = repo.currentSummary(snap)
                val dayKey = LocalStore.currentRomeDayKey()
                val dayOfWeek = LocalStore.currentRomeDayOfWeek()
                val nowHm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                val model = WidgetFormatter.buildModel(
                    childName = snap.config.childName,
                    config = snap.config,
                    summary = summary,
                    isFirstRunCompleted = snap.isFirstRunCompleted,
                    isPaired = snap.isPaired,
                    isOffline = snap.syncStatus.lastError != null,
                    updatedTimeHm = nowHm,
                    deviceRole = snap.deviceRole,
                    strings = wStrings,
                    devices = snap.devices,
                    currentDeviceId = snap.deviceId,
                    currentDeviceName = snap.deviceName,
                    dayKey = dayKey,
                    dayOfWeek = dayOfWeek,
                    sizeTier = sizeTier
                )

                views.setTextViewText(R.id.widget_title, model.headerTitle)
                views.setTextViewText(R.id.widget_status, model.statusLabel)
                val statusColor = when (model.status) {
                    WidgetStatus.SYNCED -> context.getColor(R.color.widget_status_ok)
                    WidgetStatus.OFFLINE -> context.getColor(R.color.widget_status_warn)
                    else -> context.getColor(R.color.widget_accent)
                }
                views.setTextColor(R.id.widget_status, statusColor)

                if (!model.isConfigured) {
                    views.setTextViewText(R.id.widget_limits, model.limitsSummary)
                    views.setViewVisibility(R.id.widget_limits, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_section_total, View.GONE)
                    views.setViewVisibility(R.id.widget_section_devices, View.GONE)
                    views.setViewVisibility(R.id.widget_section_categories, View.GONE)
                } else {
                    views.setViewVisibility(R.id.widget_limits, View.GONE)

                    // Sezione 1: Tempo totale (sempre visibile)
                    views.setViewVisibility(R.id.widget_section_total, View.VISIBLE)
                    views.setTextViewText(R.id.widget_total_label, model.totalSection.title)
                    views.setTextViewText(R.id.widget_total_value, model.totalSection.valueLabel)
                    views.setProgressBar(R.id.widget_total_bar, 100, model.totalSection.progressPercent, false)
                    views.setTextViewText(R.id.widget_total_detail, model.totalSection.detailLabel)
                    val totalValueColor = when {
                        model.totalSection.isBlocked -> context.getColor(R.color.widget_status_error)
                        model.totalSection.isWarning -> context.getColor(R.color.widget_status_warn)
                        else -> context.getColor(R.color.widget_text_primary)
                    }
                    views.setTextColor(R.id.widget_total_value, totalValueColor)

                    // Sezione 2: Dispositivi (medio + grande)
                    if (model.showDevicesSection && model.deviceRows.isNotEmpty()) {
                        views.setViewVisibility(R.id.widget_section_devices, View.VISIBLE)
                        views.setTextViewText(R.id.widget_devices_header, context.getString(R.string.widget_section_devices))
                        DEVICE_ROW_IDS.forEachIndexed { idx, ids ->
                            val dev = model.deviceRows.getOrNull(idx)
                            if (dev != null) {
                                views.setViewVisibility(ids.container, View.VISIBLE)
                                views.setTextViewText(ids.name, dev.name)
                                views.setTextViewText(ids.time, dev.timeLabel)
                                views.setProgressBar(ids.bar, 100, dev.progressPercent, false)
                                val nameColor = if (dev.isCurrentDevice) {
                                    context.getColor(R.color.widget_accent)
                                } else {
                                    context.getColor(R.color.widget_text_primary)
                                }
                                val timeColor = when {
                                    dev.isBlocked -> context.getColor(R.color.widget_status_error)
                                    dev.isWarning -> context.getColor(R.color.widget_status_warn)
                                    else -> context.getColor(R.color.widget_text_secondary)
                                }
                                views.setTextColor(ids.name, nameColor)
                                views.setTextColor(ids.time, timeColor)
                            } else {
                                views.setViewVisibility(ids.container, View.GONE)
                            }
                        }
                        if (model.deviceOverflowCount > 0) {
                            val overflowText = context.resources.getQuantityString(
                                R.plurals.widget_more_devices,
                                model.deviceOverflowCount,
                                model.deviceOverflowCount
                            )
                            views.setTextViewText(R.id.widget_dev_overflow, overflowText)
                            views.setViewVisibility(R.id.widget_dev_overflow, View.VISIBLE)
                        } else {
                            views.setViewVisibility(R.id.widget_dev_overflow, View.GONE)
                        }
                    } else {
                        views.setViewVisibility(R.id.widget_section_devices, View.GONE)
                    }

                    // Sezione 3: Categorie (solo grande)
                    if (model.showCategoriesSection && model.rows.isNotEmpty()) {
                        views.setViewVisibility(R.id.widget_section_categories, View.VISIBLE)
                        views.setTextViewText(R.id.widget_categories_header, context.getString(R.string.widget_section_categories))
                        ROW_IDS.forEachIndexed { idx, ids ->
                            val row = model.rows.getOrNull(idx)
                            if (row != null) {
                                views.setViewVisibility(ids.container, View.VISIBLE)
                                views.setTextViewText(ids.name, row.name)
                                views.setTextViewText(ids.time, row.timeLabel)
                                views.setProgressBar(ids.bar, 100, row.progressPercent, false)
                                val timeColor = when {
                                    row.isBlocked -> context.getColor(R.color.widget_status_error)
                                    row.isWarning -> context.getColor(R.color.widget_status_warn)
                                    else -> context.getColor(R.color.widget_text_secondary)
                                }
                                views.setTextColor(ids.time, timeColor)
                            } else {
                                views.setViewVisibility(ids.container, View.GONE)
                            }
                        }
                        if (model.overflowCount > 0) {
                            val overflowText = context.resources.getQuantityString(
                                R.plurals.widget_more_categories,
                                model.overflowCount,
                                model.overflowCount
                            )
                            views.setTextViewText(R.id.widget_overflow, overflowText)
                            views.setViewVisibility(R.id.widget_overflow, View.VISIBLE)
                        } else {
                            views.setViewVisibility(R.id.widget_overflow, View.GONE)
                        }
                    } else {
                        views.setViewVisibility(R.id.widget_section_categories, View.GONE)
                    }
                }

                views.setTextViewText(R.id.widget_footer, model.footerText)
                views.setViewVisibility(R.id.widget_footer, if (minHeightDp < 85) View.GONE else View.VISIBLE)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            manager.updateAppWidget(widgetId, views)
        }
    }
}

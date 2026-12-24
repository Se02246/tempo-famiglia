package it.mereu.tempofamiglia.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import it.mereu.tempofamiglia.MainActivity
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.WidgetFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TempoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (widgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId)
        }
    }

    companion object {
        private val ROW_IDS = listOf(
            Quad(R.id.widget_row_1, R.id.widget_row_1_name, R.id.widget_row_1_time, R.id.widget_row_1_bar),
            Quad(R.id.widget_row_2, R.id.widget_row_2_name, R.id.widget_row_2_time, R.id.widget_row_2_bar),
            Quad(R.id.widget_row_3, R.id.widget_row_3_name, R.id.widget_row_3_time, R.id.widget_row_3_bar),
            Quad(R.id.widget_row_4, R.id.widget_row_4_name, R.id.widget_row_4_time, R.id.widget_row_4_bar)
        )

        private data class Quad(val container: Int, val name: Int, val time: Int, val bar: Int)

        fun refreshAll(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appContext)
                val cn = ComponentName(appContext, TempoWidgetProvider::class.java)
                val ids = mgr.getAppWidgetIds(cn)
                if (ids.isEmpty()) return
                for (id in ids) {
                    updateSingleWidget(appContext, mgr, id)
                }
            }
        }

        private fun updateSingleWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_tempo_famiglia)
            runCatching {
                val repo = AppRepository.get(context)
                val snap = repo.state.value
                val summary = repo.currentSummary(snap)
                val nowHm = SimpleDateFormat("HH:mm", Locale.ITALY).format(Date())
                val model = WidgetFormatter.buildModel(
                    childName = snap.config.childName,
                    config = snap.config,
                    summary = summary,
                    isFirstRunCompleted = snap.isFirstRunCompleted,
                    isPaired = snap.isPaired,
                    isOffline = snap.syncStatus.lastError != null,
                    updatedTimeHm = nowHm
                )

                views.setTextViewText(R.id.widget_title, model.headerTitle)
                views.setTextViewText(R.id.widget_status, model.statusLabel)
                val statusColor = when (model.statusLabel) {
                    "Sincronizzato" -> context.getColor(R.color.widget_status_ok)
                    "Offline" -> context.getColor(R.color.widget_status_warn)
                    else -> context.getColor(R.color.widget_accent)
                }
                views.setTextColor(R.id.widget_status, statusColor)

                if (model.limitsSummary.isNotBlank()) {
                    views.setTextViewText(R.id.widget_limits, model.limitsSummary)
                    views.setViewVisibility(R.id.widget_limits, View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.widget_limits, View.GONE)
                }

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
                    views.setTextViewText(R.id.widget_overflow, "+${model.overflowCount} altre categorie · tocca per aprire")
                    views.setViewVisibility(R.id.widget_overflow, View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.widget_overflow, View.GONE)
                }

                views.setTextViewText(R.id.widget_footer, model.footerText)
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

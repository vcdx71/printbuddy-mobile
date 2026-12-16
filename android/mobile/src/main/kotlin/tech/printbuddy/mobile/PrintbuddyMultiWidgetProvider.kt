package tech.printbuddy.mobile

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat

/**
 * Multi-printer home-screen widget (resizable) rendering the fleet state from
 * `HomeWidgetPreferences`: up to [MAX_ROWS] printer rows plus an overflow line,
 * or a compact 2x2 gauge summary at narrow widths. Tapping the card opens [MainActivity].
 */
class PrintbuddyMultiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val widgetData = context.getSharedPreferences(
            PrintbuddyWidgetProvider.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        appWidgetIds.forEach { id -> render(context, appWidgetManager, id, widgetData) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val widgetData = context.getSharedPreferences(
            PrintbuddyWidgetProvider.PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        render(context, appWidgetManager, appWidgetId, widgetData)
    }

    private fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
        widgetData: SharedPreferences,
    ) {
        val accentColor = ContextCompat.getColor(context, R.color.widget_accent)
        val title = widgetData.getString("multi_title", null)
            ?: context.getString(R.string.widget_multi_title)

        val views = RemoteViews(context.packageName, R.layout.bambuddy_multi_widget).apply {
            setTextViewText(R.id.widget_multi_title, title)
            setTextViewText(R.id.widget_multi_compact_title, title)
            setTextOrGone(R.id.widget_multi_count, widgetData.getString("multi_count", "") ?: "")

            val minWidthDp = appWidgetManager.getAppWidgetOptions(widgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val compact = minWidthDp in 1 until COMPACT_MAX_WIDTH_DP
            setViewVisibility(R.id.widget_multi_wide, visIf(!compact))
            setViewVisibility(R.id.widget_multi_compact, visIf(compact))

            if (compact) {
                renderCompact(context, widgetData, accentColor)
            } else {
                renderList(context, widgetData)
            }

            setOnClickPendingIntent(
                R.id.widget_multi_root,
                PrintbuddyWidgetProvider.launchMainActivityIntent(context),
            )
        }
        appWidgetManager.updateAppWidget(widgetId, views)
    }

    private fun RemoteViews.renderList(context: Context, data: SharedPreferences) {
        for (i in 0 until MAX_ROWS) {
            val rowId = ROW_IDS[i]
            val name = data.getString("multi_name_$i", null)
            if (name.isNullOrEmpty()) {
                setViewVisibility(rowId, View.GONE)
                continue
            }
            setViewVisibility(rowId, View.VISIBLE)
            val statusKey = data.getString("multi_status_$i", null) ?: "offline"
            val color = ContextCompat.getColor(
                context,
                PrintbuddyWidgetProvider.statusColorRes(statusKey),
            )
            setInt(DOT_IDS[i], "setColorFilter", color)
            setTextViewText(NAME_IDS[i], name)
            setTextOrGone(SUB_IDS[i], data.getString("multi_sub_$i", "") ?: "")

            val pct = data.getInt("multi_pct_$i", -1)
            if (pct >= 0) {
                setTextViewText(PCT_IDS[i], "$pct%")
                setTextColor(PCT_IDS[i], color)
                setViewVisibility(PCT_IDS[i], View.VISIBLE)
            } else {
                setViewVisibility(PCT_IDS[i], View.GONE)
            }
        }
        setTextOrGone(R.id.widget_multi_more, data.getString("multi_more", "") ?: "")
    }

    private fun RemoteViews.renderCompact(
        context: Context,
        data: SharedPreferences,
        accentColor: Int,
    ) {
        val printing = data.getInt("multi_printing", 0).coerceAtLeast(0)
        val total = data.getInt("multi_total", 0).coerceAtLeast(0)
        val ratio = if (total > 0) (printing * 100 / total).coerceIn(0, 100) else 0
        setImageViewBitmap(
            R.id.widget_multi_gauge,
            WidgetGauge.build(context, GAUGE_SIZE_DP, ratio, accentColor, printing > 0),
        )
        setTextViewText(R.id.widget_multi_gauge_count, printing.toString())
        setTextViewText(
            R.id.widget_multi_gauge_label,
            data.getString("multi_gauge_label", "") ?: "",
        )

        val neutral = ContextCompat.getColor(context, R.color.widget_status_idle)
        setInt(R.id.widget_multi_idle_dot, "setColorFilter", neutral)
        setInt(R.id.widget_multi_offline_dot, "setColorFilter", neutral)
        toggleTally(
            R.id.widget_multi_idle_label,
            R.id.widget_multi_idle_dot,
            data.getString("multi_idle_label", "") ?: "",
        )
        toggleTally(
            R.id.widget_multi_offline_label,
            R.id.widget_multi_offline_dot,
            data.getString("multi_offline_label", "") ?: "",
        )
    }

    private fun RemoteViews.toggleTally(labelId: Int, dotId: Int, text: String) {
        val show = text.isNotEmpty()
        setTextViewText(labelId, text)
        setViewVisibility(labelId, visIf(show))
        setViewVisibility(dotId, visIf(show))
    }

    private fun RemoteViews.setTextOrGone(viewId: Int, text: String) {
        if (text.isNotEmpty()) {
            setTextViewText(viewId, text)
            setViewVisibility(viewId, View.VISIBLE)
        } else {
            setViewVisibility(viewId, View.GONE)
        }
    }

    private fun visIf(show: Boolean): Int = if (show) View.VISIBLE else View.GONE

    companion object {
        const val MAX_ROWS = 3

        private const val COMPACT_MAX_WIDTH_DP = 190
        private const val GAUGE_SIZE_DP = 80

        private val ROW_IDS = intArrayOf(
            R.id.widget_multi_row_0,
            R.id.widget_multi_row_1,
            R.id.widget_multi_row_2,
        )
        private val DOT_IDS = intArrayOf(
            R.id.widget_multi_dot_0,
            R.id.widget_multi_dot_1,
            R.id.widget_multi_dot_2,
        )
        private val NAME_IDS = intArrayOf(
            R.id.widget_multi_name_0,
            R.id.widget_multi_name_1,
            R.id.widget_multi_name_2,
        )
        private val SUB_IDS = intArrayOf(
            R.id.widget_multi_sub_0,
            R.id.widget_multi_sub_1,
            R.id.widget_multi_sub_2,
        )
        private val PCT_IDS = intArrayOf(
            R.id.widget_multi_pct_0,
            R.id.widget_multi_pct_1,
            R.id.widget_multi_pct_2,
        )
    }
}

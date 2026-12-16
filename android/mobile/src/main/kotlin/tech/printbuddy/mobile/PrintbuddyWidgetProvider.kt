package tech.printbuddy.mobile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Home-screen widget (resizable, min 2x2) rendering the state of one printer
 * from `HomeWidgetPreferences` (preserved verbatim for upgrade continuity over
 * the Flutter build). At larger sizes it includes the current print thumbnail;
 * at 2x2 it swaps to a compact circular gauge. Tapping the card opens [MainActivity].
 */
class PrintbuddyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val widgetData = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        appWidgetIds.forEach { id -> render(context, appWidgetManager, id, widgetData) }
    }

    // Re-render on resize (edge drag) to switch between compact and wide layouts.
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val widgetData = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        render(context, appWidgetManager, appWidgetId, widgetData)
    }

    private fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
        widgetData: SharedPreferences,
    ) {
        val printerName = widgetData.getString("printer_name", null)
            ?: context.getString(R.string.app_name)
        val statusLabel = widgetData.getString("status_label", null) ?: ""
        val errorText = widgetData.getString("error_text", null) ?: ""
        val printName = widgetData.getString("print_name", null) ?: ""
        val statusKey = widgetData.getString("status_key", null) ?: "offline"
        val eta = widgetData.getString("eta", null) ?: ""
        val layers = widgetData.getString("layers", null) ?: ""
        val coverPath = widgetData.getString("cover_path", null) ?: ""
        val progress = widgetData.getInt("progress", 0).coerceIn(0, 100)
        val printing = widgetData.getBoolean("printing", false)

        val statusColor = ContextCompat.getColor(context, statusColorRes(statusKey))

        val views = RemoteViews(context.packageName, R.layout.bambuddy_widget).apply {
            setTextViewText(R.id.widget_printer_name, printerName)
            setTextViewText(R.id.widget_status_label, statusLabel)
            setTextColor(R.id.widget_status_label, statusColor)
            setInt(R.id.widget_status_dot, "setColorFilter", statusColor)
            setInt(R.id.widget_accent_line, "setBackgroundColor", statusColor)
            setInt(R.id.widget_status_label, "setBackgroundResource", chipRes(statusKey))

            // HMS error wins the central band so the full message can wrap.
            val showError = statusKey == "error" && errorText.isNotEmpty()
            setViewVisibility(R.id.widget_file_row, visIf(!showError && printName.isNotEmpty()))
            setTextViewText(R.id.widget_print_name, printName)

            if (showError) {
                setTextViewText(R.id.widget_error_text, errorText)
                setTextColor(R.id.widget_error_text, statusColor)
                setViewVisibility(R.id.widget_error_text, View.VISIBLE)
            } else {
                setViewVisibility(R.id.widget_error_text, View.GONE)
            }

            val showQuip = !showError && (statusKey == "idle" || statusKey == "offline")
            if (showQuip) {
                setTextViewText(R.id.widget_quip, randomQuip(context))
                setViewVisibility(R.id.widget_quip, View.VISIBLE)
            } else {
                setViewVisibility(R.id.widget_quip, View.GONE)
            }

            setTextOrGone(R.id.widget_eta, eta)
            setViewVisibility(R.id.widget_eta_icon, visIf(eta.isNotEmpty()))
            setTextOrGone(R.id.widget_layers, layers)
            setViewVisibility(R.id.widget_layers_icon, visIf(layers.isNotEmpty()))
            setViewVisibility(R.id.widget_meta_row, visIf(eta.isNotEmpty() || layers.isNotEmpty()))

            if (printing) {
                setViewVisibility(R.id.widget_progress_row, View.VISIBLE)
                setProgressBar(R.id.widget_progress, 100, progress, false)
                setTextViewText(R.id.widget_progress_text, "$progress%")
            } else {
                setViewVisibility(R.id.widget_progress_row, View.GONE)
            }

            val bitmap = if (coverPath.isNotEmpty()) decodeCover(coverPath) else null
            when {
                bitmap != null -> {
                    setImageViewBitmap(R.id.widget_thumbnail, bitmap)
                    setViewVisibility(R.id.widget_thumbnail, View.VISIBLE)
                }
                printing -> {
                    setImageViewResource(
                        R.id.widget_thumbnail,
                        R.drawable.widget_cover_placeholder,
                    )
                    setViewVisibility(R.id.widget_thumbnail, View.VISIBLE)
                }
                else -> setViewVisibility(R.id.widget_thumbnail, View.GONE)
            }

            // Gate compact 2x2 mode on MIN_WIDTH (never MIN_HEIGHT, which understates in portrait).
            val minWidthDp = appWidgetManager.getAppWidgetOptions(widgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val compact = minWidthDp in 1 until COMPACT_MAX_WIDTH_DP
            setViewVisibility(R.id.widget_wide, visIf(!compact))
            setViewVisibility(R.id.widget_compact, visIf(compact))
            if (compact) {
                setInt(R.id.widget_compact_dot, "setColorFilter", statusColor)
                setTextViewText(R.id.widget_compact_name, printerName)
                setImageViewBitmap(
                    R.id.widget_gauge,
                    WidgetGauge.build(context, GAUGE_SIZE_DP, progress, statusColor, printing),
                )
                if (printing) {
                    setViewVisibility(R.id.widget_gauge_pct, View.VISIBLE)
                    setTextViewText(R.id.widget_gauge_pct, "$progress%")
                    setViewVisibility(R.id.widget_gauge_sub, View.GONE)
                    setTextOrGone(R.id.widget_compact_eta, eta)
                } else {
                    setViewVisibility(R.id.widget_gauge_pct, View.GONE)
                    setTextViewText(R.id.widget_gauge_sub, statusLabel)
                    setTextColor(R.id.widget_gauge_sub, statusColor)
                    setViewVisibility(R.id.widget_gauge_sub, View.VISIBLE)
                    setViewVisibility(R.id.widget_compact_eta, View.GONE)
                }
            }

            setOnClickPendingIntent(R.id.widget_root, launchMainActivityIntent(context))
        }
        appWidgetManager.updateAppWidget(widgetId, views)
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

    /**
     * Decodes the cover image downsampled to <= 512 px (RemoteViews IPC budget)
     * and crops the central ~83% ([COVER_ZOOM]) to trim empty render margins.
     */
    private fun decodeCover(path: String): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val widest = maxOf(bounds.outWidth, bounds.outHeight)
            if (widest <= 0) return null
            var sample = 1
            while (widest / sample > MAX_COVER_PX) sample *= 2
            val full = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val cropped = zoomCrop(full, COVER_ZOOM)
            if (cropped !== full) full.recycle()
            cropped
        } catch (_: Exception) {
            null
        }
    }

    private fun zoomCrop(src: Bitmap, zoom: Float): Bitmap {
        if (zoom <= 1f) return src
        val w = (src.width / zoom).toInt().coerceIn(1, src.width)
        val h = (src.height / zoom).toInt().coerceIn(1, src.height)
        val x = (src.width - w) / 2
        val y = (src.height - h) / 2
        return Bitmap.createBitmap(src, x, y, w, h)
    }

    /** Indexed by a 15-minute window so the quip stays stable across frequent refreshes. */
    private fun randomQuip(context: Context): String {
        val quips = context.resources.getStringArray(R.array.widget_idle_quips)
        if (quips.isEmpty()) return ""
        val bucket = (System.currentTimeMillis() / (15 * 60 * 1000L)).coerceAtLeast(0L)
        return quips[(bucket % quips.size).toInt()]
    }

    private fun chipRes(key: String): Int = when (key) {
        "printing" -> R.drawable.widget_chip_printing
        "paused" -> R.drawable.widget_chip_paused
        "finished" -> R.drawable.widget_chip_finished
        "failed", "error" -> R.drawable.widget_chip_failed
        "idle" -> R.drawable.widget_chip_idle
        else -> R.drawable.widget_chip_offline
    }

    companion object {
        const val PREFS_NAME = "HomeWidgetPreferences"

        private const val MAX_COVER_PX = 512
        private const val COVER_ZOOM = 1.2f
        private const val COMPACT_MAX_WIDTH_DP = 190
        private const val GAUGE_SIZE_DP = 86

        internal fun statusColorRes(key: String): Int = when (key) {
            "printing" -> R.color.widget_status_printing
            "paused" -> R.color.widget_status_paused
            "finished" -> R.color.widget_status_finished
            "failed" -> R.color.widget_status_failed
            "error" -> R.color.widget_status_error
            "idle" -> R.color.widget_status_idle
            else -> R.color.widget_status_offline
        }

        internal fun launchMainActivityIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            return PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}

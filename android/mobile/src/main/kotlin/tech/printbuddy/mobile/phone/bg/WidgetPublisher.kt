package tech.printbuddy.mobile.phone.bg

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.text.format.DateFormat
import tech.printbuddy.mobile.PrintbuddyMultiWidgetProvider
import tech.printbuddy.mobile.PrintbuddyWidgetProvider
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils

/**
 * Standalone snapshot describing one printer for home-screen widgets, keeping
 * [WidgetPublisher] decoupled from the model layer.
 */
data class WidgetPrinterData(
    val id: Int,
    val name: String,
    val statusKey: String,
    val statusLabel: String? = null,
    val printName: String = "",
    val errorText: String = "",
    val progress: Int = 0,
    val isPrinting: Boolean = statusKey == WidgetPublisher.STATUS_PRINTING ||
        statusKey == WidgetPublisher.STATUS_PAUSED,
    val isConnected: Boolean = statusKey != WidgetPublisher.STATUS_OFFLINE,
    val remainingMinutes: Int? = null,
    val layerNum: Int? = null,
    val totalLayers: Int? = null,
    val coverPath: String = "",
)

/**
 * Writes the exact `HomeWidgetPreferences` keys consumed by
 * [PrintbuddyWidgetProvider] and [PrintbuddyMultiWidgetProvider] and broadcasts
 * `ACTION_APPWIDGET_UPDATE` when visible widget data changes.
 */
object WidgetPublisher {
    const val STATUS_PRINTING = "printing"
    const val STATUS_PAUSED = "paused"
    const val STATUS_FINISHED = "finished"
    const val STATUS_FAILED = "failed"
    const val STATUS_ERROR = "error"
    const val STATUS_IDLE = "idle"
    const val STATUS_OFFLINE = "offline"

    private val lock = Any()
    private var lastSingle: Map<String, Any>? = null
    private var lastMulti: Map<String, Any>? = null

    /**
     * Persists the latest [printers] snapshot for both widgets and requests a
     * redraw for any widget whose rendered key/value payload changed (or both
     * when [force] is `true`).
     */
    fun publish(
        context: Context,
        printers: List<WidgetPrinterData>,
        force: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val app = context.applicationContext
        val is24Hour = DateFormat.is24HourFormat(app)
        val singlePayload = buildSinglePayload(app, printers, is24Hour, nowMillis)
        val multiPayload = buildMultiPayload(app, printers)

        val updateSingle: Boolean
        val updateMulti: Boolean
        synchronized(lock) {
            updateSingle = force || singlePayload != lastSingle
            updateMulti = force || multiPayload != lastMulti
            if (!updateSingle && !updateMulti) return
            val editor = app.getSharedPreferences(
                PrintbuddyWidgetProvider.PREFS_NAME,
                Context.MODE_PRIVATE,
            ).edit()
            if (updateSingle) {
                editor.putAll(singlePayload)
                lastSingle = singlePayload
            }
            if (updateMulti) {
                editor.putAll(multiPayload)
                lastMulti = multiPayload
            }
            editor.apply()
        }

        if (updateSingle) broadcastUpdate(app, PrintbuddyWidgetProvider::class.java)
        if (updateMulti) broadcastUpdate(app, PrintbuddyMultiWidgetProvider::class.java)
    }

    /** Clears both widgets to the empty/offline state (e.g. after switching servers). */
    fun clear(context: Context) {
        synchronized(lock) {
            lastSingle = null
            lastMulti = null
        }
        publish(context, emptyList(), force = true)
    }

    private fun buildSinglePayload(
        context: Context,
        printers: List<WidgetPrinterData>,
        is24Hour: Boolean,
        nowMillis: Long,
    ): Map<String, Any> {
        val picked = selectSingle(printers)
            ?: return mapOf(
                "status_key" to STATUS_OFFLINE,
                "printer_name" to context.getString(R.string.widget_no_printer),
                "print_name" to "",
                "status_label" to context.getString(R.string.widget_status_unavailable),
                "error_text" to "",
                "eta" to "",
                "layers" to "",
                "cover_path" to "",
                "progress" to 0,
                "printing" to false,
            )

        val key = effectiveStatusKey(picked)
        val active = isActive(picked)
        val label = resolvedStatusLabel(context, picked, key)
        // Offline printers must always clear HMS errors so stale faults are not shown.
        val errorText = if (key == STATUS_ERROR) picked.errorText.trim() else ""
        val eta = if (active && picked.remainingMinutes != null && picked.remainingMinutes > 0) {
            val seconds = picked.remainingMinutes.toLong() * 60L
            val duration = DateTimeUtils.formatDurationSeconds(seconds)
            val clock = DateTimeUtils.formatEtaClock(seconds, is24Hour, nowMillis)
            "$duration · $clock"
        } else {
            ""
        }
        val layers = if (active && picked.layerNum != null && picked.totalLayers != null &&
            picked.totalLayers > 0
        ) {
            "${picked.layerNum}/${picked.totalLayers}"
        } else {
            ""
        }

        return mapOf(
            "status_key" to key,
            "printer_name" to picked.name.ifBlank { context.getString(R.string.widget_no_printer) },
            "print_name" to if (active) picked.printName.trim() else "",
            "status_label" to label,
            "error_text" to errorText,
            "eta" to eta,
            "layers" to layers,
            "cover_path" to if (active) picked.coverPath.trim() else "",
            "progress" to if (active) picked.progress.coerceIn(0, 100) else 0,
            "printing" to active,
        )
    }

    private fun buildMultiPayload(
        context: Context,
        printers: List<WidgetPrinterData>,
    ): Map<String, Any> {
        val ranked = printers.sortedWith(
            compareBy<WidgetPrinterData>({ rank(it) }, { it.id }),
        )
        val total = ranked.size
        val printing = ranked.count { isActive(it) }
        val offline = ranked.count { effectiveStatusKey(it) == STATUS_OFFLINE }
        val idle = (total - printing - offline).coerceAtLeast(0)
        val maxRows = PrintbuddyMultiWidgetProvider.MAX_ROWS
        val shown = ranked.take(maxRows)
        val extra = (total - shown.size).coerceAtLeast(0)

        val map = LinkedHashMap<String, Any>(8 + maxRows * 4)
        map["multi_title"] = context.getString(R.string.widget_multi_title)
        map["multi_count"] = context.getString(R.string.widget_multi_active, printing, total)
        map["multi_printing"] = printing
        map["multi_total"] = total
        map["multi_gauge_label"] = context.getString(R.string.widget_multi_gauge_label)
        map["multi_idle_label"] = if (idle > 0) {
            context.getString(R.string.widget_multi_idle_count, idle)
        } else {
            ""
        }
        map["multi_offline_label"] = if (offline > 0) {
            context.getString(R.string.widget_multi_offline_count, offline)
        } else {
            ""
        }
        map["multi_more"] = if (extra > 0) {
            context.getString(R.string.widget_multi_more, extra)
        } else {
            ""
        }

        val fallbackName = context.getString(R.string.widget_no_printer)
        for (i in 0 until maxRows) {
            if (i < shown.size) {
                val printer = shown[i]
                val key = effectiveStatusKey(printer)
                val active = isActive(printer)
                map["multi_name_$i"] = printer.name.ifBlank { fallbackName }
                map["multi_status_$i"] = key
                map["multi_sub_$i"] = if (active) {
                    printer.printName.trim()
                } else {
                    resolvedStatusLabel(context, printer, key)
                }
                map["multi_pct_$i"] = if (active) printer.progress.coerceIn(0, 100) else -1
            } else {
                // Clear leftover slots so a shrinking fleet never displays stale rows.
                map["multi_name_$i"] = ""
                map["multi_status_$i"] = ""
                map["multi_sub_$i"] = ""
                map["multi_pct_$i"] = -1
            }
        }
        return map
    }

    /** Prefers the first actively printing connected printer, else the first by ascending id. */
    private fun selectSingle(printers: List<WidgetPrinterData>): WidgetPrinterData? {
        if (printers.isEmpty()) return null
        val sorted = printers.sortedBy { it.id }
        return sorted.firstOrNull { isActive(it) } ?: sorted.first()
    }

    private fun rank(printer: WidgetPrinterData): Int = when {
        isActive(printer) -> 0
        effectiveStatusKey(printer) == STATUS_OFFLINE -> 2
        else -> 1
    }

    private fun isActive(printer: WidgetPrinterData): Boolean =
        printer.isConnected && printer.isPrinting

    private fun effectiveStatusKey(printer: WidgetPrinterData): String =
        if (!printer.isConnected) STATUS_OFFLINE else printer.statusKey.ifBlank { STATUS_OFFLINE }

    private fun resolvedStatusLabel(
        context: Context,
        printer: WidgetPrinterData,
        key: String,
    ): String {
        val explicit = printer.statusLabel?.trim()
        if (!explicit.isNullOrEmpty()) return explicit
        val resId = when (key) {
            STATUS_PRINTING -> R.string.widget_status_printing
            STATUS_PAUSED -> R.string.widget_status_paused
            STATUS_FINISHED -> R.string.widget_status_finished
            STATUS_FAILED -> R.string.widget_status_failed
            STATUS_ERROR -> R.string.widget_status_error
            STATUS_OFFLINE -> R.string.widget_status_offline
            else -> R.string.widget_status_idle
        }
        return context.getString(resId)
    }

    private fun SharedPreferences.Editor.putAll(values: Map<String, Any>) {
        for ((key, value) in values) {
            when (value) {
                is String -> putString(key, value)
                is Int -> putInt(key, value)
                is Boolean -> putBoolean(key, value)
                else -> error("Unsupported widget preference type for $key: ${value::class.java.name}")
            }
        }
    }

    private fun broadcastUpdate(context: Context, providerClass: Class<out AppWidgetProvider>) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, providerClass))
        if (ids.isEmpty()) return
        val intent = Intent(context, providerClass).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        context.sendBroadcast(intent)
    }
}

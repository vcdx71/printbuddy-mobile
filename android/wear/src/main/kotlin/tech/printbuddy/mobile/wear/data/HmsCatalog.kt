package tech.printbuddy.mobile.wear.data

import android.content.Context
import androidx.annotation.StringRes
import org.json.JSONObject
import tech.printbuddy.mobile.R
import java.util.Locale

/**
 * Loads bundled `assets/hms/print_errors_{en,pl}.json` fault descriptions and
 * resolves user-facing HMS labels matching `lib/core/notifications/hms_catalog.dart`.
 */
class HmsCatalog(private val map: Map<String, String>) {
    fun describe(error: HmsError): String? {
        val full = error.fullCode?.uppercase(Locale.US)
        if (full != null) map[full]?.let { return it }
        if (!error.isHmsChannel) {
            val short = error.shortCode?.replace("_", "")
            if (short != null) map[short]?.let { return it }
        }
        return error.description
    }

    companion object {
        val EMPTY = HmsCatalog(emptyMap())

        fun load(context: Context, locale: Locale = Locale.getDefault()): HmsCatalog {
            val lang = if (locale.language.equals("pl", ignoreCase = true)) "pl" else "en"
            return try {
                val raw = context.assets.open("hms/print_errors_$lang.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val json = JSONObject(raw)
                val out = HashMap<String, String>(json.length())
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out[k] = json.optString(k)
                }
                HmsCatalog(out)
            } catch (_: Exception) {
                EMPTY
            }
        }
    }
}

fun hmsIsDisplayable(error: HmsError, description: String?): Boolean =
    !error.message.isNullOrBlank() || !description.isNullOrBlank()

fun displayableHmsErrors(
    status: PrinterStatus?,
    describe: (HmsError) -> String?,
): List<HmsError> {
    if (status == null || !status.connected) return emptyList()
    return status.hmsErrors.filter { hmsIsDisplayable(it, describe(it)) }
}

fun firstDisplayableHmsError(
    status: PrinterStatus?,
    describe: (HmsError) -> String?,
): HmsError? {
    if (status == null || !status.connected) return null
    return status.hmsErrors.firstOrNull { hmsIsDisplayable(it, describe(it)) }
}

fun hmsLabel(error: HmsError, description: String?): String? =
    error.message?.trim()?.takeIf { it.isNotEmpty() }
        ?: description?.trim()?.takeIf { it.isNotEmpty() }

object HmsActions {
    const val STOP_ACTION = "STOP_PRINTING"

    val effective: Set<String> = setOf(
        "RESUME_PRINTING",
        "RESUME_PRINTING_DEFECTS",
        "RESUME_PRINTING_PROBELM_SOLVED", // sic — matches BambuStudio & server whitelist
        "PROBLEM_SOLVED_RESUME",
        "FILAMENT_LOAD_RESUME",
        "PROCEED",
        "STOP_PRINTING",
        "IGNORE_RESUME",
        "IGNORE_NO_REMINDER_NEXT_TIME",
        "DONT_REMIND_NEXT_TIME",
        "NO_REMINDER_NEXT_TIME",
        "FILAMENT_EXTRUDED",
        "RETRY_FILAMENT_EXTRUDED",
        "CONTINUE",
        "RETRY_PROBLEM_SOLVED",
        "DBL_CHECK_DONE",
        "DBL_CHECK_RETRY",
        "DBL_CHECK_RESUME",
        "DBL_CHECK_OK",
        "ABORT",
        "OK_BUTTON",
        "REFRESH_NOZZLE",
        "TURN_OFF_FIRE_ALARM",
        "STOP_DRYING",
        "DISABLE_PURIFICATION",
    )

    val resume: Set<String> = setOf(
        "RESUME_PRINTING",
        "RESUME_PRINTING_DEFECTS",
        "RESUME_PRINTING_PROBELM_SOLVED",
        "PROBLEM_SOLVED_RESUME",
        "FILAMENT_LOAD_RESUME",
        "IGNORE_RESUME",
        "DBL_CHECK_RESUME",
        "PROCEED",
    )

    fun renderable(actions: Iterable<String>): List<String> {
        val seen = LinkedHashSet<String>()
        for (a in actions) {
            if (a in effective) seen.add(a)
        }
        return seen.toList()
    }

    @StringRes
    fun labelResOrNull(action: String): Int? = when (action) {
        "RESUME_PRINTING" -> R.string.hms_action_resume
        "RESUME_PRINTING_DEFECTS" -> R.string.hms_action_resume_defects
        "RESUME_PRINTING_PROBELM_SOLVED" -> R.string.hms_action_resume_solved
        "PROBLEM_SOLVED_RESUME" -> R.string.hms_action_problem_solved_resume
        "FILAMENT_LOAD_RESUME" -> R.string.hms_action_filament_loaded_resume
        "PROCEED" -> R.string.hms_action_proceed
        "STOP_PRINTING" -> R.string.hms_action_stop_printing
        "IGNORE_RESUME" -> R.string.hms_action_ignore_resume
        "IGNORE_NO_REMINDER_NEXT_TIME" -> R.string.hms_action_ignore_no_reminder
        "DONT_REMIND_NEXT_TIME" -> R.string.hms_action_dont_remind
        "NO_REMINDER_NEXT_TIME" -> R.string.hms_action_no_reminder
        "FILAMENT_EXTRUDED" -> R.string.hms_action_filament_extruded
        "RETRY_FILAMENT_EXTRUDED" -> R.string.hms_action_retry_filament_extruded
        "CONTINUE" -> R.string.hms_action_continue
        "RETRY_PROBLEM_SOLVED" -> R.string.hms_action_retry_solved
        "DBL_CHECK_DONE" -> R.string.hms_action_done
        "DBL_CHECK_RETRY" -> R.string.hms_action_retry
        "DBL_CHECK_RESUME" -> R.string.hms_action_resume_plain
        "DBL_CHECK_OK" -> R.string.hms_action_confirm
        "ABORT" -> R.string.hms_action_abort
        "OK_BUTTON" -> R.string.hms_action_ok
        "REFRESH_NOZZLE" -> R.string.hms_action_recheck
        "TURN_OFF_FIRE_ALARM" -> R.string.hms_action_turn_off_fire_alarm
        "STOP_DRYING" -> R.string.hms_action_stop_drying
        "DISABLE_PURIFICATION" -> R.string.hms_action_disable_purification
        else -> null
    }
}

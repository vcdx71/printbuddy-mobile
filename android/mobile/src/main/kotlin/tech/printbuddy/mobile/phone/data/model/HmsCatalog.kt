package tech.printbuddy.mobile.phone.data.model

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * Loads bundled `assets/hms/print_errors_{en,pl}.json` fault descriptions and
 * resolves user-facing HMS labels matching `:wear`'s `HmsCatalog` and
 * `lib/core/notifications/hms_catalog.dart`.
 */
class HmsCatalog(private val map: Map<String, String>) {
    fun describe(error: HmsError): String? {
        val full = error.fullCode?.uppercase(Locale.US)
        if (full != null) map[full]?.takeIf { it.isNotBlank() }?.let { return it }
        // Never collapse a 16-char hms[] code to short form.
        if (!error.isHmsChannel) {
            val short = error.shortCode?.replace("_", "")
            if (short != null) map[short]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return error.description?.takeIf { it.isNotBlank() }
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
                    val v = if (json.isNull(k)) "" else json.optString(k)
                    if (v.isNotEmpty()) out[k] = v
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

fun hmsIsNotifiable(error: HmsError, description: String?): Boolean =
    hmsIsDisplayable(error, description) &&
        !(error.level == null && error.ecode != null) &&
        !(error.level == 3 && error.isHmsChannel && error.actions.isEmpty())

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

/**
 * The 25 whitelisted HMS remediation actions accepted by Printbuddy's
 * `POST /api/v1/printers/{id}/hms/execute-action` endpoint.
 */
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
        for (action in actions) {
            if (action in effective) seen.add(action)
        }
        return seen.toList()
    }

    fun isResume(action: String): Boolean = action in resume

    fun requiresConfirmation(action: String): Boolean = action == STOP_ACTION

    fun labelOrNull(action: String): String? = when (action) {
        "RESUME_PRINTING" -> "Resume"
        "RESUME_PRINTING_DEFECTS" -> "Resume anyway"
        "RESUME_PRINTING_PROBELM_SOLVED" -> "Fixed, resume"
        "PROBLEM_SOLVED_RESUME" -> "Fixed, resume"
        "FILAMENT_LOAD_RESUME" -> "Loaded, resume"
        "PROCEED" -> "Proceed"
        "STOP_PRINTING" -> "Stop"
        "IGNORE_RESUME" -> "Ignore, resume"
        "IGNORE_NO_REMINDER_NEXT_TIME" -> "Ignore always"
        "DONT_REMIND_NEXT_TIME" -> "Don't remind"
        "NO_REMINDER_NEXT_TIME" -> "Dismiss"
        "FILAMENT_EXTRUDED" -> "Extruded"
        "RETRY_FILAMENT_EXTRUDED" -> "Not yet, retry"
        "CONTINUE" -> "Done, continue"
        "RETRY_PROBLEM_SOLVED" -> "Fixed, retry"
        "DBL_CHECK_DONE" -> "Done"
        "DBL_CHECK_RETRY" -> "Retry"
        "DBL_CHECK_RESUME" -> "Resume"
        "DBL_CHECK_OK" -> "Confirm"
        "ABORT" -> "Abort"
        "OK_BUTTON" -> "OK"
        "REFRESH_NOZZLE" -> "Recheck"
        "TURN_OFF_FIRE_ALARM" -> "Turn off alarm"
        "STOP_DRYING" -> "Stop drying"
        "DISABLE_PURIFICATION" -> "Disable purification"
        else -> null
    }
}

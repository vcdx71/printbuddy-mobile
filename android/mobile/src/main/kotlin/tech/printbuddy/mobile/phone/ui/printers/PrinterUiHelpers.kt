package tech.printbuddy.mobile.phone.ui.printers

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.AmsTray
import tech.printbuddy.mobile.phone.data.model.AmsUnit
import tech.printbuddy.mobile.phone.data.model.EXTERNAL_TRAY_ID_BASE
import tech.printbuddy.mobile.phone.data.model.HmsError
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterBucket
import tech.printbuddy.mobile.phone.data.model.PrinterProvider
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.RACK_EXTERNAL_FIRST
import tech.printbuddy.mobile.phone.data.model.classifyPrinter
import tech.printbuddy.mobile.phone.data.model.rackExternalLabel
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

internal val StatusGreen = Color(0xFF00AE42)
internal val StatusAmber = Color(0xFFFFB300)
internal val StatusBlue = Color(0xFF2E7DD7)

internal const val API_KEY_EDIT_FORBIDDEN_MESSAGE =
    "API keys cannot edit printers. Sign in with an account to make changes."

internal const val EDIT_PERMISSION_DENIED_MESSAGE =
    "You do not have permission to edit printers."

internal val BAMBU_MODEL_OPTIONS: List<String> = listOf(
    "X1",
    "X1C",
    "X1E",
    "X2D",
    "P1P",
    "P1S",
    "P2S",
    "P3C",
    "A1",
    "A1 Mini",
    "A2L",
    "H2D",
    "H2D Pro",
    "H2C",
    "H2S",
    "H3C",
)

internal fun hasPermission(
    currentUser: CurrentUser?,
    authMode: AuthMode,
    permission: String,
): Boolean {
    if (authMode == AuthMode.API_KEY && Permissions.isDeniedForApiKey(permission)) {
        return false
    }
    if (authMode == AuthMode.NONE) return true
    return currentUser?.can(permission, authMode) ?: true
}

internal fun canViewCamera(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    hasPermission(currentUser, authMode, Permissions.CAMERA_VIEW) ||
        hasPermission(currentUser, authMode, Permissions.CAMERA_VIEW_OWN)

internal fun canControlPrinter(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    hasPermission(currentUser, authMode, Permissions.PRINTERS_CONTROL)

internal fun canClearPlate(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    hasPermission(currentUser, authMode, Permissions.PRINTERS_CLEAR_PLATE)

internal fun canEditPrinter(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    authMode != AuthMode.API_KEY &&
        hasPermission(currentUser, authMode, Permissions.PRINTERS_UPDATE)

internal fun canAddPrinter(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    authMode != AuthMode.API_KEY &&
        hasPermission(currentUser, authMode, Permissions.PRINTERS_CREATE)

internal fun providerDisplayName(provider: PrinterProvider): String = when (provider.id) {
    PrinterProvider.BAMBU.id -> "Bambu Lab"
    PrinterProvider.KLIPPER.id -> "Klipper"
    PrinterProvider.MAINSAIL.id -> "Mainsail"
    PrinterProvider.FLUIDD.id -> "Fluidd"
    PrinterProvider.OCTOPRINT.id -> "OctoPrint"
    PrinterProvider.PRUSALINK.id -> "PrusaLink"
    PrinterProvider.PRUSACONNECT.id -> "Prusa Connect"
    PrinterProvider.ELEGOO_SDCP.id -> "Elegoo SDCP"
    else -> provider.id
}

internal data class PrinterStatusBadge(
    val label: String,
    val color: Color,
)

@Composable
internal fun printerStatusBadge(
    status: PrinterStatus?,
    hmsDescribe: (HmsError) -> String? = { it.description },
): PrinterStatusBadge {
    val colors = MaterialTheme.colorScheme
    return when (classifyPrinter(status, hmsDescribe)) {
        PrinterBucket.OFFLINE -> PrinterStatusBadge("Offline", colors.outline)
        PrinterBucket.ERROR -> {
            val label = if (status?.isPaused == true) "Paused · Fault" else "Error"
            PrinterStatusBadge(label, colors.error)
        }
        PrinterBucket.PRINTING -> {
            val label = if (status?.isPreparing == true) {
                status.preparingStage ?: "Preparing"
            } else {
                "Printing"
            }
            PrinterStatusBadge(label, StatusGreen)
        }
        PrinterBucket.PAUSED -> PrinterStatusBadge("Paused", StatusAmber)
        PrinterBucket.FINISHED -> {
            if (status?.state?.equals("FAILED", ignoreCase = true) == true) {
                PrinterStatusBadge("Failed", colors.error)
            } else {
                PrinterStatusBadge("Finished", StatusBlue)
            }
        }
        PrinterBucket.IDLE -> PrinterStatusBadge("Idle", colors.primary)
    }
}

@Composable
internal fun rememberIs24Hour(): Boolean {
    val context = LocalContext.current
    return remember(context) { DateFormat.is24HourFormat(context) }
}

internal fun activePrintTitle(status: PrinterStatus?): String? =
    status?.currentPrint?.trim()?.takeIf { it.isNotEmpty() }
        ?: status?.gcodeFile?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }

internal fun formatTempCompact(current: Double?, target: Double?): String? {
    if (current == null && target == null) return null
    val cur = current?.roundToInt()?.let { "$it°" } ?: "—"
    val tgt = target?.roundToInt()?.takeIf { it > 0 }
    return if (tgt != null) "$cur/$tgt°" else cur
}

internal fun formatRemainingAndEta(
    status: PrinterStatus,
    is24Hour: Boolean,
    includeClock: Boolean = true,
): String? {
    // PrinterStatus.remainingTime is reported in minutes (mc_remaining_time).
    val minutes = status.remainingTime ?: return null
    if (minutes <= 0) return if (status.isPreparing) null else "< 1m"
    val remainingSeconds = minutes * 60L
    val duration = DateTimeUtils.formatDurationSeconds(remainingSeconds)
    if (!includeClock) return duration
    val now = System.currentTimeMillis()
    val targetMs = now + remainingSeconds * 1_000L
    val tz = TimeZone.getDefault()
    val eta = if (sameLocalDay(now, targetMs, tz)) {
        DateTimeUtils.formatEtaClock(remainingSeconds, is24Hour, now, tz)
    } else {
        DateTimeUtils.formatShortDateTime(targetMs, is24Hour, tz)
    }
    return "$duration · ETA $eta"
}

private fun sameLocalDay(firstMs: Long, secondMs: Long, timeZone: TimeZone): Boolean {
    val a = Calendar.getInstance(timeZone).apply { timeInMillis = firstMs }
    val b = Calendar.getInstance(timeZone).apply { timeInMillis = secondMs }
    return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}

internal fun formatPowerWatts(watts: Double?): String? {
    if (watts == null || watts.isNaN() || watts.isInfinite()) return null
    return if (watts >= 100.0) {
        "${watts.roundToInt()} W"
    } else {
        String.format(Locale.US, "%.1f W", watts)
    }
}

internal fun formatDoubleCompact(value: Double): String =
    if (value % 1.0 == 0.0) {
        value.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }

internal fun resolveImageVersion(filename: String?, revision: Int): String? {
    val clean = filename?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (revision > 0) "$clean-$revision" else clean
}

internal fun resolveAmsTrays(unit: AmsUnit): List<Pair<Int, AmsTray>> {
    val ids = unit.trays.map { it.id }
    val distinct = ids.toSet()
    val usableIds = null !in distinct && distinct.size == ids.size
    return unit.trays.mapIndexed { index, tray ->
        val trayId = if (usableIds) tray.id ?: index else index
        trayId to tray
    }
}

internal fun externalTrayLabel(tray: AmsTray, totalCount: Int, isRack: Boolean): String {
    val id = tray.id
    if (id != null && isRack && id in RACK_EXTERNAL_FIRST..255) {
        return rackExternalLabel(id)
    }
    if (totalCount <= 1 && (id == null || id == EXTERNAL_TRAY_ID_BASE || id == EXTERNAL_TRAY_ID_BASE + 1)) {
        return "Ext"
    }
    return when (id) {
        EXTERNAL_TRAY_ID_BASE -> "Ext-L"
        EXTERNAL_TRAY_ID_BASE + 1 -> "Ext-R"
        else -> if (id != null && id in RACK_EXTERNAL_FIRST until EXTERNAL_TRAY_ID_BASE) {
            rackExternalLabel(id)
        } else {
            "Ext"
        }
    }
}

internal fun isTrayActive(status: PrinterStatus?, globalTrayId: Int, tray: AmsTray): Boolean =
    tray.inHotend == true || (status?.trayNow != null && status.trayNow == globalTrayId)

internal fun apiErrorMessage(error: Throwable, fallback: String): String {
    if (error !is ApiException) {
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }
    return when {
        error.isApiKeyOwnerDisabled -> "API key owner account is disabled."
        error.isEdgeAccessError -> "Cloudflare Access sign-in required."
        error.isUnauthorized -> error.detail ?: "Session expired. Sign in again."
        error.isForbidden -> error.detail ?: "Permission denied."
        error.code == ApiErrorCode.BAD_CERTIFICATE -> "Server TLS certificate is not trusted."
        error.code == ApiErrorCode.CLIENT_CERT_REFUSED -> "Server refused the client certificate."
        error.code == ApiErrorCode.NETWORK -> "Cannot reach server. Check your connection."
        !error.detail.isNullOrBlank() -> error.detail
        error.statusCode != null -> "$fallback (HTTP ${error.statusCode})"
        else -> fallback
    }
}

internal suspend inline fun <T> runCatchingNonCancel(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    null
}

@Composable
internal fun PrinterAvatar(
    printer: Printer,
    session: Session?,
    size: Dp,
    cornerRadius: Dp = 12.dp,
    imageRevision: Int = 0,
    modifier: Modifier = Modifier,
) {
    val isPreview = LocalInspectionMode.current
    val context = LocalContext.current
    val previewLoader = remember(isPreview, context) {
        if (isPreview) ImageLoader.Builder(context).build() else null
    }
    val version = resolveImageVersion(printer.customImageFilename, imageRevision)
    val imageUrl = remember(session, isPreview, printer.id, version, printer.hasCustomImage) {
        when {
            !printer.hasCustomImage -> null
            session != null -> session.printers.imageUrl(printer.id, version).takeIf { it.isNotBlank() }
            isPreview -> printer.customImageFilename?.takeIf { it.isNotBlank() }
            else -> null
        }
    }
    var loaded by remember(imageUrl) { mutableStateOf(false) }
    var failed by remember(imageUrl) { mutableStateOf(false) }

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            if (!loaded || failed) {
                Icon(
                    imageVector = Icons.Rounded.Print,
                    contentDescription = printer.name,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size * 0.46f),
                )
            }
            val activeLoader = session?.imageLoader ?: previewLoader
            if (imageUrl != null && !failed && activeLoader != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = printer.name,
                    imageLoader = activeLoader,
                    contentScale = ContentScale.Crop,
                    onSuccess = { loaded = true },
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
internal fun CompactTag(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

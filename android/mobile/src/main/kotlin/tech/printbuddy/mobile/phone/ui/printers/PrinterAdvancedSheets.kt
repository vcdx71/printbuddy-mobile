package tech.printbuddy.mobile.phone.ui.printers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.AmsTray
import tech.printbuddy.mobile.phone.data.model.AmsType
import tech.printbuddy.mobile.phone.data.model.AmsUnit
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.KProfile
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.SlotPreset
import tech.printbuddy.mobile.phone.data.model.amsSlotName
import tech.printbuddy.mobile.phone.data.model.amsUnitName
import tech.printbuddy.mobile.phone.data.model.hasDualNozzle
import tech.printbuddy.mobile.phone.data.model.isAmsHtId
import tech.printbuddy.mobile.phone.data.model.unitAmsType
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.repo.AmsHistory
import tech.printbuddy.mobile.phone.data.repo.PrinterSensorHistory
import tech.printbuddy.mobile.phone.data.repo.ScheduledDrying
import tech.printbuddy.mobile.phone.data.repo.SkipObjectsResponse
import tech.printbuddy.mobile.phone.data.repo.SlotConfiguration
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal fun AmsUnit.isDryerCapable(resolvedId: Int): Boolean =
    hasDryer || isAmsHt == true || isDrying ||
        unitAmsType(resolvedId, amsType) in setOf(AmsType.N3F, AmsType.N3S)

private data class DryingPreset(
    val label: String,
    val tempC: Int,
    val durationHours: Int,
    val filament: String,
)

private val DRYING_PRESETS = listOf(
    DryingPreset("PLA", 50, 4, "PLA"),
    DryingPreset("PETG", 65, 6, "PETG"),
    DryingPreset("TPU", 55, 8, "TPU"),
    DryingPreset("ABS/ASA", 65, 8, "ABS"),
    DryingPreset("PA/PC", 80, 8, "PA"),
)

private data class GenericFilamentPreset(
    val label: String,
    val trayInfoIdx: String,
    val trayType: String,
    val subBrands: String,
    val minTemp: Int,
    val maxTemp: Int,
)

private val GENERIC_FILAMENT_PRESETS = listOf(
    GenericFilamentPreset("PLA", "GFL99", "PLA", "Generic PLA", 190, 230),
    GenericFilamentPreset("PETG", "GFG99", "PETG", "Generic PETG", 220, 260),
    GenericFilamentPreset("ABS", "GFB99", "ABS", "Generic ABS", 240, 270),
    GenericFilamentPreset("ASA", "GFB98", "ASA", "Generic ASA", 240, 280),
    GenericFilamentPreset("TPU", "GFU99", "TPU", "Generic TPU", 200, 240),
)

private val XY_JOG_STEPS_MM = listOf(0.1, 1.0, 10.0, 100.0)
private val EXTRUDER_JOG_MM = listOf(5.0, 10.0, 25.0, 50.0, 100.0)
private val HISTORY_RANGES = listOf(1 to "1h", 6 to "6h", 24 to "24h", 72 to "3d", 168 to "7d")
private val SCHEDULE_DELAY_OPTIONS = listOf(
    0 to "When idle",
    1 to "+1h",
    2 to "+2h",
    4 to "+4h",
    8 to "+8h",
    12 to "+12h",
)

@Composable
internal fun SkipObjectsDialog(
    session: Session,
    printerId: Int,
    onDismiss: () -> Unit,
    onSkipped: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember(session.api, printerId) { mutableStateOf(true) }
    var response by remember(session.api, printerId) { mutableStateOf<SkipObjectsResponse?>(null) }
    var selectedIds by remember(session.api, printerId) { mutableStateOf<Set<Int>>(emptySet()) }
    var errorMessage by remember(session.api, printerId) { mutableStateOf<String?>(null) }
    var submitting by remember(session.api, printerId) { mutableStateOf(false) }
    var showConfirm by remember(session.api, printerId) { mutableStateOf(false) }

    suspend fun loadObjects(reload: Boolean) {
        loading = true
        errorMessage = null
        try {
            val res = session.printers.getPrintObjects(printerId, reload = reload)
            response = res
            val selectableIds = if (res.isPrinting) {
                res.objects.asSequence()
                    .filterNot { it.skipped }
                    .map { it.id }
                    .toSet()
            } else {
                emptySet()
            }
            selectedIds = selectedIds.intersect(selectableIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            errorMessage = apiErrorMessage(e, "Could not load printable objects")
        } finally {
            loading = false
        }
    }

    LaunchedEffect(session.api, printerId) {
        loadObjects(reload = false)
    }

    val current = response
    val remainingCount = current?.objects?.count { !it.skipped } ?: 0

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Skip objects",
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { scope.launch { loadObjects(reload = true) } },
                    enabled = !loading && !submitting,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload objects")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

                when {
                    loading && current == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    current != null && !current.isPrinting -> {
                        SheetInlineBanner(
                            message = "This printer is not currently printing.",
                            tone = BannerTone.INFO,
                        )
                    }
                    current != null && current.objects.isEmpty() -> {
                        Text(
                            text = "No individual objects were reported for the active print.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    current != null -> {
                        Text(
                            text = "${current.total} total · ${current.skippedCount} skipped",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (selectedIds.isNotEmpty() && selectedIds.size >= remainingCount) {
                            SheetInlineBanner(
                                message = "Selecting every remaining object will leave nothing to print.",
                                tone = BannerTone.WARNING,
                            )
                        }
                        for (obj in current.objects) {
                            val checked = obj.skipped || obj.id in selectedIds
                            val enabled = !obj.skipped && !submitting
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = enabled) {
                                        selectedIds = if (obj.id in selectedIds) {
                                            selectedIds - obj.id
                                        } else {
                                            selectedIds + obj.id
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        enabled = enabled,
                                        onCheckedChange = if (enabled) {
                                            { isChecked ->
                                                selectedIds = if (isChecked) {
                                                    selectedIds + obj.id
                                                } else {
                                                    selectedIds - obj.id
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    Text(
                                        text = obj.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (obj.skipped) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (obj.skipped) {
                                        CompactTag(label = "Skipped")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedIds.isNotEmpty() && !submitting && current?.isPrinting == true,
                onClick = { showConfirm = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(if (submitting) "Skipping…" else "Skip (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("Cancel")
            }
        },
    )

    if (showConfirm) {
        val count = selectedIds.size
        ConfirmDialog(
            title = if (count == 1) "Skip 1 object?" else "Skip $count objects?",
            body = "Skipped objects cannot be resumed during this print.",
            confirmLabel = "Skip",
            destructive = true,
            onConfirm = {
                showConfirm = false
                val ids = selectedIds.toList().sorted()
                scope.launch {
                    submitting = true
                    errorMessage = null
                    try {
                        session.printers.skipObjects(printerId, ids)
                        onSkipped(ids.size)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        errorMessage = apiErrorMessage(e, "Could not skip objects")
                    } finally {
                        submitting = false
                    }
                }
            },
            onDismiss = { showConfirm = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AmsDryingDialog(
    session: Session,
    printerId: Int,
    status: PrinterStatus?,
    canControl: Boolean,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val is24Hour = rememberIs24Hour()
    val units = status?.ams.orEmpty()
    val indexedUnits = remember(units) {
        units.mapIndexed { idx, unit -> Triple(unit.id ?: idx, unit.nameAt(idx), unit) }
    }
    val eligibleUnits = remember(indexedUnits, status?.supportsDrying) {
        val dryerUnits = indexedUnits.filter { (id, _, unit) -> unit.isDryerCapable(id) }
        if (dryerUnits.isNotEmpty() || status?.supportsDrying == false) dryerUnits else indexedUnits
    }
    val defaultAmsId = remember(eligibleUnits) {
        eligibleUnits.firstOrNull { it.third.isDrying }?.first
            ?: eligibleUnits.firstOrNull()?.first
            ?: 0
    }

    var selectedAmsId by remember(printerId) {
        mutableStateOf(if (eligibleUnits.isNotEmpty()) defaultAmsId else null)
    }
    LaunchedEffect(printerId, eligibleUnits) {
        if (eligibleUnits.isNotEmpty() && eligibleUnits.none { it.first == selectedAmsId }) {
            selectedAmsId = defaultAmsId
        }
    }
    val effectiveAmsId = if (eligibleUnits.isEmpty()) {
        0
    } else {
        selectedAmsId?.takeIf { id -> eligibleUnits.any { it.first == id } } ?: defaultAmsId
    }
    val hasExplicitNoDryer = units.isNotEmpty() && eligibleUnits.isEmpty()
    var tempText by remember(printerId) { mutableStateOf("55") }
    var durationText by remember(printerId) { mutableStateOf("4") }
    var filamentText by remember(printerId) { mutableStateOf("") }
    var rotateTray by remember(printerId) { mutableStateOf(false) }
    var delayHours by remember(printerId) { mutableIntStateOf(0) }
    var scheduled by remember(session.api, printerId) { mutableStateOf<List<ScheduledDrying>>(emptyList()) }
    var loadingScheduled by remember(session.api, printerId) { mutableStateOf(true) }
    var busy by remember(session.api, printerId) { mutableStateOf(false) }
    var errorMessage by remember(session.api, printerId) { mutableStateOf<String?>(null) }
    var deleteTarget by remember(session.api, printerId) { mutableStateOf<ScheduledDrying?>(null) }

    suspend fun loadScheduled() {
        loadingScheduled = true
        try {
            scheduled = session.printers.listScheduledDryings(printerId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            errorMessage = apiErrorMessage(e, "Could not load scheduled dryings")
        } finally {
            loadingScheduled = false
        }
    }

    LaunchedEffect(session.api, printerId) {
        loadScheduled()
    }

    fun validateParams(): Pair<Int, Int>? {
        val temp = tempText.trim().toIntOrNull()
        val hours = durationText.trim().toIntOrNull()
        if (temp == null || temp !in 45..85) {
            errorMessage = "Temperature must be between 45 and 85°C."
            return null
        }
        if (hours == null || hours !in 1..24) {
            errorMessage = "Duration must be between 1 and 24 hours."
            return null
        }
        return temp to hours
    }

    val dryingUnits = units.mapIndexedNotNull { idx, unit ->
        if (unit.isDrying) Triple(unit.id ?: idx, unit.nameAt(idx), unit) else null
    }
    val selectedUnit = units.withIndex().firstOrNull { (it.value.id ?: it.index) == effectiveAmsId }?.value

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "AMS drying",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { scope.launch { loadScheduled() } },
                    enabled = !loadingScheduled && !busy,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh scheduled dryings")
                }
            }

            errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

            if (dryingUnits.isNotEmpty()) {
                SectionHeader(title = "Active drying")
                for ((amsId, name, unit) in dryingUnits) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = StatusAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$name · ${unit.dryStatusLabel ?: "Drying"}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                val details = buildList {
                                    unit.dryTime?.takeIf { it > 0 && !unit.dryCountdownStalled }?.let { mins ->
                                        add("${DateTimeUtils.formatDurationSeconds(mins * 60L)} left")
                                    }
                                    (unit.dryerTemp ?: unit.temp)?.let { add("${it.roundToInt()}°C") }
                                    (unit.dryerHumidity ?: unit.humidity)?.let { add("$it% RH") }
                                }.joinToString(" · ")
                                if (details.isNotEmpty()) {
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (canControl) {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            errorMessage = null
                                            try {
                                                session.printers.stopDrying(printerId, amsId)
                                                onMessage("Stopped drying on $name")
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Throwable) {
                                                errorMessage = apiErrorMessage(e, "Could not stop drying")
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            }
                        }
                    }
                }
            }

            if (canControl) {
                SectionHeader(title = "Start drying")
                if (eligibleUnits.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for ((id, name, _) in eligibleUnits) {
                            FilterChip(
                                selected = effectiveAmsId == id,
                                onClick = { selectedAmsId = id },
                                label = { Text(name) },
                            )
                        }
                    }
                } else if (hasExplicitNoDryer) {
                    Text(
                        text = "No dryer-capable AMS units detected.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "No AMS units reported; using AMS-A (0).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (preset in DRYING_PRESETS) {
                        val isMatch = tempText.trim().toIntOrNull() == preset.tempC &&
                            durationText.trim().toIntOrNull() == preset.durationHours
                        FilterChip(
                            selected = isMatch,
                            onClick = {
                                tempText = preset.tempC.toString()
                                durationText = preset.durationHours.toString()
                                filamentText = preset.filament
                                errorMessage = null
                            },
                            label = { Text("${preset.label} ${preset.tempC}°/${preset.durationHours}h") },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = tempText,
                        onValueChange = {
                            tempText = it
                            errorMessage = null
                        },
                        label = { Text("Temp (°C)") },
                        supportingText = { Text("45–85°C") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = {
                            durationText = it
                            errorMessage = null
                        },
                        label = { Text("Duration (hours)") },
                        supportingText = { Text("1–24 hours") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = filamentText,
                    onValueChange = { filamentText = it.take(50) },
                    label = { Text("Filament label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                SwitchRow(
                    label = "Rotate spools during drying",
                    checked = rotateTray,
                    onCheckedChange = { rotateTray = it },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        enabled = !busy && !hasExplicitNoDryer,
                        onClick = {
                            val (temp, hours) = validateParams() ?: return@Button
                            val targetAmsId = effectiveAmsId
                            scope.launch {
                                busy = true
                                errorMessage = null
                                try {
                                    session.printers.startDrying(
                                        printerId = printerId,
                                        amsId = targetAmsId,
                                        temp = temp,
                                        durationHours = hours,
                                        filament = filamentText.trim().takeIf { it.isNotEmpty() },
                                        rotateTray = rotateTray,
                                    )
                                    onMessage("Started drying ${amsUnitName(targetAmsId)} (${temp}°C, ${hours}h)")
                                    onDismiss()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    errorMessage = apiErrorMessage(e, "Could not start drying")
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start now")
                    }
                    if (selectedUnit?.isDrying == true) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                val targetAmsId = effectiveAmsId
                                scope.launch {
                                    busy = true
                                    errorMessage = null
                                    try {
                                        session.printers.stopDrying(printerId, targetAmsId)
                                        onMessage("Stopped drying ${amsUnitName(targetAmsId)}")
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Throwable) {
                                        errorMessage = apiErrorMessage(e, "Could not stop drying")
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                        ) {
                            Text("Stop")
                        }
                    }
                }

                HorizontalDivider()
                SectionHeader(title = "Schedule for later")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for ((hrs, label) in SCHEDULE_DELAY_OPTIONS) {
                        FilterChip(
                            selected = delayHours == hrs,
                            onClick = { delayHours = hrs },
                            label = { Text(label) },
                        )
                    }
                }
                FilledTonalButton(
                    enabled = !busy && !hasExplicitNoDryer,
                    onClick = {
                        val (temp, hours) = validateParams() ?: return@FilledTonalButton
                        val targetAmsId = effectiveAmsId
                        scope.launch {
                            busy = true
                            errorMessage = null
                            try {
                                val payload = linkedMapOf<String, Any?>(
                                    "printer_id" to printerId,
                                    "ams_id" to targetAmsId,
                                    "temp" to temp,
                                    "duration_hours" to hours,
                                    "filament" to filamentText.trim().take(50),
                                    "rotate_tray" to rotateTray,
                                )
                                if (delayHours > 0) {
                                    val startMs = System.currentTimeMillis() + delayHours * 3_600_000L
                                    payload["start_after"] = DateTimeUtils.formatNaiveUtcIso(startMs)
                                }
                                session.printers.createScheduledDrying(payload)
                                onMessage("Scheduled drying on ${amsUnitName(targetAmsId)}")
                                loadScheduled()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                errorMessage = apiErrorMessage(e, "Could not schedule drying")
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add scheduled drying")
                }
            }

            HorizontalDivider()
            SectionHeader(title = "Scheduled dryings (${scheduled.size})")
            if (loadingScheduled && scheduled.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            } else if (scheduled.isEmpty()) {
                Text(
                    text = "No scheduled drying runs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                for (row in scheduled) {
                    val startRaw = row.scheduledAt
                        ?: (row.raw["start_after"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    val startLabel = startRaw?.let { raw ->
                        DateTimeUtils.parseUtcEpochMillis(raw)
                            ?.let { DateTimeUtils.formatShortDateTime(it, is24Hour) }
                            ?: raw
                    } ?: "When idle"
                    val waitingReason = (row.raw["waiting_reason"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    val rowError = (row.raw["error_message"] as? String)?.trim()?.takeIf { it.isNotEmpty() }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                val title = buildString {
                                    append(amsUnitName(row.amsId ?: 0))
                                    append(" · ${row.temp ?: "?"}°C · ${row.durationHours ?: "?"}h")
                                    row.filament?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                                }
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = listOfNotNull(row.status, startLabel).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                waitingReason?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                rowError?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            if (canControl) {
                                IconButton(
                                    onClick = { deleteTarget = row },
                                    enabled = !busy,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Cancel scheduled drying",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    val pendingDelete = deleteTarget
    if (pendingDelete != null) {
        ConfirmDialog(
            title = "Cancel scheduled drying?",
            body = "Remove the scheduled drying run for ${amsUnitName(pendingDelete.amsId ?: 0)}?",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    busy = true
                    errorMessage = null
                    try {
                        session.printers.deleteScheduledDrying(pendingDelete.id)
                        onMessage("Scheduled drying removed")
                        loadScheduled()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        errorMessage = apiErrorMessage(e, "Could not cancel scheduled drying")
                    } finally {
                        busy = false
                    }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AmsSlotActionDialog(
    session: Session,
    printerId: Int,
    amsId: Int,
    trayId: Int,
    canControl: Boolean,
    canRfid: Boolean,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
    status: PrinterStatus? = null,
    isHt: Boolean = false,
    amsType: Int? = null,
    tray: AmsTray? = null,
    canUpdatePreset: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val resolvedIsHt = isHt || isAmsHtId(amsId) || unitAmsType(amsId, amsType) == AmsType.N3S
    val globalTrayId = FilamentMapping.globalTrayId(amsId, trayId, amsType, resolvedIsHt)
    val slotTitle = amsSlotName(amsId, trayId, amsType = amsType)
    val isDualNozzle = hasDualNozzle(status?.model) ||
        status?.nozzles.orEmpty().size >= 2 ||
        status?.extruderSlots.orEmpty().size >= 2
    val hasTrackSwitch = status?.filaSwitch?.installed == true
    val canSavePreset = canUpdatePreset && session.profile.authMode != AuthMode.API_KEY

    var targetExtruder by remember(amsId, trayId) { mutableStateOf<Int?>(null) }
    var trayInfoIdx by remember(printerId, amsId, trayId) { mutableStateOf(tray?.trayInfoIdx.orEmpty()) }
    var trayType by remember(printerId, amsId, trayId) { mutableStateOf(tray?.trayType.orEmpty()) }
    var traySubBrands by remember(printerId, amsId, trayId) {
        mutableStateOf(tray?.traySubBrands ?: tray?.trayType.orEmpty())
    }
    var trayColor by remember(printerId, amsId, trayId) {
        mutableStateOf(FilamentMapping.normalizeHex(tray?.trayColor).ifEmpty { "#FFFFFF" })
    }
    var editedTrayInfoIdx by remember(printerId, amsId, trayId) { mutableStateOf(false) }
    var editedTrayType by remember(printerId, amsId, trayId) { mutableStateOf(false) }
    var editedTraySubBrands by remember(printerId, amsId, trayId) { mutableStateOf(false) }
    var editedTrayColor by remember(printerId, amsId, trayId) { mutableStateOf(false) }
    var lastTelemetryInfoIdx by remember(printerId, amsId, trayId) {
        mutableStateOf(tray?.trayInfoIdx.orEmpty())
    }
    var minTempText by remember(amsId, trayId) { mutableStateOf("190") }
    var maxTempText by remember(amsId, trayId) { mutableStateOf("230") }

    LaunchedEffect(printerId, amsId, trayId, tray) {
        val nextInfoIdx = tray?.trayInfoIdx.orEmpty()
        if (nextInfoIdx != lastTelemetryInfoIdx) {
            if (!editedTrayInfoIdx) trayInfoIdx = nextInfoIdx
            lastTelemetryInfoIdx = nextInfoIdx
        }
        if (!editedTrayType) trayType = tray?.trayType.orEmpty()
        if (!editedTraySubBrands) traySubBrands = tray?.traySubBrands ?: tray?.trayType.orEmpty()
        if (!editedTrayColor) {
            trayColor = FilamentMapping.normalizeHex(tray?.trayColor).ifEmpty { "#FFFFFF" }
        }
    }

    var presets by remember(session.api, printerId) {
        mutableStateOf<Map<Pair<Int, Int>, SlotPreset>>(emptyMap())
    }
    var presetName by remember(amsId, trayId) { mutableStateOf("") }
    var presetId by remember(amsId, trayId) { mutableStateOf("") }
    var presetSource by remember(amsId, trayId) { mutableStateOf("local") }
    var busy by remember(session.api, printerId, amsId, trayId) { mutableStateOf(false) }
    var errorMessage by remember(session.api, printerId, amsId, trayId) { mutableStateOf<String?>(null) }
    var showResetConfirm by remember(session.api, printerId, amsId, trayId) { mutableStateOf(false) }

    suspend fun loadPresets() {
        try {
            val loaded = session.printers.getSlotPresets(printerId)
            presets = loaded
            loaded[amsId to trayId]?.let { existing ->
                if (presetName.isBlank()) presetName = existing.presetName
                if (presetId.isBlank()) presetId = existing.presetId
                if (!existing.presetSource.isNullOrBlank()) presetSource = existing.presetSource
                if (!editedTrayInfoIdx && trayInfoIdx.isBlank() && !existing.trayInfoIdx.isNullOrBlank()) {
                    trayInfoIdx = existing.trayInfoIdx
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Repository already degrades gracefully on non-auth errors.
        }
    }

    LaunchedEffect(session.api, printerId) {
        loadPresets()
    }

    fun runSlotOp(successMsg: String? = null, dismissAfter: Boolean = false, block: suspend () -> String?) {
        if (busy) return
        scope.launch {
            busy = true
            errorMessage = null
            try {
                val customMsg = block()
                val msg = customMsg ?: successMsg
                if (!msg.isNullOrBlank()) onMessage(msg)
                if (dismissAfter) onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = apiErrorMessage(e, "Slot action failed")
            } finally {
                busy = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilamentSwatch(
                    hex = if (tray?.isEmpty == false) tray.trayColor else null,
                    size = 24.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slotTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val summary = if (tray == null || tray.isEmpty) {
                        "Empty slot"
                    } else {
                        buildList {
                            add(tray.materialLabel ?: tray.trayType ?: "Configured")
                            tray.remain?.takeIf { it in 0..100 }?.let { add("$it%") }
                            tray.trayInfoIdx?.let { add(it) }
                            tray.k?.let { add(String.format(Locale.US, "K=%.3f", it)) }
                        }.joinToString(" · ")
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

            if (canControl && hasTrackSwitch) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Target hotend",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((id, label) in listOf(null to "Auto", 0 to "Right (0)", 1 to "Left (1)")) {
                            FilterChip(
                                selected = targetExtruder == id,
                                onClick = { targetExtruder = id },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            if (canControl || canRfid) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (canControl) {
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                runSlotOp("Loading $slotTitle", dismissAfter = true) {
                                    session.printers.amsLoad(printerId, globalTrayId, targetExtruder)
                                    null
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Load")
                        }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                runSlotOp("Unloading filament", dismissAfter = true) {
                                    session.printers.amsUnload(
                                        printerId = printerId,
                                        globalTrayId = if (isDualNozzle) globalTrayId else null,
                                    )
                                    null
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Unload")
                        }
                    }
                    if (canRfid) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                runSlotOp("Re-reading RFID for $slotTitle", dismissAfter = true) {
                                    session.printers.rereadAms(printerId, amsId, trayId)
                                    null
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Re-read RFID")
                        }
                    }
                    if (canControl) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { showResetConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset slot")
                        }
                    }
                }
            }

            if (canControl) {
                HorizontalDivider()
                SectionHeader(title = "Configure slot")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (preset in GENERIC_FILAMENT_PRESETS) {
                        FilterChip(
                            selected = trayInfoIdx.trim().equals(preset.trayInfoIdx, ignoreCase = true) &&
                                trayType.trim().equals(preset.trayType, ignoreCase = true),
                            onClick = {
                                trayInfoIdx = preset.trayInfoIdx
                                trayType = preset.trayType
                                traySubBrands = preset.subBrands
                                minTempText = preset.minTemp.toString()
                                maxTempText = preset.maxTemp.toString()
                                editedTrayInfoIdx = true
                                editedTrayType = true
                                editedTraySubBrands = true
                                errorMessage = null
                            },
                            label = { Text(preset.label) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = trayType,
                        onValueChange = {
                            trayType = it
                            editedTrayType = true
                            errorMessage = null
                        },
                        label = { Text("Material") },
                        placeholder = { Text("PLA") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = trayInfoIdx,
                        onValueChange = {
                            trayInfoIdx = it
                            editedTrayInfoIdx = true
                            errorMessage = null
                        },
                        label = { Text("Tray info idx") },
                        placeholder = { Text("GFL99") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = traySubBrands,
                    onValueChange = {
                        traySubBrands = it
                        editedTraySubBrands = true
                    },
                    label = { Text("Profile / sub-brand") },
                    placeholder = { Text("Generic PLA") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilamentSwatch(hex = trayColor, size = 28.dp)
                    OutlinedTextField(
                        value = trayColor,
                        onValueChange = {
                            trayColor = it
                            editedTrayColor = true
                            errorMessage = null
                        },
                        label = { Text("Color hex") },
                        placeholder = { Text("#FFFFFF") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = minTempText,
                        onValueChange = {
                            minTempText = it
                            errorMessage = null
                        },
                        label = { Text("Min nozzle (°C)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxTempText,
                        onValueChange = {
                            maxTempText = it
                            errorMessage = null
                        },
                        label = { Text("Max nozzle (°C)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    enabled = !busy,
                    onClick = {
                        val cleanType = trayType.trim()
                        val cleanIdx = trayInfoIdx.trim()
                        val cleanSub = traySubBrands.trim().ifEmpty { cleanType }
                        val minT = minTempText.trim().toIntOrNull()
                        val maxT = maxTempText.trim().toIntOrNull()
                        if (cleanType.isEmpty() || cleanIdx.isEmpty()) {
                            errorMessage = "Material and tray info idx are required."
                            return@Button
                        }
                        if (minT == null || maxT == null || minT !in 0..320 || maxT !in 0..320 || minT > maxT) {
                            errorMessage = "Enter valid nozzle temps (0–320°C, min ≤ max)."
                            return@Button
                        }
                        val normalizedHex = FilamentMapping.normalizeRgba8(trayColor)
                        if (normalizedHex == null) {
                            errorMessage = "Enter a valid 6- or 8-digit hex color."
                            return@Button
                        }
                        val config = SlotConfiguration(
                            trayInfoIdx = cleanIdx,
                            trayType = cleanType,
                            traySubBrands = cleanSub,
                            trayColor = normalizedHex,
                            nozzleTempMin = minT,
                            nozzleTempMax = maxT,
                        )
                        runSlotOp {
                            val resultIdx = session.printers.configureSlot(printerId, amsId, trayId, config)
                            if (!resultIdx.isNullOrBlank()) {
                                trayInfoIdx = resultIdx
                                editedTrayInfoIdx = true
                            }
                            "Configured $slotTitle"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (busy) "Applying…" else "Configure slot")
                }
            }

            HorizontalDivider()
            SectionHeader(title = "Slot presets")
            val currentPreset = presets[amsId to trayId]
            if (currentPreset != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Assigned: ${currentPreset.presetName.ifBlank { currentPreset.presetId }}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val meta = listOfNotNull(
                            currentPreset.presetId.takeIf { it.isNotBlank() },
                            currentPreset.presetSource,
                            currentPreset.trayInfoIdx,
                        ).joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "No preset saved for this slot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val otherPresets = presets.values
                .filterNot { it.amsId == amsId && it.trayId == trayId }
                .distinctBy { it.presetId to it.presetName }
            if (otherPresets.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (p in otherPresets) {
                        FilterChip(
                            selected = presetId == p.presetId && presetName == p.presetName,
                            onClick = {
                                presetName = p.presetName
                                presetId = p.presetId
                                if (!p.presetSource.isNullOrBlank()) presetSource = p.presetSource
                                if (!p.trayInfoIdx.isNullOrBlank()) {
                                    trayInfoIdx = p.trayInfoIdx
                                    editedTrayInfoIdx = true
                                }
                            },
                            label = { Text(p.presetName.ifBlank { p.presetId }) },
                        )
                    }
                }
            }

            if (canSavePreset) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("Preset name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = presetId,
                        onValueChange = { presetId = it },
                        label = { Text("Preset ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (src in listOf("local", "cloud")) {
                        FilterChip(
                            selected = presetSource == src,
                            onClick = { presetSource = src },
                            label = { Text(src.replaceFirstChar { it.uppercase(Locale.US) }) },
                        )
                    }
                }
                FilledTonalButton(
                    enabled = !busy,
                    onClick = {
                        val cleanName = presetName.trim()
                        val cleanId = presetId.trim()
                        if (cleanName.isEmpty() || cleanId.isEmpty()) {
                            errorMessage = "Preset name and ID are required."
                            return@FilledTonalButton
                        }
                        runSlotOp {
                            val saved = session.printers.saveSlotPreset(
                                printerId = printerId,
                                amsId = amsId,
                                trayId = trayId,
                                presetId = cleanId,
                                presetName = cleanName,
                                presetSource = presetSource,
                                trayInfoIdx = trayInfoIdx.trim().takeIf { it.isNotEmpty() },
                            )
                            if (saved) {
                                loadPresets()
                                "Saved preset \"$cleanName\" for $slotTitle"
                            } else {
                                "API keys cannot save slot presets."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save slot preset")
                }
            } else if (session.profile.authMode == AuthMode.API_KEY) {
                Text(
                    text = "Saving slot presets requires an account sign-in.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showResetConfirm) {
        ConfirmDialog(
            title = "Reset $slotTitle?",
            body = "Clear the filament configuration and any saved preset for this slot?",
            confirmLabel = "Reset",
            destructive = true,
            onConfirm = {
                showResetConfirm = false
                runSlotOp("Reset $slotTitle", dismissAfter = true) {
                    session.printers.resetSlot(printerId, amsId, trayId)
                    null
                }
            },
            onDismiss = { showResetConfirm = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun KProfilesDialog(
    session: Session,
    printerId: Int,
    status: PrinterStatus?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val diameters = remember(status?.nozzles) {
        val reported = status?.nozzles
            ?.mapNotNull { it.nozzleDiameter?.trim()?.takeIf { d -> d.isNotEmpty() } }
            .orEmpty()
        (reported + listOf("0.2", "0.4", "0.6", "0.8")).distinct()
    }
    var selectedDiameter by remember(printerId, diameters) {
        mutableStateOf(
            status?.nozzles?.firstOrNull()?.nozzleDiameter?.trim()?.takeIf { it.isNotEmpty() }
                ?: "0.4",
        )
    }
    var extruderFilter by remember(printerId) { mutableStateOf<Int?>(null) }
    var reloadNonce by remember(session.api, printerId) { mutableIntStateOf(0) }
    var loading by remember(session.api, printerId) { mutableStateOf(true) }
    var profiles by remember(session.api, printerId) { mutableStateOf<List<KProfile>>(emptyList()) }
    var errorMessage by remember(session.api, printerId) { mutableStateOf<String?>(null) }

    LaunchedEffect(session.api, printerId, selectedDiameter, reloadNonce) {
        loading = true
        errorMessage = null
        try {
            profiles = session.printers.getKProfiles(printerId, selectedDiameter)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            errorMessage = apiErrorMessage(e, "Could not load K-profiles")
        } finally {
            loading = false
        }
    }

    val hasMultipleExtruders = profiles.map { it.extruderId }.distinct().size > 1 ||
        status?.nozzles.orEmpty().size >= 2
    val visibleProfiles = if (extruderFilter != null) {
        profiles.filter { it.extruderId == extruderFilter }
    } else {
        profiles
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "K-profiles",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { reloadNonce++ },
                    enabled = !loading,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh K-profiles")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (diameter in diameters) {
                    FilterChip(
                        selected = selectedDiameter == diameter,
                        onClick = { selectedDiameter = diameter },
                        label = { Text("$diameter mm") },
                    )
                }
            }

            if (hasMultipleExtruders) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((id, label) in listOf(null to "All extruders", 0 to "Right (0)", 1 to "Left (1)")) {
                        FilterChip(
                            selected = extruderFilter == id,
                            onClick = { extruderFilter = id },
                            label = { Text(label) },
                        )
                    }
                }
            }

            errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    visibleProfiles.isEmpty() && errorMessage == null -> {
                        Text(
                            text = "No K-profiles stored for $selectedDiameter mm nozzle.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    else -> {
                        for (profile in visibleProfiles) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = profile.name.ifBlank { "Slot #${profile.slotId}" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            CompactTag(label = "Slot ${profile.slotId}")
                                            if (profile.filamentId.isNotBlank()) {
                                                CompactTag(label = profile.filamentId)
                                            }
                                            profile.settingId?.let {
                                                CompactTag(label = it)
                                            }
                                            if (hasMultipleExtruders) {
                                                CompactTag(
                                                    label = if (profile.extruderId == 1) "Left" else "Right",
                                                )
                                            }
                                        }
                                    }
                                    CompactTag(
                                        label = "K ${profile.kValue}",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MotionAndAirductDialog(
    session: Session,
    printer: Printer,
    status: PrinterStatus?,
    canControl: Boolean,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val traits = remember(printer, status) { printer.traits(status) }
    val isOnline = status?.connected == true
    val isIdle = status?.isJobActive != true
    val isDualExtruder = traits.dualNozzle ||
        (printer.nozzleCount ?: 0) >= 2 ||
        status?.nozzles.orEmpty().size >= 2
    val showAirduct = traits.hasAirduct || status?.airductMode != null

    var xyStep by remember(printer.id) { mutableDoubleStateOf(10.0) }
    var extrudeLen by remember(printer.id) { mutableDoubleStateOf(10.0) }
    var busyKey by remember(session.api, printer.id) { mutableStateOf<String?>(null) }
    var errorMessage by remember(session.api, printer.id) { mutableStateOf<String?>(null) }

    val motionEnabled = canControl && isOnline && isIdle && busyKey == null
    val activeNozzleTemp = if (status?.activeNozzle == 1) status.nozzle2Temp else status?.nozzleTemp
    val nozzleHot = activeNozzleTemp != null && activeNozzleTemp >= 170.0
    val extruderEnabled = motionEnabled && nozzleHot

    fun runCmd(key: String, successMsg: String? = null, block: suspend () -> Unit) {
        if (busyKey != null) return
        scope.launch {
            busyKey = key
            errorMessage = null
            try {
                block()
                if (!successMsg.isNullOrBlank()) onMessage(successMsg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = apiErrorMessage(e, "Command failed")
            } finally {
                if (busyKey == key) busyKey = null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Motion & extruder",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

            when {
                !canControl -> SheetInlineBanner("You do not have control permission.", BannerTone.INFO)
                !isOnline -> SheetInlineBanner("Printer is offline.", BannerTone.WARNING)
                !isIdle -> SheetInlineBanner("XY and extruder jog are disabled while printing.", BannerTone.WARNING)
            }

            status?.position?.let { pos ->
                Text(
                    text = String.format(
                        Locale.US,
                        "Position: X %.1f · Y %.1f · Z %.1f mm",
                        pos.x,
                        pos.y,
                        pos.z,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (traits.canSendGcode) {
                SectionHeader(title = "XY jog")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (step in XY_JOG_STEPS_MM) {
                        FilterChip(
                            selected = xyStep == step,
                            enabled = motionEnabled,
                            onClick = { xyStep = step },
                            label = { Text("${formatDoubleCompact(step)} mm") },
                        )
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalIconButton(
                        enabled = motionEnabled,
                        onClick = { runCmd("yp") { session.printers.xyJog(printer.id, y = xyStep) } },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Y plus")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(
                            enabled = motionEnabled,
                            onClick = { runCmd("xm") { session.printers.xyJog(printer.id, x = -xyStep) } },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "X minus")
                        }
                        FilledTonalIconButton(
                            enabled = motionEnabled,
                            onClick = { runCmd("home", "Homing all axes") { session.printers.home(printer.id) } },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = "Home all axes")
                        }
                        FilledTonalIconButton(
                            enabled = motionEnabled,
                            onClick = { runCmd("xp") { session.printers.xyJog(printer.id, x = xyStep) } },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "X plus")
                        }
                    }
                    FilledTonalIconButton(
                        enabled = motionEnabled,
                        onClick = { runCmd("ym") { session.printers.xyJog(printer.id, y = -xyStep) } },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Y minus")
                    }
                }

                HorizontalDivider()
                SectionHeader(
                    title = "Extruder",
                    trailing = if (activeNozzleTemp != null) {
                        {
                            Text(
                                text = "${activeNozzleTemp.roundToInt()}°C",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (nozzleHot) StatusGreen else StatusAmber,
                            )
                        }
                    } else {
                        null
                    },
                )
                when {
                    activeNozzleTemp == null -> {
                        SheetInlineBanner(
                            message = "Nozzle temperature is unknown. Wait for a reading of at least 170°C before extruding or retracting.",
                            tone = BannerTone.WARNING,
                        )
                    }
                    activeNozzleTemp < 170.0 -> {
                        SheetInlineBanner(
                            message = "Nozzle is below 170°C (${activeNozzleTemp.roundToInt()}°C). Heat the nozzle before extruding or retracting.",
                            tone = BannerTone.WARNING,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (len in EXTRUDER_JOG_MM) {
                        FilterChip(
                            selected = extrudeLen == len,
                            enabled = motionEnabled,
                            onClick = { extrudeLen = len },
                            label = { Text("${formatDoubleCompact(len)} mm") },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        enabled = extruderEnabled,
                        onClick = {
                            runCmd("retract") { session.printers.extruderJog(printer.id, -extrudeLen) }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retract")
                    }
                    FilledTonalButton(
                        enabled = extruderEnabled,
                        onClick = {
                            runCmd("extrude") { session.printers.extruderJog(printer.id, extrudeLen) }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Extrude")
                    }
                }
            }

            if (isDualExtruder) {
                HorizontalDivider()
                SectionHeader(title = "Active extruder")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = status?.activeNozzle == 0,
                        enabled = motionEnabled,
                        onClick = {
                            runCmd("ext_0", "Selected right nozzle") {
                                session.printers.selectExtruder(printer.id, 0)
                            }
                        },
                        label = { Text("Right (0)") },
                    )
                    FilterChip(
                        selected = status?.activeNozzle == 1,
                        enabled = motionEnabled,
                        onClick = {
                            runCmd("ext_1", "Selected left nozzle") {
                                session.printers.selectExtruder(printer.id, 1)
                            }
                        },
                        label = { Text("Left (1)") },
                    )
                }
            }

            if (showAirduct) {
                HorizontalDivider()
                SectionHeader(title = "Airduct / vent mode")
                val airductEnabled = canControl && isOnline && busyKey == null
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = status?.airductMode == 0,
                        enabled = airductEnabled,
                        onClick = {
                            runCmd("air_cool", "Airduct set to cooling") {
                                session.printers.setAirductMode(printer.id, heating = false)
                            }
                        },
                        label = { Text("Cooling") },
                    )
                    FilterChip(
                        selected = status?.airductMode == 1,
                        enabled = airductEnabled,
                        onClick = {
                            runCmd("air_heat", "Airduct set to heating") {
                                session.printers.setAirductMode(printer.id, heating = true)
                            }
                        },
                        label = { Text("Heating") },
                    )
                }
            }

            Text(
                text = "Z bed jog stays on the printer detail screen behind the server safety check.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private data class ChartSample(
    val epochMs: Long?,
    val value: Double,
    val target: Double? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PrinterHistoryDialog(
    session: Session,
    printerId: Int,
    status: PrinterStatus?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val is24Hour = rememberIs24Hour()
    val amsUnits = status?.ams.orEmpty()

    var selectedTab by remember(printerId) { mutableIntStateOf(if (amsUnits.isNotEmpty()) 0 else 1) }
    var selectedHours by remember(printerId) { mutableIntStateOf(24) }
    var selectedAmsId by remember(printerId, amsUnits) {
        mutableIntStateOf(amsUnits.firstOrNull()?.id ?: 0)
    }
    var reloadNonce by remember(session.api, printerId) { mutableIntStateOf(0) }

    var amsLoading by remember(session.api, printerId) { mutableStateOf(false) }
    var amsHistory by remember(session.api, printerId) { mutableStateOf<AmsHistory?>(null) }
    var amsError by remember(session.api, printerId) { mutableStateOf<String?>(null) }

    var sensorLoading by remember(session.api, printerId) { mutableStateOf(false) }
    var sensorHistory by remember(session.api, printerId) { mutableStateOf<PrinterSensorHistory?>(null) }
    var sensorError by remember(session.api, printerId) { mutableStateOf<String?>(null) }

    LaunchedEffect(session.api, printerId, selectedTab, selectedAmsId, selectedHours, reloadNonce) {
        if (selectedTab != 0 || amsUnits.isEmpty()) return@LaunchedEffect
        amsLoading = true
        amsError = null
        try {
            amsHistory = session.printers.getAmsHistory(printerId, selectedAmsId, selectedHours)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            amsError = apiErrorMessage(e, "Could not load AMS history")
        } finally {
            amsLoading = false
        }
    }

    LaunchedEffect(session.api, printerId, selectedTab, selectedHours, reloadNonce) {
        if (selectedTab != 1) return@LaunchedEffect
        sensorLoading = true
        sensorError = null
        try {
            sensorHistory = session.printers.getSensorHistory(printerId, selectedHours)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            sensorError = apiErrorMessage(e, "Could not load sensor history")
        } finally {
            sensorLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "History",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { reloadNonce++ }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh history")
                }
            }

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("AMS history") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Sensor history") },
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for ((hrs, label) in HISTORY_RANGES) {
                    FilterChip(
                        selected = selectedHours == hrs,
                        onClick = { selectedHours = hrs },
                        label = { Text(label) },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (selectedTab == 0) {
                    if (amsUnits.isEmpty()) {
                        Text(
                            text = "No AMS units reported for this printer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            amsUnits.forEachIndexed { idx, unit ->
                                val id = unit.id ?: idx
                                FilterChip(
                                    selected = selectedAmsId == id,
                                    onClick = { selectedAmsId = id },
                                    label = { Text(unit.nameAt(idx)) },
                                )
                            }
                        }
                        amsError?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }
                        val hist = amsHistory
                        if (amsLoading && hist == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (hist != null) {
                            val humiditySamples = hist.data.mapNotNull { pt ->
                                pt.humidity?.let { ChartSample(pt.recordedAtEpochMs, it) }
                            }
                            val tempSamples = hist.data.mapNotNull { pt ->
                                pt.temperature?.let { ChartSample(pt.recordedAtEpochMs, it) }
                            }
                            if (humiditySamples.isEmpty() && tempSamples.isEmpty()) {
                                Text(
                                    text = "No AMS samples recorded in the last $selectedHours h.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                if (humiditySamples.isNotEmpty()) {
                                    HistorySparklineCard(
                                        title = "Humidity",
                                        unit = "%",
                                        samples = humiditySamples,
                                        lineColor = StatusBlue,
                                        minOverride = hist.minHumidity,
                                        maxOverride = hist.maxHumidity,
                                        avgOverride = hist.avgHumidity,
                                        is24Hour = is24Hour,
                                    )
                                }
                                if (tempSamples.isNotEmpty()) {
                                    HistorySparklineCard(
                                        title = "Temperature",
                                        unit = "°C",
                                        samples = tempSamples,
                                        lineColor = StatusAmber,
                                        minOverride = hist.minTemperature,
                                        maxOverride = hist.maxTemperature,
                                        avgOverride = hist.avgTemperature,
                                        is24Hour = is24Hour,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    sensorError?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }
                    val hist = sensorHistory
                    if (sensorLoading && hist == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (hist != null) {
                        val nonEmpty = hist.series.filter { s -> s.data.any { it.value != null } }
                        if (nonEmpty.isEmpty()) {
                            Text(
                                text = "No sensor history recorded in the last $selectedHours h.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            for (series in nonEmpty) {
                                val (title, color) = when (series.sensorKind) {
                                    "nozzle" -> "Nozzle" to MaterialTheme.colorScheme.error
                                    "nozzle_2" -> "Nozzle 2" to MaterialTheme.colorScheme.tertiary
                                    "bed" -> "Bed" to StatusAmber
                                    "chamber" -> "Chamber" to StatusGreen
                                    else -> series.sensorKind.replaceFirstChar { it.uppercase(Locale.US) } to
                                        MaterialTheme.colorScheme.primary
                                }
                                val samples = series.data.mapNotNull { pt ->
                                    pt.value?.let { ChartSample(pt.recordedAtEpochMs, it, pt.target) }
                                }
                                HistorySparklineCard(
                                    title = title,
                                    unit = "°C",
                                    samples = samples,
                                    lineColor = color,
                                    minOverride = series.minValue,
                                    maxOverride = series.maxValue,
                                    avgOverride = series.avgValue,
                                    is24Hour = is24Hour,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private fun sortChartSamples(samples: List<ChartSample>): List<ChartSample> {
    if (samples.size < 2) return samples
    val timed = samples.filter { it.epochMs != null }
    if (timed.size < 2) return samples
    val sortedTimed = timed.sortedBy { it.epochMs }
    if (sortedTimed.size == samples.size) return sortedTimed
    val iter = sortedTimed.iterator()
    return samples.map { if (it.epochMs != null) iter.next() else it }
}

@Composable
private fun HistorySparklineCard(
    title: String,
    unit: String,
    samples: List<ChartSample>,
    lineColor: Color,
    minOverride: Double?,
    maxOverride: Double?,
    avgOverride: Double?,
    is24Hour: Boolean,
) {
    if (samples.isEmpty()) return
    val ordered = remember(samples) { sortChartSamples(samples) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val values = ordered.map { it.value }
    val minVal = minOverride ?: values.min()
    val maxVal = maxOverride ?: values.max()
    val latestVal = values.last()
    val allY = buildList {
        addAll(values)
        ordered.forEach { it.target?.let(::add) }
    }
    val rawMinY = allY.min()
    val rawMaxY = allY.max()
    val spanY = (rawMaxY - rawMinY).let { if (it < 1e-6) 2.0 else it }
    val plotMinY = if (rawMaxY - rawMinY < 1e-6) rawMinY - 1.0 else rawMinY - spanY * 0.08
    val plotMaxY = if (rawMaxY - rawMinY < 1e-6) rawMaxY + 1.0 else rawMaxY + spanY * 0.08
    val plotSpanY = (plotMaxY - plotMinY).coerceAtLeast(1e-6)

    val startMs = ordered.first().epochMs
    val endMs = ordered.last().epochMs
    val useEpochX = startMs != null && endMs != null && endMs > startMs &&
        ordered.all { it.epochMs != null }

    fun fmt(v: Double): String = "${formatDoubleCompact(v)}$unit"

    fun fmtTime(epochMs: Long?): String {
        if (epochMs == null) return ""
        val pattern = if (is24Hour) "MM/dd HH:mm" else "MM/dd h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMs))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Now ${fmt(latestVal)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = lineColor,
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
            ) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                val w = size.width
                val h = size.height
                for (frac in listOf(0f, 0.5f, 1f)) {
                    val y = h * frac
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                fun xAt(index: Int, epochMs: Long?): Float {
                    if (ordered.size == 1) return w / 2f
                    return if (useEpochX && epochMs != null && startMs != null && endMs != null) {
                        ((epochMs - startMs).toFloat() / (endMs - startMs).toFloat()).coerceIn(0f, 1f) * w
                    } else {
                        (index.toFloat() / (ordered.size - 1).toFloat()) * w
                    }
                }

                fun yAt(value: Double): Float {
                    val norm = ((value - plotMinY) / plotSpanY).toFloat().coerceIn(0f, 1f)
                    return h - norm * h
                }

                if (ordered.any { it.target != null }) {
                    val targetPath = Path()
                    var started = false
                    ordered.forEachIndexed { i, pt ->
                        val t = pt.target
                        if (t != null) {
                            val x = xAt(i, pt.epochMs)
                            val y = yAt(t)
                            if (!started) {
                                targetPath.moveTo(x, y)
                                started = true
                            } else {
                                targetPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = targetPath,
                            color = lineColor.copy(alpha = 0.45f),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                            ),
                        )
                    }
                }

                if (ordered.size == 1) {
                    val pt = ordered.first()
                    drawCircle(
                        color = lineColor,
                        radius = 4.dp.toPx(),
                        center = Offset(w / 2f, yAt(pt.value)),
                    )
                    return@Canvas
                }

                val linePath = Path()
                val fillPath = Path()
                ordered.forEachIndexed { i, pt ->
                    val x = xAt(i, pt.epochMs)
                    val y = yAt(pt.value)
                    if (i == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                val lastX = xAt(ordered.lastIndex, ordered.last().epochMs)
                fillPath.lineTo(lastX, h)
                fillPath.close()

                drawPath(path = fillPath, color = lineColor.copy(alpha = 0.14f))
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val stats = buildList {
                    add("Min ${fmt(minVal)}")
                    avgOverride?.let { add("Avg ${fmt(it)}") }
                    add("Max ${fmt(maxVal)}")
                }.joinToString(" · ")
                Text(
                    text = stats,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val startText = fmtTime(startMs)
            val endText = fmtTime(endMs)
            if (startText.isNotEmpty() || endText.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = startText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = endText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

package tech.printbuddy.mobile.phone.ui.printers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.FirmwareUpdateInfo
import tech.printbuddy.mobile.phone.data.model.HaEntityCandidate
import tech.printbuddy.mobile.phone.data.model.PlateCheckResult
import tech.printbuddy.mobile.phone.data.model.PlateDetectionStatus
import tech.printbuddy.mobile.phone.data.model.PlateReference
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectConfig
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorConfig
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.webimport.openExternalUrl
import java.util.Locale

private val HA_SENSOR_ENTITY_REGEX = Regex("^(binary_sensor|sensor)\\.[a-z0-9_]+$")
private val HA_SELECT_ENTITY_REGEX = Regex("^(select|input_select)\\.[a-z0-9_]+$")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FirmwareUpdateDialog(
    info: FirmwareUpdateInfo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var openError by remember(info) { mutableStateOf<String?>(null) }
    val safeDownloadUrl = remember(info.downloadUrl) {
        info.downloadUrl?.trim()?.takeIf { it.startsWith("https://") }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Firmware update")
                val subtitle = listOfNotNull(
                    info.printerName.trim().takeIf { it.isNotEmpty() },
                    info.model?.trim()?.takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${info.currentVersion ?: "Unknown"} → ${info.latestVersion ?: "Unknown"}",
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (info.updateAvailable) {
                            CompactTag(
                                label = "Available",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }

                val notes = info.releaseNotes?.trim()?.takeIf { it.isNotEmpty() }
                if (notes != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Release notes",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = notes,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (info.availableVersions.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Available versions",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    for (version in info.availableVersions) {
                        val verUrl = version.downloadUrl?.trim()?.takeIf { it.startsWith("https://") }
                        val releaseDate = version.releaseTime?.let { raw ->
                            DateTimeUtils.parseUtcEpochMillis(raw)
                                ?.let { DateTimeUtils.formatShortDate(it) }
                                ?: raw
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = version.version,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    CompactTag(
                                        label = if (version.fileAvailable) "File available" else "Info only",
                                    )
                                    if (!releaseDate.isNullOrBlank()) {
                                        Text(
                                            text = releaseDate,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                val verNotes = version.releaseNotes?.trim()?.takeIf { it.isNotEmpty() }
                                if (verNotes != null) {
                                    Text(
                                        text = verNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (verUrl != null && verUrl != safeDownloadUrl) {
                                    TextButton(
                                        onClick = {
                                            openError = null
                                            openExternalUrl(context, verUrl) { openError = it }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open download")
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Install firmware from the printer screen or official release instructions. This app does not flash firmware.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val currentError = openError
                if (currentError != null) {
                    SheetInlineBanner(message = currentError, tone = BannerTone.ERROR)
                }
            }
        },
        confirmButton = {
            if (safeDownloadUrl != null) {
                FilledTonalButton(
                    onClick = {
                        openError = null
                        openExternalUrl(context, safeDownloadUrl) { openError = it }
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Open download")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlateDetectionDialog(
    session: Session,
    printer: Printer,
    currentUser: CurrentUser?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val is24Hour = rememberIs24Hour()
    val canUpdate = remember(currentUser, session.profile.authMode) {
        hasPermission(currentUser, session.profile.authMode, Permissions.PRINTERS_UPDATE)
    }

    var loading by remember(session.api, printer.id) { mutableStateOf(true) }
    var status by remember(session.api, printer.id) { mutableStateOf<PlateDetectionStatus?>(null) }
    var unavailable by remember(session.api, printer.id) { mutableStateOf(false) }
    var references by remember(session.api, printer.id) { mutableStateOf<List<PlateReference>>(emptyList()) }
    var maxReferences by remember(session.api, printer.id) { mutableIntStateOf(5) }
    var checkResult by remember(session.api, printer.id) { mutableStateOf<PlateCheckResult?>(null) }
    var checking by remember(session.api, printer.id) { mutableStateOf(false) }
    var calibrating by remember(session.api, printer.id) { mutableStateOf(false) }
    var calibrateLabel by remember(session.api, printer.id) { mutableStateOf("") }
    var busyRefIndex by remember(session.api, printer.id) { mutableStateOf<Int?>(null) }
    var renameTarget by remember(session.api, printer.id) { mutableStateOf<PlateReference?>(null) }
    var deleteTarget by remember(session.api, printer.id) { mutableStateOf<PlateReference?>(null) }
    var errorMessage by remember(session.api, printer.id) { mutableStateOf<String?>(null) }
    var infoMessage by remember(session.api, printer.id) { mutableStateOf<String?>(null) }
    var thumbVersion by remember(session.api, printer.id) { mutableIntStateOf(0) }
    var referencesStale by remember(session.api, printer.id) { mutableStateOf(true) }
    var plateLoadGen by remember(session.api, printer.id) { mutableIntStateOf(0) }

    fun isRefMutationBusy(): Boolean = calibrating || busyRefIndex != null
    val refMutationBusy = isRefMutationBusy()

    suspend fun loadPlateState() {
        val gen = ++plateLoadGen
        loading = true
        referencesStale = true
        errorMessage = null
        try {
            val fetchedStatus = session.integrations.getPlateDetectionStatus(printer.id)
            if (gen != plateLoadGen) return
            if (fetchedStatus == null) {
                status = null
                unavailable = true
                references = emptyList()
                referencesStale = false
                return
            }
            status = fetchedStatus
            maxReferences = fetchedStatus.maxReferences
            unavailable = false
            if (fetchedStatus.available) {
                try {
                    val (refs, max) = session.integrations.listPlateReferences(printer.id)
                    if (gen != plateLoadGen) return
                    references = refs
                    maxReferences = max
                    referencesStale = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    if (gen != plateLoadGen) return
                    if (e.isIntegrationUnsupported()) {
                        references = emptyList()
                        referencesStale = false
                    } else {
                        errorMessage = apiErrorMessage(e, "Could not load calibration references")
                    }
                }
            } else {
                references = emptyList()
                referencesStale = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (gen != plateLoadGen) return
            errorMessage = apiErrorMessage(e, "Could not load plate detection status")
        } finally {
            if (gen == plateLoadGen) loading = false
        }
    }

    LaunchedEffect(session.api, printer.id) {
        loadPlateState()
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
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Plate detection",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = printer.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { scope.launch { loadPlateState() } },
                    enabled = !loading && !checking && !refMutationBusy,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh plate detection")
                }
            }

            errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }
            infoMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.INFO) }

            val currentStatus = status
            when {
                loading && currentStatus == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                unavailable -> {
                    SheetInlineBanner(
                        message = "Plate detection is not available on this server.",
                        tone = BannerTone.INFO,
                    )
                }
                currentStatus == null -> {
                    OutlinedButton(
                        onClick = { scope.launch { loadPlateState() } },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Retry")
                    }
                }
                else -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                val (badgeLabel, badgeColor) = when {
                                    !currentStatus.available -> "Unavailable" to MaterialTheme.colorScheme.outline
                                    currentStatus.calibrated -> "Calibrated" to StatusGreen
                                    else -> "Not calibrated" to StatusAmber
                                }
                                StatusChip(label = badgeLabel, color = badgeColor)
                                val refCount = maxOf(references.size, currentStatus.referenceCount)
                                CompactTag(label = "$refCount / $maxReferences refs")
                                if (currentStatus.available) {
                                    CompactTag(
                                        label = if (currentStatus.chamberLight) "Light on" else "Light off",
                                    )
                                }
                                currentStatus.plateType?.let { CompactTag(label = it) }
                            }
                            currentStatus.message?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (currentStatus.available && !currentStatus.chamberLight) {
                        SheetInlineBanner(
                            message = "Chamber light is off. Turn on the chamber light for reliable empty-plate detection.",
                            tone = BannerTone.WARNING,
                        )
                    }

                    if (currentStatus.available) {
                        Button(
                            onClick = {
                                if (checking || isRefMutationBusy()) return@Button
                                checking = true
                                checkResult = null
                                errorMessage = null
                                infoMessage = null
                                scope.launch {
                                    try {
                                        val res = session.integrations.checkPlate(printer.id)
                                        checkResult = res
                                        maxReferences = res.maxReferences
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Throwable) {
                                        errorMessage = apiErrorMessage(e, "Plate check failed")
                                    } finally {
                                        checking = false
                                    }
                                }
                            },
                            enabled = !checking && !refMutationBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (checking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text("Checking plate…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CropFree,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text("Check plate")
                            }
                        }

                        val result = checkResult
                        if (result != null) {
                            PlateCheckResultCard(result = result)
                        }

                        if (canUpdate) {
                            HorizontalDivider()
                            SectionHeader(title = "Calibrate empty plate")
                            OutlinedTextField(
                                value = calibrateLabel,
                                onValueChange = { calibrateLabel = it },
                                label = { Text("Reference label (optional)") },
                                placeholder = { Text("e.g. Textured PEI") },
                                singleLine = true,
                                enabled = !refMutationBusy && !checking && !loading && !referencesStale,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (isRefMutationBusy() || checking || loading || referencesStale) {
                                        return@FilledTonalButton
                                    }
                                    calibrating = true
                                    referencesStale = true
                                    errorMessage = null
                                    infoMessage = null
                                    scope.launch {
                                        try {
                                            val label = calibrateLabel.trim().takeIf { it.isNotEmpty() }
                                            val res = session.integrations.calibratePlate(
                                                printerId = printer.id,
                                                label = label,
                                            )
                                            if (res.success) {
                                                calibrateLabel = ""
                                                infoMessage = res.message ?: "Saved empty-plate reference."
                                                thumbVersion++
                                                loadPlateState()
                                            } else {
                                                errorMessage = res.message ?: "Calibration failed."
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            errorMessage = apiErrorMessage(e, "Calibration failed")
                                        } finally {
                                            calibrating = false
                                        }
                                    }
                                },
                                enabled = !refMutationBusy && !checking && !loading && !referencesStale,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (calibrating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                    Text("Capturing reference…")
                                } else {
                                    Text("Calibrate empty plate")
                                }
                            }
                        }

                        HorizontalDivider()
                        SectionHeader(title = "Saved references (${references.size}/$maxReferences)")
                        if (referencesStale && !loading && !refMutationBusy) {
                            SheetInlineBanner(
                                message = "Saved references may be out of date. Refresh before calibrating, editing, or deleting.",
                                tone = BannerTone.WARNING,
                            )
                        }
                        if (references.isEmpty()) {
                            Text(
                                text = "No calibration references saved yet. Ensure the build plate is empty before calibrating.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            for (ref in references) {
                                PlateReferenceRow(
                                    session = session,
                                    printerId = printer.id,
                                    reference = ref,
                                    thumbVersion = thumbVersion,
                                    is24Hour = is24Hour,
                                    canUpdate = canUpdate,
                                    busy = busyRefIndex == ref.index,
                                    actionsEnabled = !refMutationBusy && !loading && !referencesStale,
                                    onRename = { if (!isRefMutationBusy() && !loading && !referencesStale) renameTarget = ref },
                                    onDelete = { if (!isRefMutationBusy() && !loading && !referencesStale) deleteTarget = ref },
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    val activeRename = renameTarget
    if (activeRename != null) {
        var draft by remember(activeRename) { mutableStateOf(activeRename.label.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename reference") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = !refMutationBusy && !referencesStale,
                    onClick = {
                        if (isRefMutationBusy() || referencesStale) return@Button
                        renameTarget = null
                        val idx = activeRename.index
                        busyRefIndex = idx
                        referencesStale = true
                        errorMessage = null
                        scope.launch {
                            try {
                                session.integrations.updatePlateReferenceLabel(printer.id, idx, draft)
                                loadPlateState()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                errorMessage = apiErrorMessage(e, "Could not rename reference")
                            } finally {
                                if (busyRefIndex == idx) busyRefIndex = null
                            }
                        }
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    val activeDelete = deleteTarget
    if (activeDelete != null) {
        ConfirmDialog(
            title = "Delete reference?",
            body = "Remove \"${activeDelete.label ?: "Reference #${activeDelete.index + 1}"}\" from plate detection?",
            confirmLabel = "Delete",
            destructive = true,
            confirmEnabled = !refMutationBusy && !referencesStale,
            onConfirm = {
                deleteTarget = null
                if (!isRefMutationBusy() && !referencesStale) {
                    val idx = activeDelete.index
                    busyRefIndex = idx
                    referencesStale = true
                    errorMessage = null
                    scope.launch {
                        try {
                            session.integrations.deletePlateReference(printer.id, idx)
                            thumbVersion++
                            loadPlateState()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            errorMessage = apiErrorMessage(e, "Could not delete reference")
                        } finally {
                            if (busyRefIndex == idx) busyRefIndex = null
                        }
                    }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlateCheckResultCard(result: PlateCheckResult) {
    val (label, color) = when {
        result.needsCalibration -> "Needs calibration" to StatusAmber
        !result.failureReason.isNullOrBlank() -> "Check failed" to MaterialTheme.colorScheme.error
        result.isEmpty -> "Empty" to StatusGreen
        else -> "Not empty" to MaterialTheme.colorScheme.error
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(label = label, color = color)
                result.confidence?.let { raw ->
                    val pct = (if (raw <= 1.0) raw * 100.0 else raw).coerceIn(0.0, 100.0)
                    CompactTag(label = String.format(Locale.US, "Confidence %.0f%%", pct))
                }
                result.differencePercent?.let { diff ->
                    CompactTag(label = String.format(Locale.US, "Diff %.1f%%", diff))
                }
            }
            result.message?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.bodySmall)
            }
            result.failureReason?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (result.lightWarning) {
                Text(
                    text = "Chamber light was off during this check.",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusAmber,
                )
            }
        }
    }
}

@Composable
private fun PlateReferenceRow(
    session: Session,
    printerId: Int,
    reference: PlateReference,
    thumbVersion: Int,
    is24Hour: Boolean,
    canUpdate: Boolean,
    busy: Boolean,
    actionsEnabled: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val timestampText = remember(reference.timestamp, is24Hour) {
        reference.timestamp?.let { raw ->
            DateTimeUtils.parseUtcEpochMillis(raw)
                ?.let { DateTimeUtils.formatShortDateTime(it, is24Hour) }
                ?: raw
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlateReferenceThumbnail(
                session = session,
                printerId = printerId,
                index = reference.index,
                version = thumbVersion,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = reference.label ?: "Reference #${reference.index + 1}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!timestampText.isNullOrBlank()) {
                    Text(
                        text = timestampText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (canUpdate) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(
                        onClick = onRename,
                        enabled = actionsEnabled,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Rename reference",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = actionsEnabled,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete reference",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = if (actionsEnabled) 1f else 0.38f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlateReferenceThumbnail(
    session: Session,
    printerId: Int,
    index: Int,
    version: Int,
) {
    var bitmap by remember(session.api, printerId, index, version) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(session.api, printerId, index, version) { mutableStateOf(false) }

    LaunchedEffect(session.api, printerId, index, version) {
        bitmap = null
        failed = false
        try {
            val decoded = withContext(Dispatchers.IO) {
                val bytes = session.integrations.fetchPlateReferenceThumbnail(printerId, index)
                decodeThumbnailBitmap(bytes, maxDimensionPx = 256)?.asImageBitmap()
            }
            if (decoded != null) {
                bitmap = decoded
            } else {
                failed = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            failed = true
        }
    }

    Box(
        modifier = Modifier
            .size(width = 72.dp, height = 54.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val img = bitmap
        when {
            img != null -> {
                Image(
                    bitmap = img,
                    contentDescription = "Reference ${index + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            failed -> {
                Icon(
                    imageVector = Icons.Rounded.VideocamOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            else -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

private fun decodeThumbnailBitmap(bytes: ByteArray, maxDimensionPx: Int): Bitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) return null
    var sample = 1
    while ((w / (sample * 2)) >= maxDimensionPx && (h / (sample * 2)) >= maxDimensionPx) {
        sample *= 2
    }
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        },
    )
}

private sealed interface HaSensorEditorTarget {
    data object Create : HaSensorEditorTarget
    data class Edit(val config: PrinterHaSensorConfig) : HaSensorEditorTarget
}

private sealed interface HaSelectEditorTarget {
    data object Create : HaSelectEditorTarget
    data class Edit(val config: PrinterHaSelectConfig) : HaSelectEditorTarget
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ManageHomeAssistantDialog(
    session: Session,
    printer: Printer,
    currentUser: CurrentUser?,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val authMode = session.profile.authMode
    val canCreate = remember(currentUser, authMode) {
        hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_CREATE)
    }
    val canUpdate = remember(currentUser, authMode) {
        hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_UPDATE)
    }
    val canDelete = remember(currentUser, authMode) {
        hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_DELETE)
    }

    var selectedTab by remember(session.api, printer.id) { mutableIntStateOf(0) }
    var loading by remember(session.api, printer.id) { mutableStateOf(true) }
    var sensors by remember(session.api, printer.id) { mutableStateOf<List<PrinterHaSensorConfig>>(emptyList()) }
    var selects by remember(session.api, printer.id) { mutableStateOf<List<PrinterHaSelectConfig>>(emptyList()) }
    var sensorsUnsupported by remember(session.api, printer.id) { mutableStateOf(false) }
    var selectsUnsupported by remember(session.api, printer.id) { mutableStateOf(false) }
    var errorMessage by remember(session.api, printer.id) { mutableStateOf<String?>(null) }
    var sensorEditor by remember(session.api, printer.id) { mutableStateOf<HaSensorEditorTarget?>(null) }
    var selectEditor by remember(session.api, printer.id) { mutableStateOf<HaSelectEditorTarget?>(null) }
    var deleteSensor by remember(session.api, printer.id) { mutableStateOf<PrinterHaSensorConfig?>(null) }
    var deleteSelect by remember(session.api, printer.id) { mutableStateOf<PrinterHaSelectConfig?>(null) }

    suspend fun loadLists() {
        loading = true
        errorMessage = null
        try {
            try {
                sensors = session.integrations.listHaSensors(printer.id)
                sensorsUnsupported = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isIntegrationUnsupported() || e.isForbidden) {
                    sensorsUnsupported = true
                    sensors = emptyList()
                } else {
                    errorMessage = apiErrorMessage(e, "Could not load HA sensors")
                }
            }
            try {
                selects = session.integrations.listHaSelects(printer.id)
                selectsUnsupported = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isIntegrationUnsupported() || e.isForbidden) {
                    selectsUnsupported = true
                    selects = emptyList()
                } else if (errorMessage == null) {
                    errorMessage = apiErrorMessage(e, "Could not load HA selects")
                }
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(session.api, printer.id) {
        loadLists()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Home Assistant",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = printer.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { scope.launch { loadLists() } },
                    enabled = !loading,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Home Assistant items")
                }
            }

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Sensors (${sensors.size})") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Selects (${selects.size})") },
                )
            }

            errorMessage?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (loading && sensors.isEmpty() && selects.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (selectedTab == 0) {
                    if (sensorsUnsupported) {
                        SheetInlineBanner(
                            message = "Home Assistant sensors are not available on this server.",
                            tone = BannerTone.INFO,
                        )
                    } else {
                        if (canCreate) {
                            FilledTonalButton(
                                onClick = { sensorEditor = HaSensorEditorTarget.Create },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add sensor")
                            }
                        }
                        if (sensors.isEmpty()) {
                            Text(
                                text = "No Home Assistant sensors linked to this printer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        } else {
                            for (sensor in sensors) {
                                HaSensorConfigRow(
                                    sensor = sensor,
                                    canUpdate = canUpdate,
                                    canDelete = canDelete,
                                    onEdit = { sensorEditor = HaSensorEditorTarget.Edit(sensor) },
                                    onDelete = { deleteSensor = sensor },
                                )
                            }
                        }
                    }
                } else {
                    if (selectsUnsupported) {
                        SheetInlineBanner(
                            message = "Home Assistant selects are not available on this server.",
                            tone = BannerTone.INFO,
                        )
                    } else {
                        if (canCreate) {
                            FilledTonalButton(
                                onClick = { selectEditor = HaSelectEditorTarget.Create },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add select")
                            }
                        }
                        if (selects.isEmpty()) {
                            Text(
                                text = "No Home Assistant selects linked to this printer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        } else {
                            for (select in selects) {
                                HaSelectConfigRow(
                                    select = select,
                                    canUpdate = canUpdate,
                                    canDelete = canDelete,
                                    onEdit = { selectEditor = HaSelectEditorTarget.Edit(select) },
                                    onDelete = { deleteSelect = select },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    val activeSensorEditor = sensorEditor
    if (activeSensorEditor != null) {
        HaSensorEditorDialog(
            session = session,
            printerId = printer.id,
            existing = (activeSensorEditor as? HaSensorEditorTarget.Edit)?.config,
            onDismiss = { sensorEditor = null },
            onSaved = {
                sensorEditor = null
                onChanged()
                scope.launch { loadLists() }
            },
        )
    }

    val activeSelectEditor = selectEditor
    if (activeSelectEditor != null) {
        HaSelectEditorDialog(
            session = session,
            printerId = printer.id,
            existing = (activeSelectEditor as? HaSelectEditorTarget.Edit)?.config,
            onDismiss = { selectEditor = null },
            onSaved = {
                selectEditor = null
                onChanged()
                scope.launch { loadLists() }
            },
        )
    }

    val pendingDeleteSensor = deleteSensor
    if (pendingDeleteSensor != null) {
        ConfirmDialog(
            title = "Remove sensor?",
            body = "Unlink \"${pendingDeleteSensor.name}\" (${pendingDeleteSensor.entityId}) from ${printer.name}?",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                deleteSensor = null
                scope.launch {
                    errorMessage = null
                    try {
                        session.integrations.deleteHaSensor(pendingDeleteSensor.id)
                        onChanged()
                        loadLists()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        errorMessage = apiErrorMessage(e, "Could not remove sensor")
                    }
                }
            },
            onDismiss = { deleteSensor = null },
        )
    }

    val pendingDeleteSelect = deleteSelect
    if (pendingDeleteSelect != null) {
        ConfirmDialog(
            title = "Remove select?",
            body = "Unlink \"${pendingDeleteSelect.name}\" (${pendingDeleteSelect.entityId}) from ${printer.name}?",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                deleteSelect = null
                scope.launch {
                    errorMessage = null
                    try {
                        session.integrations.deleteHaSelect(pendingDeleteSelect.id)
                        onChanged()
                        loadLists()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        errorMessage = apiErrorMessage(e, "Could not remove select")
                    }
                }
            },
            onDismiss = { deleteSelect = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HaSensorConfigRow(
    sensor: PrinterHaSensorConfig,
    canUpdate: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = sensor.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = sensor.entityId,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CompactTag(label = sensor.kind)
                    sensor.unit?.let { CompactTag(label = it) }
                    sensor.lastState?.let { CompactTag(label = "Last: $it") }
                    sensor.alertState?.let { CompactTag(label = "Alert: $it") }
                    sensor.alertBelow?.let { CompactTag(label = "< ${formatDoubleCompact(it)}") }
                    sensor.alertAbove?.let { CompactTag(label = "> ${formatDoubleCompact(it)}") }
                    if (sensor.blockPrint) {
                        CompactTag(
                            label = "Blocks print",
                            containerColor = StatusAmber.copy(alpha = 0.2f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (sensor.notifyOnAlert) CompactTag(label = "Notify")
                    if (!sensor.showOnPrinterCard) CompactTag(label = "Hidden on card")
                }
            }
            if (canUpdate) {
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit sensor", modifier = Modifier.size(18.dp))
                }
            }
            if (canDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete sensor",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HaSelectConfigRow(
    select: PrinterHaSelectConfig,
    canUpdate: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = select.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = select.entityId,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    select.lastState?.let { CompactTag(label = it) }
                    if (select.showOnPrinterCard) CompactTag(label = "Card")
                    if (select.showInCameraView) CompactTag(label = "Camera")
                }
            }
            if (canUpdate) {
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit select", modifier = Modifier.size(18.dp))
                }
            }
            if (canDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete select",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HaEntityPickerSection(
    placeholder: String,
    searchEntities: suspend (String?) -> List<HaEntityCandidate>,
    onPick: (HaEntityCandidate) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<HaEntityCandidate>>(emptyList()) }

    LaunchedEffect(expanded, query) {
        if (!expanded) return@LaunchedEffect
        delay(250L)
        loading = true
        error = null
        try {
            results = searchEntities(query.trim().takeIf { it.isNotEmpty() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = apiErrorMessage(e, "Could not search Home Assistant entities")
        } finally {
            loading = false
        }
    }

    OutlinedButton(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (expanded) "Hide entity picker" else "Pick from Home Assistant")
    }

    if (expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = placeholder,
            )
            error?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            } else if (results.isEmpty() && error == null) {
                Text(
                    text = "No matching entities found.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        for (candidate in results) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPick(candidate)
                                        expanded = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = candidate.friendlyName,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildString {
                                    append(candidate.entityId)
                                    candidate.state?.let { append(" · $it") }
                                    candidate.unitOfMeasurement?.let { append(" $it") }
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HaSensorEditorDialog(
    session: Session,
    printerId: Int,
    existing: PrinterHaSensorConfig?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entityId by remember(existing) { mutableStateOf(existing?.entityId.orEmpty()) }
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var kind by remember(existing) { mutableStateOf(existing?.kind ?: "numeric") }
    var deviceClass by remember(existing) { mutableStateOf(existing?.deviceClass) }
    var unit by remember(existing) { mutableStateOf(existing?.unit.orEmpty()) }
    var alertState by remember(existing) { mutableStateOf(existing?.alertState) }
    var alertAbove by remember(existing) { mutableStateOf(existing?.alertAbove?.toString().orEmpty()) }
    var alertBelow by remember(existing) { mutableStateOf(existing?.alertBelow?.toString().orEmpty()) }
    var blockPrint by remember(existing) { mutableStateOf(existing?.blockPrint == true) }
    var notifyOnAlert by remember(existing) { mutableStateOf(existing?.notifyOnAlert == true) }
    var showOnCard by remember(existing) { mutableStateOf(existing?.showOnPrinterCard != false) }
    var saving by remember(existing) { mutableStateOf(false) }
    var error by remember(existing) { mutableStateOf<String?>(null) }

    val parsedAbove = alertAbove.trim().toDoubleOrNull()
    val parsedBelow = alertBelow.trim().toDoubleOrNull()
    val hasAlertCondition = if (kind == "binary") {
        alertState != null
    } else {
        parsedAbove != null || parsedBelow != null
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (existing == null) "Add HA sensor" else "Edit HA sensor") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                error?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

                HaEntityPickerSection(
                    placeholder = "Search sensor or binary_sensor…",
                    searchEntities = { session.integrations.searchHaSensorEntities(it) },
                    onPick = { candidate ->
                        entityId = candidate.entityId
                        if (name.isBlank() || existing == null) {
                            name = candidate.friendlyName.take(100)
                        }
                        kind = if (candidate.domain == "binary_sensor" ||
                            candidate.entityId.startsWith("binary_sensor.")
                        ) {
                            "binary"
                        } else {
                            "numeric"
                        }
                        deviceClass = candidate.deviceClass
                        if (!candidate.unitOfMeasurement.isNullOrBlank()) {
                            unit = candidate.unitOfMeasurement.take(16)
                        }
                        error = null
                    },
                )

                OutlinedTextField(
                    value = entityId,
                    onValueChange = { raw ->
                        entityId = raw
                        val trimmed = raw.trim()
                        if (trimmed.startsWith("binary_sensor.")) {
                            kind = "binary"
                        } else if (trimmed.startsWith("sensor.")) {
                            kind = "numeric"
                        }
                        error = null
                    },
                    label = { Text("Entity ID") },
                    placeholder = { Text("sensor.chamber_temp") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(100)
                        error = null
                    },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Kind",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = kind == "numeric",
                            onClick = { kind = "numeric" },
                            label = { Text("Numeric (sensor)") },
                        )
                        FilterChip(
                            selected = kind == "binary",
                            onClick = { kind = "binary" },
                            label = { Text("Binary (binary_sensor)") },
                        )
                    }
                }

                if (kind == "numeric") {
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it.take(16) },
                        label = { Text("Unit (optional)") },
                        placeholder = { Text("°C, %, W") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = alertBelow,
                            onValueChange = {
                                alertBelow = it
                                error = null
                            },
                            label = { Text("Alert below") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = alertAbove,
                            onValueChange = {
                                alertAbove = it
                                error = null
                            },
                            label = { Text("Alert above") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Alert state",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((value, label) in listOf(null to "None", "on" to "on", "off" to "off")) {
                                FilterChip(
                                    selected = alertState == value,
                                    onClick = { alertState = value },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }

                SwitchRow(
                    label = "Show on printer card",
                    checked = showOnCard,
                    onCheckedChange = { showOnCard = it },
                )
                SwitchRow(
                    label = "Block print when alerting",
                    subtitle = if (!hasAlertCondition) "Set an alert condition first" else null,
                    checked = blockPrint && hasAlertCondition,
                    enabled = hasAlertCondition,
                    onCheckedChange = { blockPrint = it },
                )
                SwitchRow(
                    label = "Notify on alert",
                    subtitle = if (!hasAlertCondition) "Set an alert condition first" else null,
                    checked = notifyOnAlert && hasAlertCondition,
                    enabled = hasAlertCondition,
                    onCheckedChange = { notifyOnAlert = it },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    val cleanEntity = entityId.trim()
                    val cleanName = name.trim()
                    if (!HA_SENSOR_ENTITY_REGEX.matches(cleanEntity)) {
                        error = "Entity ID must start with sensor. or binary_sensor. (lowercase letters, digits, underscores)."
                        return@Button
                    }
                    if (cleanName.isEmpty()) {
                        error = "Display name is required."
                        return@Button
                    }
                    val expectedKind = if (cleanEntity.startsWith("binary_sensor.")) "binary" else "numeric"
                    if (kind != expectedKind) {
                        error = "Kind must be $expectedKind for $cleanEntity."
                        return@Button
                    }
                    if (kind == "numeric") {
                        if (alertAbove.isNotBlank() && parsedAbove == null) {
                            error = "Alert above must be a valid number."
                            return@Button
                        }
                        if (alertBelow.isNotBlank() && parsedBelow == null) {
                            error = "Alert below must be a valid number."
                            return@Button
                        }
                        if (parsedAbove != null && parsedBelow != null && parsedBelow >= parsedAbove) {
                            error = "Alert below must be lower than alert above."
                            return@Button
                        }
                    }
                    val effectiveBlock = blockPrint && hasAlertCondition
                    val effectiveNotify = notifyOnAlert && hasAlertCondition
                    val body = JSONObject().apply {
                        if (existing == null) put("printer_id", printerId)
                        put("name", cleanName)
                        put("entity_id", cleanEntity)
                        put("kind", kind)
                        put("device_class", deviceClass ?: JSONObject.NULL)
                        put("unit", if (kind == "numeric") unit.trim().takeIf { it.isNotEmpty() } ?: JSONObject.NULL else JSONObject.NULL)
                        put("alert_state", if (kind == "binary") alertState ?: JSONObject.NULL else JSONObject.NULL)
                        put("alert_above", if (kind == "numeric" && parsedAbove != null) parsedAbove else JSONObject.NULL)
                        put("alert_below", if (kind == "numeric" && parsedBelow != null) parsedBelow else JSONObject.NULL)
                        put("block_print", effectiveBlock)
                        put("notify_on_alert", effectiveNotify)
                        put("show_on_printer_card", showOnCard)
                    }
                    scope.launch {
                        saving = true
                        error = null
                        try {
                            if (existing == null) {
                                session.integrations.createHaSensor(body)
                            } else {
                                session.integrations.updateHaSensor(existing.id, body)
                            }
                            onSaved()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            error = apiErrorMessage(e, "Could not save sensor")
                        } finally {
                            saving = false
                        }
                    }
                },
            ) {
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun HaSelectEditorDialog(
    session: Session,
    printerId: Int,
    existing: PrinterHaSelectConfig?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entityId by remember(existing) { mutableStateOf(existing?.entityId.orEmpty()) }
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var showOnCard by remember(existing) { mutableStateOf(existing?.showOnPrinterCard != false) }
    var showInCamera by remember(existing) { mutableStateOf(existing?.showInCameraView == true) }
    var saving by remember(existing) { mutableStateOf(false) }
    var error by remember(existing) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (existing == null) "Add HA select" else "Edit HA select") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                error?.let { SheetInlineBanner(message = it, tone = BannerTone.ERROR) }

                HaEntityPickerSection(
                    placeholder = "Search select or input_select…",
                    searchEntities = { session.integrations.searchHaSelectEntities(it) },
                    onPick = { candidate ->
                        entityId = candidate.entityId
                        if (name.isBlank() || existing == null) {
                            name = candidate.friendlyName.take(100)
                        }
                        error = null
                    },
                )

                OutlinedTextField(
                    value = entityId,
                    onValueChange = {
                        entityId = it
                        error = null
                    },
                    label = { Text("Entity ID") },
                    placeholder = { Text("select.camera_lens") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(100)
                        error = null
                    },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                SwitchRow(
                    label = "Show on printer card",
                    checked = showOnCard,
                    onCheckedChange = { showOnCard = it },
                )
                SwitchRow(
                    label = "Show in camera view",
                    checked = showInCamera,
                    onCheckedChange = { showInCamera = it },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    val cleanEntity = entityId.trim()
                    val cleanName = name.trim()
                    if (!HA_SELECT_ENTITY_REGEX.matches(cleanEntity)) {
                        error = "Entity ID must start with select. or input_select. (lowercase letters, digits, underscores)."
                        return@Button
                    }
                    if (cleanName.isEmpty()) {
                        error = "Display name is required."
                        return@Button
                    }
                    val body = JSONObject().apply {
                        if (existing == null) put("printer_id", printerId)
                        put("name", cleanName)
                        put("entity_id", cleanEntity)
                        put("show_on_printer_card", showOnCard)
                        put("show_in_camera_view", showInCamera)
                    }
                    scope.launch {
                        saving = true
                        error = null
                        try {
                            if (existing == null) {
                                session.integrations.createHaSelect(body)
                            } else {
                                session.integrations.updateHaSelect(existing.id, body)
                            }
                            onSaved()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            error = apiErrorMessage(e, "Could not save select")
                        } finally {
                            saving = false
                        }
                    }
                },
            ) {
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

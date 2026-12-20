package tech.printbuddy.mobile.phone.ui.inventory

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.data.model.FilamentSpool
import tech.printbuddy.mobile.phone.data.model.OfdSpoolPrefill
import tech.printbuddy.mobile.phone.data.model.normalizeTagUid
import tech.printbuddy.mobile.phone.data.nfc.NfcAvailability
import tech.printbuddy.mobile.phone.data.nfc.NfcScanResult
import tech.printbuddy.mobile.phone.data.nfc.OpenPrintTagData
import tech.printbuddy.mobile.phone.data.nfc.OpenPrintTagNfcReader
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.SearchField
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Modal bottom sheet that activates Android NFC reader mode while visible to
 * scan OpenPrintTag filament spools (ISO 15693 `NfcV` and ISO 14443A `Ndef`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OpenPrintTagScanSheet(
    spools: List<FilamentSpool>,
    canEdit: Boolean,
    linkingBusy: Boolean = false,
    onDismiss: () -> Unit,
    onAddSpool: (OfdSpoolPrefill) -> Unit,
    onEditSpool: (FilamentSpool) -> Unit,
    onAssignSpool: (FilamentSpool) -> Unit,
    onLinkTagToSpool: (FilamentSpool, String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var availability by remember { mutableStateOf(OpenPrintTagNfcReader.availability(context)) }
    var resumed by remember { mutableStateOf(true) }
    var reading by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<NfcScanResult?>(null) }
    var pickingLinkSpool by remember { mutableStateOf(false) }
    var linkSearchQuery by remember { mutableStateOf("") }
    val readInFlight = remember { AtomicBoolean(false) }
    val readerSessionGen = remember { AtomicInteger(0) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumed = true
        availability = OpenPrintTagNfcReader.availability(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        resumed = false
    }

    val isListening = availability == NfcAvailability.AVAILABLE &&
        resumed &&
        !pickingLinkSpool &&
        (scanResult == null || scanResult is NfcScanResult.ReadError)

    DisposableEffect(activity, isListening) {
        val sessionId = readerSessionGen.incrementAndGet()
        if (activity != null && isListening) {
            readInFlight.set(false)
            OpenPrintTagNfcReader.enable(activity) { tag ->
                if (readerSessionGen.get() != sessionId) return@enable
                if (!readInFlight.compareAndSet(false, true)) return@enable
                scope.launch {
                    if (readerSessionGen.get() != sessionId) {
                        readInFlight.set(false)
                        return@launch
                    }
                    reading = true
                    var keepGateClosed = false
                    try {
                        val result = withContext(Dispatchers.IO) {
                            OpenPrintTagNfcReader.readTag(tag)
                        }
                        if (readerSessionGen.get() != sessionId) return@launch
                        scanResult = result
                        if (result !is NfcScanResult.ReadError) {
                            // Keep gate closed until user explicitly chooses "Scan another"
                            // so a late callback before reader disposal cannot replace scanResult.
                            keepGateClosed = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    } finally {
                        if (readerSessionGen.get() == sessionId) {
                            reading = false
                        }
                        if (!keepGateClosed) {
                            readInFlight.set(false)
                        }
                    }
                }
            }
        }
        onDispose {
            readerSessionGen.incrementAndGet()
            reading = false
            if (activity != null) {
                OpenPrintTagNfcReader.disable(activity)
            }
        }
    }

    val activeSpools = remember(spools) { spools.filter { !it.isArchived } }
    val scannedUid = when (val r = scanResult) {
        is NfcScanResult.OpenPrintTag -> r.data.tagUid
        is NfcScanResult.NonOpenPrintTag -> r.tagUid
        else -> null
    }
    val matchedSpool = remember(activeSpools, scannedUid) {
        val target = normalizeTagUid(scannedUid)
        if (target.isEmpty()) {
            null
        } else {
            activeSpools.firstOrNull { normalizeTagUid(it.tagUid) == target }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!linkingBusy) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (pickingLinkSpool) "Link tag to spool" else "Scan OpenPrintTag",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, enabled = !linkingBusy) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                    )
                }
            }

            if (pickingLinkSpool && scannedUid != null) {
                LinkSpoolPickerBody(
                    spools = activeSpools,
                    tagUid = scannedUid,
                    query = linkSearchQuery,
                    busy = linkingBusy,
                    onQueryChange = { linkSearchQuery = it },
                    onBack = { pickingLinkSpool = false },
                    onPick = { spool ->
                        val isOpenPrintTag = scanResult is NfcScanResult.OpenPrintTag
                        onLinkTagToSpool(spool, scannedUid, isOpenPrintTag)
                    },
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when {
                        availability == NfcAvailability.UNSUPPORTED -> {
                            NfcStatusPrompt(
                                icon = Icons.Rounded.WarningAmber,
                                title = "NFC not available",
                                body = "This device does not have NFC hardware to scan OpenPrintTag filament spools.",
                            )
                        }
                        availability == NfcAvailability.DISABLED -> {
                            NfcStatusPrompt(
                                icon = Icons.Rounded.Nfc,
                                title = "NFC is turned off",
                                body = "Turn on NFC in Android settings to scan OpenPrintTag spools.",
                                actionLabel = "Open NFC settings",
                                actionIcon = Icons.Rounded.Settings,
                                onAction = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                                    }
                                },
                            )
                        }
                        scanResult is NfcScanResult.OpenPrintTag -> {
                            val data = (scanResult as NfcScanResult.OpenPrintTag).data
                            OpenPrintTagResultBody(
                                data = data,
                                matchedSpool = matchedSpool,
                                canEdit = canEdit,
                                hasExistingSpools = activeSpools.isNotEmpty(),
                                onAddSpool = { onAddSpool(data.toSpoolPrefill()) },
                                onEditMatched = { matchedSpool?.let(onEditSpool) },
                                onAssignMatched = { matchedSpool?.let(onAssignSpool) },
                                onLinkExisting = {
                                    linkSearchQuery = ""
                                    pickingLinkSpool = true
                                },
                                onScanAgain = {
                                    readInFlight.set(false)
                                    scanResult = null
                                },
                            )
                        }
                        scanResult is NfcScanResult.NonOpenPrintTag -> {
                            val uid = (scanResult as NfcScanResult.NonOpenPrintTag).tagUid
                            NonOpenPrintTagResultBody(
                                tagUid = uid,
                                matchedSpool = matchedSpool,
                                canEdit = canEdit,
                                hasExistingSpools = activeSpools.isNotEmpty(),
                                onEditMatched = { matchedSpool?.let(onEditSpool) },
                                onAssignMatched = { matchedSpool?.let(onAssignSpool) },
                                onAddWithUid = {
                                    onAddSpool(
                                        OfdSpoolPrefill(
                                            tagUid = uid,
                                            dataOrigin = "nfc_link",
                                        ),
                                    )
                                },
                                onLinkExisting = {
                                    linkSearchQuery = ""
                                    pickingLinkSpool = true
                                },
                                onScanAgain = {
                                    readInFlight.set(false)
                                    scanResult = null
                                },
                            )
                        }
                        else -> {
                            val readError = (scanResult as? NfcScanResult.ReadError)?.message
                            if (readError != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Text(
                                            text = readError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                }
                            }
                            WaitingForTagCard(reading = reading)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun WaitingForTagCard(reading: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(76.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (reading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Nfc,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
        }
        Text(
            text = if (reading) "Reading spool tag…" else "Ready to scan",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Hold an OpenPrintTag spool flat against the back of your phone until it buzzes.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Text(
            text = "Supports ISO 15693 (ICODE SLIX2) and NDEF OpenPrintTag spools.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun NfcStatusPrompt(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(onClick = onAction) {
                if (actionIcon != null) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                }
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun OpenPrintTagResultBody(
    data: OpenPrintTagData,
    matchedSpool: FilamentSpool?,
    canEdit: Boolean,
    hasExistingSpools: Boolean,
    onAddSpool: () -> Unit,
    onEditMatched: () -> Unit,
    onAssignMatched: () -> Unit,
    onLinkExisting: () -> Unit,
    onScanAgain: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilamentSwatch(hex = data.primaryColorRgba, size = 38.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = data.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(
                        data.materialType ?: data.materialAbbreviation,
                        data.materialClass,
                    ).distinct().joinToString(" · ")
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (data.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    data.tags.take(6).forEach { tag ->
                        InventoryBadgePill(text = tag)
                    }
                }
            }

            HorizontalDivider()

            val fullG = data.fullWeightGrams?.roundToInt()
            val remG = data.remainingWeightGrams?.roundToInt()
            val weightLine = when {
                remG != null && fullG != null && remG != fullG -> "$remG g remaining / $fullG g full"
                fullG != null -> "$fullG g net"
                else -> null
            }
            val coreLine = data.emptyContainerWeightGrams?.roundToInt()?.let { "$it g" }
            val nozzleLine = formatTempRange(data.minPrintTempC, data.maxPrintTempC)
            val bedLine = formatTempRange(data.minBedTempC, data.maxBedTempC)
            val diamLine = data.filamentDiameterMm?.let { String.format(Locale.US, "%.2f mm", it) }
            val densityLine = data.density?.let { String.format(Locale.US, "%.2f g/cm³", it) }

            weightLine?.let { SpecLine("Filament", it) }
            coreLine?.let { SpecLine("Empty spool", it) }
            nozzleLine?.let { SpecLine("Nozzle", it) }
            bedLine?.let { SpecLine("Bed", it) }
            diamLine?.let { SpecLine("Diameter", it) }
            densityLine?.let { SpecLine("Density", it) }
            data.storageLocation?.let { SpecLine("Location", it) }
            data.gtin?.let { SpecLine("GTIN", it) }
            data.tagUid?.let { SpecLine("Tag UID", it) }
        }
    }

    if (matchedSpool != null) {
        MatchedSpoolCard(
            spool = matchedSpool,
            canEdit = canEdit,
            onEdit = onEditMatched,
            onAssign = onAssignMatched,
        )
    }

    if (canEdit) {
        if (matchedSpool == null) {
            Button(
                onClick = onAddSpool,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text("Add spool to inventory")
            }
            if (hasExistingSpools && !data.tagUid.isNullOrBlank()) {
                FilledTonalButton(
                    onClick = onLinkExisting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Link tag to existing spool")
                }
            }
        } else {
            OutlinedButton(
                onClick = onAddSpool,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text("Add as new spool")
            }
        }
    }

    TextButton(
        onClick = onScanAgain,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text("Scan another spool")
    }
}

@Composable
private fun NonOpenPrintTagResultBody(
    tagUid: String?,
    matchedSpool: FilamentSpool?,
    canEdit: Boolean,
    hasExistingSpools: Boolean,
    onEditMatched: () -> Unit,
    onAssignMatched: () -> Unit,
    onAddWithUid: () -> Unit,
    onLinkExisting: () -> Unit,
    onScanAgain: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (matchedSpool != null) "NFC tag recognized" else "No OpenPrintTag data found",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (matchedSpool != null) {
                    "This NFC tag is already linked to a spool in your inventory."
                } else {
                    "This NFC tag does not carry an OpenPrintTag record, but you can still link its UID to a spool in Printbuddy."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!tagUid.isNullOrBlank()) {
                SpecLine("Tag UID", tagUid)
            }
        }
    }

    if (matchedSpool != null) {
        MatchedSpoolCard(
            spool = matchedSpool,
            canEdit = canEdit,
            onEdit = onEditMatched,
            onAssign = onAssignMatched,
        )
    } else if (canEdit && !tagUid.isNullOrBlank()) {
        if (hasExistingSpools) {
            Button(
                onClick = onLinkExisting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text("Link tag to existing spool")
            }
        }
        OutlinedButton(
            onClick = onAddWithUid,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
            Text("Add new spool with this tag")
        }
    }

    TextButton(
        onClick = onScanAgain,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text("Scan another tag")
    }
}

@Composable
private fun MatchedSpoolCard(
    spool: FilamentSpool,
    canEdit: Boolean,
    onEdit: () -> Unit,
    onAssign: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Matched spool in inventory",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = buildString {
                            append(spoolDisplayTitle(spool))
                            spool.colorName?.let { append(" · $it") }
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (spool.labelWeight > 0) {
                        Text(
                            text = "${spool.remainingWeight.roundToInt()} g / ${spool.labelWeight} g remaining",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            if (canEdit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onAssign,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Assign slot", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Edit spool", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkSpoolPickerBody(
    spools: List<FilamentSpool>,
    tagUid: String,
    query: String,
    busy: Boolean,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onPick: (FilamentSpool) -> Unit,
) {
    val filtered = remember(spools, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            spools
        } else {
            spools.filter { s ->
                s.material.lowercase(Locale.US).contains(q) ||
                    s.brand?.lowercase(Locale.US)?.contains(q) == true ||
                    s.colorName?.lowercase(Locale.US)?.contains(q) == true ||
                    s.subtype?.lowercase(Locale.US)?.contains(q) == true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Choose a spool to link with NFC tag $tagUid.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = "Search spools…",
            modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.id }) { spool ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !busy) { onPick(spool) },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilamentSwatch(hex = spool.rgba, size = 24.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = spoolDisplayTitle(spool),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOfNotNull(
                                spool.colorName,
                                spool.labelWeight.takeIf { it > 0 }?.let { "${spool.remainingWeight.roundToInt()} g / $it g" },
                                spool.tagUid?.let { "Tag $it" },
                            ).joinToString(" · ")
                            if (sub.isNotEmpty()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onBack, enabled = !busy) {
                Text("Back")
            }
        }
    }
}

@Composable
private fun SpecLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

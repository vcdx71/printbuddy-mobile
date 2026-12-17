package tech.printbuddy.mobile.phone.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.BuiltinFilamentPreset
import tech.printbuddy.mobile.phone.data.model.CoreWeightEntry
import tech.printbuddy.mobile.phone.data.model.FilamentCatalogEntry
import tech.printbuddy.mobile.phone.data.model.FilamentSpool
import tech.printbuddy.mobile.phone.data.model.InventoryBackend
import tech.printbuddy.mobile.phone.data.model.KProfile
import tech.printbuddy.mobile.phone.data.model.LocalPreset
import tech.printbuddy.mobile.phone.data.model.PrinterWithStatus
import tech.printbuddy.mobile.phone.data.model.SpoolUsageEntry
import tech.printbuddy.mobile.phone.data.model.StorageLocation
import tech.printbuddy.mobile.phone.data.model.amsUnitName
import tech.printbuddy.mobile.phone.data.model.hasDualNozzle
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asDoubleOrNull
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.asStringOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.repo.BulkSpoolOutcome
import tech.printbuddy.mobile.phone.data.repo.SpoolBulkPatch
import tech.printbuddy.mobile.phone.data.repo.SpoolPresetOverride
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.printers.BAMBU_MODEL_OPTIONS
import tech.printbuddy.mobile.phone.ui.printers.StatusGreen
import tech.printbuddy.mobile.phone.ui.printers.formatDoubleCompact
import tech.printbuddy.mobile.phone.ui.printers.rememberIs24Hour
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val NOZZLE_DIAMETER_OPTIONS = listOf("0.2", "0.4", "0.6", "0.8")
private val QUICK_WEIGHT_DELTAS = listOf(-50, -10, 10, 50)
private const val TAB_LINKS_PRESETS = 0
private const val TAB_LINKS_KPROFILES = 1
private const val TAB_LINKS_SUPPLIERS = 2
private const val TAB_CATALOG_FILAMENTS = 0
private const val TAB_CATALOG_CORES = 1

private fun isDefinitePreCommitFailure(e: Exception): Boolean = when (e) {
    is ApiException -> e.code == ApiErrorCode.UNAUTHORIZED ||
        e.code == ApiErrorCode.FORBIDDEN ||
        e.code == ApiErrorCode.NOT_FOUND ||
        e.code == ApiErrorCode.ROUTE_ABSENT ||
        e.code == ApiErrorCode.TOO_MANY_ATTEMPTS ||
        e.code == ApiErrorCode.BAD_REQUEST ||
        e.code == ApiErrorCode.CONFLICT ||
        e.code == ApiErrorCode.EDGE_ACCESS_REQUIRED ||
        e.code == ApiErrorCode.EDGE_ACCESS_REJECTED ||
        e.code == ApiErrorCode.BAD_CERTIFICATE ||
        e.code == ApiErrorCode.CLIENT_CERT_REFUSED ||
        e.code == ApiErrorCode.NOT_PRINTBUDDY ||
        (e.statusCode != null && e.statusCode in 400..499 && e.statusCode != 408)
    else -> false
}

private fun replayQuickSteps(base: Double, taps: List<Double>, max: Double): Double =
    taps.fold(base) { acc, step -> (acc + step).coerceIn(0.0, max) }

@Composable
internal fun AdjustWeightDialog(
    session: Session,
    spool: FilamentSpool,
    onUpdated: (FilamentSpool) -> Unit,
    onDismiss: () -> Unit,
    backend: InventoryBackend? = null,
) {
    val scope = rememberCoroutineScope()
    var activeSpool by remember(session, spool.id, backend) { mutableStateOf(spool) }
    var resolvedBackend by remember(session, spool.id, backend) { mutableStateOf(backend) }
    var freshLoading by remember(session, spool.id, backend) { mutableStateOf(true) }
    var freshLoaded by remember(session, spool.id, backend) { mutableStateOf(false) }
    var freshError by remember(session, spool.id, backend) { mutableStateOf<String?>(null) }
    var refreshNonce by remember(session, spool.id, backend) { mutableIntStateOf(0) }
    var deltaMode by remember(session, spool.id, backend) { mutableStateOf(false) }
    var remainingText by remember(session, spool.id, backend) {
        mutableStateOf(formatDoubleCompact(spool.remainingWeight))
    }
    var deltaText by remember(session, spool.id, backend) { mutableStateOf("") }
    var coreWeightText by remember(session, spool.id, backend) {
        mutableStateOf(spool.coreWeight.takeIf { it > 0 }?.toString().orEmpty())
    }
    var scaleWeightText by remember(session, spool.id, backend) { mutableStateOf("") }
    var userEditedWeight by remember(session, spool.id, backend) { mutableStateOf(false) }
    var quickStepBaseRemaining by remember(session, spool.id, backend) { mutableStateOf<Double?>(null) }
    var quickStepTaps by remember(session, spool.id, backend) { mutableStateOf<List<Double>>(emptyList()) }
    var uncertainRelativeSaveTarget by remember(session, spool.id, backend) { mutableStateOf<Double?>(null) }
    var requireNewAdjustment by remember(session, spool.id, backend) { mutableStateOf(false) }
    var userEditedCore by remember(session, spool.id, backend) { mutableStateOf(false) }
    var submitting by remember(session, spool.id, backend) { mutableStateOf(false) }
    var errorMessage by remember(session, spool.id, backend) { mutableStateOf<String?>(null) }

    LaunchedEffect(session, spool.id, backend, refreshNonce) {
        freshLoading = true
        freshLoaded = false
        freshError = null
        uncertainRelativeSaveTarget = null
        requireNewAdjustment = false
        resolvedBackend = backend
        try {
            val detected = try {
                backend ?: session.inventory.detectBackend(forceRefresh = refreshNonce > 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                freshError = formatInventoryError(e, "Could not determine inventory backend.")
                return@LaunchedEffect
            }
            resolvedBackend = detected
            val fresh = session.inventory.getSpool(spool.id, backend = detected)
            activeSpool = fresh
            if (!userEditedWeight) {
                remainingText = formatDoubleCompact(fresh.remainingWeight)
            }
            if (!userEditedCore) {
                coreWeightText = fresh.coreWeight.takeIf { it > 0 }?.toString().orEmpty()
            }
            freshLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the list snapshot for manual absolute entry; relative edits stay disabled.
            freshError = formatInventoryError(e, "Could not refresh current weight.")
        } finally {
            freshLoading = false
        }
    }

    val labelWeight = activeSpool.labelWeight
    val hasValidLabel = labelWeight > 0
    val isLocal = resolvedBackend == InventoryBackend.LOCAL

    val parsedDelta = deltaText.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    val parsedRemaining = remainingText.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    val targetRemaining: Double? = if (!hasValidLabel) {
        null
    } else if (deltaMode) {
        if (!freshLoaded) {
            null
        } else {
            parsedDelta?.let {
                (activeSpool.remainingWeight + it).coerceIn(0.0, labelWeight.toDouble())
            }
        }
    } else {
        parsedRemaining?.coerceIn(0.0, labelWeight.toDouble())
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Column {
                Text("Adjust weight")
                Text(
                    text = spoolDisplayTitle(activeSpool),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    DialogBanner(text = errorMessage!!, isError = true)
                }
                if (freshLoading && !hasValidLabel) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                        )
                        Text(
                            text = "Refreshing spool weight…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val loadErr = freshError
                if (loadErr != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (resolvedBackend == null) {
                                loadErr
                            } else if (hasValidLabel) {
                                "${loadErr.trimEnd('.')}. Retry to refresh, or enter a new remaining weight manually."
                            } else {
                                loadErr
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = !submitting && !freshLoading,
                            onClick = { refreshNonce++ },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) {
                            Text("Retry")
                        }
                    }
                }

                if (!hasValidLabel) {
                    DialogBanner(
                        text = "This spool has no total (label) weight set. Edit the spool to set a total weight before adjusting remaining grams.",
                        isError = false,
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (freshLoaded) "Current remaining" else "Last known remaining",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (freshLoading) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 1.5.dp,
                                        )
                                        Text(
                                            text = "Refreshing…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "${formatDoubleCompact(activeSpool.remainingWeight)} / $labelWeight g",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (activeSpool.consumedWeight > 0.0) {
                                Text(
                                    text = "${formatDoubleCompact(activeSpool.consumedWeight)} g consumed since reset",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    val awaitingWeightCheck = uncertainRelativeSaveTarget != null
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !deltaMode,
                            enabled = !submitting && !awaitingWeightCheck,
                            onClick = {
                                if (!submitting && deltaMode) {
                                    deltaMode = false
                                    errorMessage = null
                                }
                            },
                            label = { Text("Set remaining") },
                        )
                        FilterChip(
                            selected = deltaMode,
                            enabled = !submitting && !awaitingWeightCheck && freshLoaded,
                            onClick = {
                                if (!submitting && freshLoaded && !deltaMode) {
                                    deltaMode = true
                                    errorMessage = null
                                }
                            },
                            label = { Text("Delta (±g)") },
                        )
                    }

                    if (deltaMode) {
                        OutlinedTextField(
                            value = deltaText,
                            onValueChange = {
                                deltaText = it
                                requireNewAdjustment = false
                                errorMessage = null
                            },
                            label = { Text("Change in remaining (g)") },
                            placeholder = { Text("e.g. -25 or +50") },
                            singleLine = true,
                            enabled = !submitting && !awaitingWeightCheck && freshLoaded,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                            ),
                            supportingText = {
                                if (targetRemaining != null && parsedDelta != null) {
                                    Text(
                                        "New remaining: ${formatDoubleCompact(targetRemaining)} g " +
                                            "(used: ${formatDoubleCompact(labelWeight - targetRemaining)} g)",
                                    )
                                } else {
                                    Text("Negative subtracts from remaining; positive adds.")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        OutlinedTextField(
                            value = remainingText,
                            onValueChange = {
                                remainingText = it
                                userEditedWeight = true
                                requireNewAdjustment = false
                                quickStepBaseRemaining = null
                                quickStepTaps = emptyList()
                                errorMessage = null
                            },
                            label = { Text("New remaining (g)") },
                            singleLine = true,
                            enabled = !submitting && !awaitingWeightCheck && resolvedBackend != null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next,
                            ),
                            supportingText = {
                                if (targetRemaining != null) {
                                    Text(
                                        "Clamped to 0–$labelWeight g · used: " +
                                            "${formatDoubleCompact(labelWeight - targetRemaining)} g",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(QUICK_WEIGHT_DELTAS, key = { it }) { step ->
                            val label = if (step > 0) "+${step}g" else "${step}g"
                            AssistChip(
                                enabled = !submitting && !awaitingWeightCheck && freshLoaded,
                                onClick = {
                                    if (!freshLoaded) return@AssistChip
                                    requireNewAdjustment = false
                                    errorMessage = null
                                    if (deltaMode) {
                                        val cur = deltaText.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
                                        deltaText = formatDoubleCompact(cur + step)
                                    } else {
                                        val existingBase = quickStepBaseRemaining
                                        val parsedCurrent = remainingText.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                                        if (!userEditedWeight || existingBase != null || parsedCurrent == null) {
                                            val base = existingBase ?: activeSpool.remainingWeight
                                            val nextTaps = (if (existingBase != null) quickStepTaps else emptyList()) + step.toDouble()
                                            quickStepBaseRemaining = base
                                            quickStepTaps = nextTaps
                                            val next = replayQuickSteps(base, nextTaps, labelWeight.toDouble())
                                            remainingText = formatDoubleCompact(next)
                                        } else {
                                            val next = (parsedCurrent + step).coerceIn(0.0, labelWeight.toDouble())
                                            remainingText = formatDoubleCompact(next)
                                        }
                                        userEditedWeight = true
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = coreWeightText,
                        onValueChange = {
                            coreWeightText = it
                            userEditedCore = true
                            errorMessage = null
                        },
                        label = { Text("Empty spool weight (g)") },
                        placeholder = { Text("250") },
                        singleLine = true,
                        enabled = !submitting && resolvedBackend != null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = if (isLocal) ImeAction.Next else ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (isLocal) {
                        OutlinedTextField(
                            value = scaleWeightText,
                            onValueChange = {
                                scaleWeightText = it
                                errorMessage = null
                            },
                            label = { Text("Gross scale weight (g, optional)") },
                            placeholder = { Text("Spool + filament") },
                            supportingText = { Text("Used to calculate net weight; not saved to the server.") },
                            singleLine = true,
                            enabled = !submitting,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val gross = scaleWeightText.trim().toIntOrNull()
                        val core = coreWeightText.trim().toIntOrNull()
                        if (gross != null && core != null && gross >= 0 && core >= 0) {
                            val net = (gross - core).coerceIn(0, labelWeight)
                            TextButton(
                                enabled = !submitting && !awaitingWeightCheck && !freshLoading && resolvedBackend != null,
                                onClick = {
                                    deltaMode = false
                                    remainingText = net.toString()
                                    userEditedWeight = true
                                    requireNewAdjustment = false
                                    quickStepBaseRemaining = null
                                    quickStepTaps = emptyList()
                                    errorMessage = null
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            ) {
                                Text("Use net weight ($gross − $core = $net g)")
                            }
                        }

                        Text(
                            text = "Note: saving manually adjusts weight_used and locks automatic AMS weight sync on native inventory.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            val needsWeightCheck = uncertainRelativeSaveTarget != null
            Button(
                enabled = !submitting &&
                    !freshLoading &&
                    resolvedBackend != null &&
                    (
                        needsWeightCheck || (
                            !requireNewAdjustment &&
                                hasValidLabel &&
                                targetRemaining != null &&
                                (freshLoaded || userEditedWeight) &&
                                (!deltaMode || (freshLoaded && parsedDelta != null && abs(parsedDelta) > 0.0))
                            )
                        ),
                onClick = {
                    if (submitting || freshLoading) return@Button
                    val capturedBackend = resolvedBackend ?: return@Button
                    val capturedSpoolId = activeSpool.id
                    val priorUncertainTarget = uncertainRelativeSaveTarget
                    if (priorUncertainTarget != null) {
                        submitting = true
                        errorMessage = null
                        scope.launch {
                            try {
                                // Printbuddy has no server operation ID; always check and show the
                                // latest weight instead of writing after an unconfirmed relative save.
                                val latest = session.inventory.getSpool(capturedSpoolId, backend = capturedBackend)
                                activeSpool = latest
                                freshLoaded = true
                                freshError = null
                                uncertainRelativeSaveTarget = null
                                requireNewAdjustment = true
                                if (!userEditedCore) {
                                    coreWeightText = latest.coreWeight.takeIf { it > 0 }?.toString().orEmpty()
                                }
                                deltaText = ""
                                quickStepBaseRemaining = null
                                quickStepTaps = emptyList()
                                remainingText = formatDoubleCompact(latest.remainingWeight)
                                userEditedWeight = false
                                errorMessage = "Previous save to " +
                                    "${formatDoubleCompact(priorUncertainTarget)} g " +
                                    "could not be confirmed; the server now reports " +
                                    "${formatDoubleCompact(latest.remainingWeight)} g. " +
                                    "Enter a new adjustment if still needed."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errorMessage = "${formatInventoryError(e, "Could not check spool weight.")} " +
                                    "Tap Check weight to retry before saving."
                            } finally {
                                submitting = false
                            }
                        }
                        return@Button
                    }
                    if (requireNewAdjustment) return@Button
                    if (deltaMode && !freshLoaded) {
                        errorMessage = "Refresh the current weight before applying a delta."
                        return@Button
                    }
                    if (!freshLoaded && !userEditedWeight) {
                        errorMessage = "Refresh the current weight or enter a new remaining weight before saving."
                        return@Button
                    }
                    val rem = targetRemaining
                    if (!hasValidLabel || rem == null) {
                        errorMessage = "Enter a valid weight."
                        return@Button
                    }
                    val coreStr = coreWeightText.trim()
                    val parsedCore = if (coreStr.isEmpty()) {
                        null
                    } else {
                        coreStr.toIntOrNull()?.takeIf { it >= 0 } ?: run {
                            errorMessage = "Empty spool weight must be 0 or greater."
                            return@Button
                        }
                    }
                    val coreArg = if (parsedCore != null && parsedCore != activeSpool.coreWeight) {
                        parsedCore
                    } else {
                        null
                    }
                    val isRelative = deltaMode || quickStepBaseRemaining != null
                    val expectedRemaining = if (deltaMode) {
                        activeSpool.remainingWeight
                    } else {
                        quickStepBaseRemaining ?: activeSpool.remainingWeight
                    }
                    val expectedLabel = labelWeight
                    val capturedTaps = if (deltaMode) emptyList() else quickStepTaps
                    val capturedDeltaMode = deltaMode
                    submitting = true
                    errorMessage = null
                    scope.launch {
                        var patchStarted = false
                        try {
                            if (isRelative) {
                                // Best-effort preflight: Printbuddy's PATCH /inventory/spools/{id}
                                // has no ETag/If-Match precondition or atomic delta endpoint.
                                val latest = session.inventory.getSpool(capturedSpoolId, backend = capturedBackend)
                                if (kotlin.math.abs(latest.remainingWeight - expectedRemaining) > 0.001 ||
                                    latest.labelWeight != expectedLabel
                                ) {
                                    activeSpool = latest
                                    freshLoaded = true
                                    freshError = null
                                    if (!userEditedCore) {
                                        coreWeightText = latest.coreWeight.takeIf { it > 0 }?.toString().orEmpty()
                                    }
                                    val tapsToReplay = if (capturedDeltaMode) {
                                        if (quickStepBaseRemaining != null) quickStepTaps else emptyList()
                                    } else {
                                        capturedTaps
                                    }
                                    if (tapsToReplay.isNotEmpty() && latest.labelWeight > 0) {
                                        quickStepBaseRemaining = latest.remainingWeight
                                        quickStepTaps = tapsToReplay
                                        remainingText = formatDoubleCompact(
                                            replayQuickSteps(
                                                latest.remainingWeight,
                                                tapsToReplay,
                                                latest.labelWeight.toDouble(),
                                            ),
                                        )
                                    } else if (!capturedDeltaMode || quickStepBaseRemaining != null || !userEditedWeight) {
                                        quickStepBaseRemaining = null
                                        quickStepTaps = emptyList()
                                        remainingText = formatDoubleCompact(latest.remainingWeight)
                                    }
                                    errorMessage = "Spool weight changed on the server " +
                                        "(now ${formatDoubleCompact(latest.remainingWeight)} g). " +
                                        "Review the updated target and tap Save again."
                                    return@launch
                                }
                            }
                            if (isRelative) uncertainRelativeSaveTarget = rem
                            patchStarted = true
                            val updated = session.inventory.adjustSpoolWeight(
                                spoolId = capturedSpoolId,
                                remainingGrams = rem,
                                labelWeight = expectedLabel,
                                coreWeight = coreArg,
                                backend = capturedBackend,
                            )
                            uncertainRelativeSaveTarget = null
                            onUpdated(updated)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val baseMsg = formatInventoryError(e, "Could not adjust spool weight.")
                            errorMessage = if (patchStarted && isRelative) {
                                if (isDefinitePreCommitFailure(e)) {
                                    uncertainRelativeSaveTarget = null
                                    baseMsg
                                } else {
                                    "$baseMsg Tap Check weight to read the current server weight before retrying."
                                }
                            } else {
                                baseMsg
                            }
                        } finally {
                            submitting = false
                        }
                    }
                },
            ) {
                if (submitting) {
                    SmallButtonSpinner()
                }
                Text(if (needsWeightCheck) "Check weight" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun SpoolUsageDialog(
    session: Session,
    spool: FilamentSpool,
    onDismiss: () -> Unit,
    backend: InventoryBackend? = null,
) {
    val is24Hour = rememberIs24Hour()
    var entries by remember(session, spool.id) { mutableStateOf<List<SpoolUsageEntry>>(emptyList()) }
    var loading by remember(session, spool.id) { mutableStateOf(true) }
    var errorMessage by remember(session, spool.id) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(session, spool.id) { mutableIntStateOf(0) }

    LaunchedEffect(session, spool.id, backend, reloadNonce) {
        loading = true
        errorMessage = null
        try {
            entries = session.inventory.getSpoolUsage(spool.id, backend = backend)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = formatInventoryError(e, "Could not load usage history.")
        } finally {
            loading = false
        }
    }

    val totalLoggedGrams = remember(entries) { entries.sumOf { it.weightUsed } }

    WideDialogScaffold(
        title = "Usage history",
        subtitle = spoolDisplayTitle(spool),
        onDismiss = onDismiss,
        footer = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    ) {
        if (!loading && errorMessage == null && entries.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "${entries.size} ${if (entries.size == 1) "entry" else "entries"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${formatDoubleCompact(totalLoggedGrams)} g logged",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (spool.labelWeight > 0) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Remaining",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${spool.remainingWeight.roundToInt()} / ${spool.labelWeight} g",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(min = 180.dp, max = 420.dp),
        ) {
            when {
                loading -> LoadingState(message = "Loading usage…")
                errorMessage != null -> ErrorState(
                    message = errorMessage!!,
                    onRetry = { reloadNonce++ },
                )
                entries.isEmpty() -> EmptyState(
                    icon = Icons.Rounded.History,
                    title = "No usage recorded",
                    subtitle = "Prints that consume this spool appear here.",
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(entries, key = { idx, item -> "${item.id}_$idx" }) { _, entry ->
                        SpoolUsageRow(entry = entry, is24Hour = is24Hour)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpoolUsageRow(entry: SpoolUsageEntry, is24Hour: Boolean) {
    val whenLabel = remember(entry.createdAt, is24Hour) {
        val ms = DateTimeUtils.parseUtcEpochMillis(entry.createdAt)
        if (ms != null) DateTimeUtils.formatShortDateTime(ms, is24Hour) else entry.createdAt
    }
    val statusLower = entry.status?.trim()?.lowercase(Locale.US)
    val (pillBg, pillFg) = when (statusLower) {
        "completed", "finished", "success" ->
            StatusGreen.copy(alpha = 0.16f) to StatusGreen
        "failed", "error", "cancelled", "canceled", "aborted" ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else ->
            MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    // Server returns raw print name; never URL-decode.
                    text = entry.printName.ifBlank { "Untitled print" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!whenLabel.isNullOrBlank()) {
                        Text(
                            text = whenLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    entry.status?.let { st ->
                        InventoryBadgePill(
                            text = st.replaceFirstChar { it.titlecase(Locale.US) },
                            containerColor = pillBg,
                            contentColor = pillFg,
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${formatDoubleCompact(entry.weightUsed)} g",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                val sub = buildList {
                    entry.percentUsed?.let { add("${formatDoubleCompact(it)}%") }
                    entry.cost?.let { add(String.format(Locale.US, "%.2f", it)) }
                }
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CreateSpoolFromSlotDialog(
    session: Session,
    onCreated: (Int?) -> Unit,
    onDismiss: () -> Unit,
    backend: InventoryBackend? = null,
) {
    val scope = rememberCoroutineScope()
    val liveStatuses by session.ws.statuses.collectAsState()
    var printers by remember(session) { mutableStateOf<List<PrinterWithStatus>>(emptyList()) }
    var resolvedBackend by remember(session, backend) { mutableStateOf(backend) }
    var loading by remember(session) { mutableStateOf(true) }
    var loadError by remember(session) { mutableStateOf<String?>(null) }
    var submitError by remember(session) { mutableStateOf<String?>(null) }
    var submitting by remember(session) { mutableStateOf(false) }
    var reloadNonce by remember(session) { mutableIntStateOf(0) }

    var selectedPrinterId by remember(session) { mutableIntStateOf(-1) }
    var useExternal by remember(session) { mutableStateOf(false) }
    var selectedAmsId by remember(session) { mutableIntStateOf(0) }
    var selectedTrayId by remember(session) { mutableIntStateOf(0) }

    LaunchedEffect(session, backend, reloadNonce) {
        loading = true
        loadError = null
        try {
            val detected = backend ?: session.inventory.detectBackend()
            resolvedBackend = detected
            val list = session.printers.listWithStatus()
            printers = list
            if (list.isNotEmpty() && list.none { it.printer.id == selectedPrinterId }) {
                val online = list.firstOrNull { (liveStatuses[it.printer.id] ?: it.status)?.connected == true }
                selectedPrinterId = (online ?: list.first()).printer.id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = formatInventoryError(e, "Could not load printers.")
        } finally {
            loading = false
        }
    }

    val selectedEntry = printers.firstOrNull { it.printer.id == selectedPrinterId } ?: printers.firstOrNull()
    val effectiveStatus = selectedEntry?.let { liveStatuses[it.printer.id] ?: it.status }
    val amsChoices = remember(selectedEntry?.printer?.id, effectiveStatus) {
        buildAmsSlotChoices(effectiveStatus)
    }
    val externalChoices = remember(
        selectedEntry?.printer?.id,
        selectedEntry?.printer?.model,
        selectedEntry?.printer?.nozzleCount,
        effectiveStatus,
    ) {
        if (selectedEntry == null) {
            emptyList()
        } else {
            buildExternalSlotChoices(
                model = selectedEntry.printer.model,
                nozzleCount = selectedEntry.printer.nozzleCount,
                status = effectiveStatus,
            )
        }
    }

    LaunchedEffect(selectedPrinterId, useExternal, amsChoices, externalChoices) {
        if (useExternal) {
            if (externalChoices.none { it.trayId == selectedTrayId }) {
                selectedTrayId = externalChoices.firstOrNull()?.trayId ?: 0
            }
        } else if (amsChoices.isNotEmpty()) {
            if (amsChoices.none { it.amsId == selectedAmsId && it.trayId == selectedTrayId }) {
                val preferred = amsChoices.firstOrNull { it.hasRfid && !it.occupiedMaterial.isNullOrBlank() }
                    ?: amsChoices.firstOrNull { !it.occupiedMaterial.isNullOrBlank() }
                    ?: amsChoices.first()
                selectedAmsId = preferred.amsId
                selectedTrayId = preferred.trayId
            }
        } else {
            if (selectedAmsId !in 0..3) selectedAmsId = 0
            if (selectedTrayId !in 0..3) selectedTrayId = 0
        }
    }

    val selectedChoice = if (useExternal) {
        externalChoices.firstOrNull { it.trayId == selectedTrayId }
    } else {
        amsChoices.firstOrNull { it.amsId == selectedAmsId && it.trayId == selectedTrayId }
    }
    val apiKeyBlocked = resolvedBackend == InventoryBackend.SPOOLMAN &&
        session.profile.authMode == AuthMode.API_KEY

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Column {
                Text("Create spool from slot")
                Text(
                    text = "Register filament detected in a loaded AMS slot",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            when {
                loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                loadError != null -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DialogBanner(text = loadError!!, isError = true)
                    TextButton(onClick = { reloadNonce++ }) { Text("Retry") }
                }
                printers.isEmpty() -> Text("No printers are configured on this server.")
                else -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (apiKeyBlocked) {
                        DialogBanner(
                            text = "API keys cannot create Spoolman spools from a slot. Sign in with an account.",
                            isError = true,
                        )
                    }
                    if (!submitError.isNullOrBlank()) {
                        DialogBanner(text = submitError!!, isError = true)
                    }

                    Text(
                        text = "Printer",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        printers.forEach { entry ->
                            val p = entry.printer
                            val st = liveStatuses[p.id] ?: entry.status
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !submitting) {
                                        selectedPrinterId = p.id
                                        submitError = null
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedPrinterId == p.id,
                                    onClick = {
                                        if (!submitting) {
                                            selectedPrinterId = p.id
                                            submitError = null
                                        }
                                    },
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildList {
                                        p.model?.let { add(it) }
                                        if (st?.connected != true) add("Offline")
                                    }
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta.joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !useExternal,
                            onClick = {
                                if (!submitting) {
                                    useExternal = false
                                    submitError = null
                                }
                            },
                            label = { Text("AMS") },
                        )
                        FilterChip(
                            selected = useExternal,
                            onClick = {
                                if (!submitting) {
                                    useExternal = true
                                    submitError = null
                                }
                            },
                            label = { Text("External spool") },
                        )
                    }

                    if (useExternal) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            externalChoices.forEach { choice ->
                                SlotChoiceRow(
                                    choice = choice,
                                    selected = selectedTrayId == choice.trayId,
                                    enabled = !submitting,
                                    onClick = {
                                        selectedTrayId = choice.trayId
                                        submitError = null
                                    },
                                )
                            }
                        }
                    } else if (amsChoices.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            amsChoices.forEach { choice ->
                                SlotChoiceRow(
                                    choice = choice,
                                    selected = selectedAmsId == choice.amsId &&
                                        selectedTrayId == choice.trayId,
                                    enabled = !submitting,
                                    onClick = {
                                        selectedAmsId = choice.amsId
                                        selectedTrayId = choice.trayId
                                        submitError = null
                                    },
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Unit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items((0..3).toList(), key = { it }) { unitIdx ->
                                FilterChip(
                                    selected = selectedAmsId == unitIdx,
                                    onClick = {
                                        if (!submitting) {
                                            selectedAmsId = unitIdx
                                            submitError = null
                                        }
                                    },
                                    label = { Text(amsUnitName(unitIdx)) },
                                )
                            }
                        }
                        Text(
                            text = "Slot",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (trayIdx in 0..3) {
                                FilterChip(
                                    selected = selectedTrayId == trayIdx,
                                    onClick = {
                                        if (!submitting) {
                                            selectedTrayId = trayIdx
                                            submitError = null
                                        }
                                    },
                                    label = { Text("${trayIdx + 1}") },
                                )
                            }
                        }
                    }

                    if (selectedChoice != null) {
                        DetectedSlotSummary(choice = selectedChoice, isExternal = useExternal)
                    } else if (useExternal) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Printbuddy only creates spools from AMS slots with an RFID tag.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !loading && !submitting && selectedEntry != null &&
                    !apiKeyBlocked && !useExternal && selectedChoice?.hasRfid != false,
                onClick = {
                    val entry = selectedEntry ?: return@Button
                    if (useExternal || selectedChoice?.hasRfid == false) return@Button
                    scope.launch {
                        submitting = true
                        submitError = null
                        try {
                            val newId = session.inventory.createSpoolFromSlot(
                                printerId = entry.printer.id,
                                amsId = selectedAmsId,
                                trayId = selectedTrayId,
                                backend = resolvedBackend,
                            )
                            onCreated(newId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            submitError = formatInventoryError(e, "Could not create spool from slot.")
                        } finally {
                            submitting = false
                        }
                    }
                },
            ) {
                if (submitting) SmallButtonSpinner()
                Text("Create spool")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun SlotChoiceRow(
    choice: SlotChoice,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = { if (enabled) onClick() })
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = choice.label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (choice.occupiedMaterial != null || choice.occupiedColor != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    FilamentSwatch(hex = choice.occupiedColor, size = 12.dp)
                    val desc = buildList {
                        choice.occupiedMaterial?.let { add(it) }
                        choice.remainPct?.takeIf { it in 0..100 }?.let { add("$it%") }
                    }.joinToString(" · ").ifEmpty { "Unknown" }
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = "Empty",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (choice.hasRfid) {
            Icon(
                imageVector = Icons.Rounded.Sensors,
                contentDescription = "RFID tag detected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(16.dp),
            )
        }
    }
}

@Composable
private fun DetectedSlotSummary(choice: SlotChoice, isExternal: Boolean) {
    val hasData = choice.occupiedMaterial != null || choice.occupiedColor != null
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilamentSwatch(hex = choice.occupiedColor, size = 26.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasData) {
                            choice.occupiedBrand ?: choice.occupiedMaterial ?: "Detected filament"
                        } else {
                            "No filament detected"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        choice.occupiedType?.takeIf {
                            !it.equals(choice.occupiedBrand, ignoreCase = true)
                        }?.let { add(it) }
                        choice.occupiedColor?.let { add("#${it.removePrefix("#").uppercase(Locale.US)}") }
                        choice.remainPct?.takeIf { it in 0..100 }?.let { add("$it% left") }
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (choice.hasRfid) {
                    InventoryBadgePill(
                        text = "RFID",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            if (isExternal || !choice.hasRfid) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = if (isExternal) {
                            "Printbuddy only creates spools from AMS slots with an RFID tag."
                        } else {
                            "No RFID tag detected. The server requires a readable RFID tag to register a slot."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class SpoolKProfileDraft(
    val printerId: Int,
    val extruder: Int = 0,
    val nozzleDiameter: String = "0.4",
    val nozzleType: String? = null,
    val kValue: Double,
    val name: String? = null,
    val caliIdx: Int? = null,
    val settingId: String? = null,
) {
    fun toWireMap(): Map<String, Any?> = linkedMapOf(
        "printer_id" to printerId,
        "extruder" to extruder,
        "nozzle_diameter" to nozzleDiameter,
        "nozzle_type" to nozzleType?.trim()?.takeIf { it.isNotEmpty() },
        "k_value" to kValue,
        "name" to name?.trim()?.takeIf { it.isNotEmpty() },
        "cali_idx" to caliIdx,
        "setting_id" to settingId?.trim()?.takeIf { it.isNotEmpty() },
    )

    companion object {
        fun fromMap(map: Map<String, Any?>): SpoolKProfileDraft? {
            val printerId = map["printer_id"].asIntOrNull() ?: return null
            val kValue = map["k_value"].asDoubleOrNull() ?: return null
            return SpoolKProfileDraft(
                printerId = printerId,
                extruder = map["extruder"].asIntOrNull() ?: 0,
                nozzleDiameter = map["nozzle_diameter"].asStringOrNull() ?: "0.4",
                nozzleType = map["nozzle_type"].asNonBlankString(),
                kValue = kValue,
                name = map["name"].asNonBlankString(),
                caliIdx = map["cali_idx"].asIntOrNull(),
                settingId = map["setting_id"].asNonBlankString(),
            )
        }
    }
}

private data class SupplierOption(
    val id: Int,
    val name: String,
    val website: String? = null,
    val spoolCount: Int = 0,
)

private data class SpoolSupplierDraft(
    val supplierId: Int,
    val supplierName: String,
    val articleNumber: String = "",
    val quotedPriceText: String = "",
    val isPurchaseSource: Boolean = false,
)

private sealed interface SupplierLinksLoad {
    data object Loading : SupplierLinksLoad
    data object Unsupported : SupplierLinksLoad
    data class Error(val message: String) : SupplierLinksLoad
    data object Ready : SupplierLinksLoad
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpoolLinksDialog(
    session: Session,
    spool: FilamentSpool,
    canEdit: Boolean,
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
    backend: InventoryBackend? = null,
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember(session, spool.id) { mutableIntStateOf(TAB_LINKS_PRESETS) }
    var resolvedBackend by remember(session, spool.id, backend) { mutableStateOf(backend) }
    var backendError by remember(session, spool.id, backend) { mutableStateOf<String?>(null) }
    var backendReloadNonce by remember(session, spool.id, backend) { mutableIntStateOf(0) }
    var printers by remember(session, spool.id) { mutableStateOf<List<PrinterWithStatus>>(emptyList()) }
    var printersLoading by remember(session, spool.id) { mutableStateOf(true) }
    var printersError by remember(session, spool.id) { mutableStateOf<String?>(null) }

    // Presets state
    var presetsLoading by remember(session, spool.id) { mutableStateOf(true) }
    var presetsError by remember(session, spool.id) { mutableStateOf<String?>(null) }
    var presetsList by remember(session, spool.id) { mutableStateOf<List<SpoolPresetOverride>>(emptyList()) }
    var presetsDirty by remember(session, spool.id) { mutableStateOf(false) }
    var localPresets by remember(session, spool.id) { mutableStateOf<List<LocalPreset>>(emptyList()) }
    var builtinPresets by remember(session, spool.id) { mutableStateOf<List<BuiltinFilamentPreset>>(emptyList()) }
    var presetCatalogLoading by remember(session, spool.id) { mutableStateOf(false) }
    var presetCatalogError by remember(session, spool.id) { mutableStateOf<String?>(null) }
    var presetCatalogReloadNonce by remember(session, spool.id) { mutableIntStateOf(0) }

    // K-profiles state (native inventory only in InventoryRepository)
    var kLoading by remember(session, spool.id) { mutableStateOf(true) }
    var kError by remember(session, spool.id) { mutableStateOf<String?>(null) }
    var kUnsupported by remember(session, spool.id) { mutableStateOf(false) }
    var kList by remember(session, spool.id) { mutableStateOf<List<SpoolKProfileDraft>>(emptyList()) }
    var kDirty by remember(session, spool.id) { mutableStateOf(false) }

    // Suppliers state
    var suppliersLoad by remember(session, spool.id) { mutableStateOf<SupplierLinksLoad>(SupplierLinksLoad.Loading) }
    var supplierOptions by remember(session, spool.id) { mutableStateOf<List<SupplierOption>>(emptyList()) }
    var supplierDrafts by remember(session, spool.id) { mutableStateOf<Map<Int, SpoolSupplierDraft>>(emptyMap()) }
    var suppliersDirty by remember(session, spool.id) { mutableStateOf(false) }

    var saving by remember(session, spool.id) { mutableStateOf(false) }
    var feedbackMessage by remember(session, spool.id) { mutableStateOf<String?>(null) }
    var feedbackIsError by remember(session, spool.id) { mutableStateOf(false) }
    var presetsReloadNonce by remember(session, spool.id) { mutableIntStateOf(0) }
    var kProfilesReloadNonce by remember(session, spool.id) { mutableIntStateOf(0) }
    var suppliersReloadNonce by remember(session, spool.id) { mutableIntStateOf(0) }
    var printersReloadNonce by remember(session, spool.id) { mutableIntStateOf(0) }

    LaunchedEffect(session, spool.id, backend, backendReloadNonce) {
        backendError = null
        if (backend != null) {
            resolvedBackend = backend
        } else {
            resolvedBackend = null
            try {
                resolvedBackend = session.inventory.detectBackend(
                    forceRefresh = backendReloadNonce > 0,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                backendError = formatInventoryError(e, "Could not determine inventory backend.")
            }
        }
    }

    LaunchedEffect(session, spool.id, printersReloadNonce) {
        printersLoading = true
        printersError = null
        try {
            printers = session.printers.listWithStatus()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            printersError = formatInventoryError(e, "Failed to load printers.")
        } finally {
            printersLoading = false
        }
    }

    LaunchedEffect(session, spool.id, presetCatalogReloadNonce) {
        presetCatalogLoading = true
        presetCatalogError = null
        try {
            val (localRes, builtinRes) = coroutineScope {
                val localDeferred = async {
                    try {
                        session.inventory.listLocalPresets() to null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null to e
                    }
                }
                val builtinDeferred = async {
                    try {
                        session.inventory.listBuiltinFilaments() to null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null to e
                    }
                }
                localDeferred.await() to builtinDeferred.await()
            }
            localRes.first?.let { localPresets = it }
            builtinRes.first?.let { builtinPresets = it }
            val catalogErr = localRes.second ?: builtinRes.second
            if (catalogErr != null) {
                presetCatalogError = formatInventoryError(
                    catalogErr,
                    "Could not load server preset catalog.",
                )
            }
        } finally {
            presetCatalogLoading = false
        }
    }

    LaunchedEffect(session, spool.id, resolvedBackend, presetsReloadNonce) {
        presetsLoading = true
        presetsError = null
        val detected = resolvedBackend ?: return@LaunchedEffect
        try {
            presetsList = session.inventory.getSpoolFilamentPresets(spool.id, backend = detected)
            presetsDirty = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            presetsError = formatInventoryError(e, "Could not load filament presets.")
        } finally {
            presetsLoading = false
        }
    }

    LaunchedEffect(session, spool.id, resolvedBackend, kProfilesReloadNonce) {
        kLoading = true
        kError = null
        kUnsupported = false
        val detected = resolvedBackend ?: return@LaunchedEffect
        if (detected == InventoryBackend.SPOOLMAN) {
            kUnsupported = true
            kList = emptyList()
            kDirty = false
            kLoading = false
        } else {
            try {
                val raw = session.inventory.getSpoolKProfiles(spool.id)
                kList = raw.mapNotNull(SpoolKProfileDraft::fromMap)
                kDirty = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) {
                    kUnsupported = true
                } else {
                    kError = formatInventoryError(e, "Could not load K-profiles.")
                }
            } catch (e: Exception) {
                kError = formatInventoryError(e, "Could not load K-profiles.")
            } finally {
                kLoading = false
            }
        }
    }

    LaunchedEffect(session, spool.id, resolvedBackend, suppliersReloadNonce) {
        suppliersLoad = SupplierLinksLoad.Loading
        val detected = resolvedBackend ?: return@LaunchedEffect
        try {
            val (masterRaw, current) = coroutineScope {
                val masterDeferred = async { session.inventory.listSuppliers() }
                val currentDeferred = async {
                    fetchSpoolSupplierLinks(session, spool.id, detected)
                }
                masterDeferred.await() to currentDeferred.await()
            }
            val options = masterRaw.mapNotNull { m ->
                val id = m["id"].asIntOrNull() ?: return@mapNotNull null
                val name = m["name"].asNonBlankString() ?: return@mapNotNull null
                SupplierOption(
                    id = id,
                    name = name,
                    website = m["website"].asNonBlankString(),
                    spoolCount = m["spool_count"].asIntOrNull() ?: 0,
                )
            }
            val optionById = options.associateBy { it.id }
            when (current) {
                FetchedSupplierLinks.Unsupported -> {
                    supplierOptions = options
                    suppliersLoad = SupplierLinksLoad.Unsupported
                }
                is FetchedSupplierLinks.Ok -> {
                    val mergedOptions = LinkedHashMap<Int, SupplierOption>()
                    options.forEach { mergedOptions[it.id] = it }
                    val draftMap = LinkedHashMap<Int, SpoolSupplierDraft>()
                    for (link in current.links) {
                        val resolvedName = link.supplierName.ifBlank {
                            optionById[link.supplierId]?.name ?: "Supplier #${link.supplierId}"
                        }
                        if (!mergedOptions.containsKey(link.supplierId)) {
                            mergedOptions[link.supplierId] = SupplierOption(
                                id = link.supplierId,
                                name = resolvedName,
                            )
                        }
                        draftMap[link.supplierId] = link.copy(supplierName = resolvedName)
                    }
                    supplierOptions = mergedOptions.values.sortedBy { it.name.lowercase(Locale.US) }
                    supplierDrafts = draftMap
                    suppliersDirty = false
                    suppliersLoad = SupplierLinksLoad.Ready
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            suppliersLoad = if (e.isRouteAbsent) {
                SupplierLinksLoad.Unsupported
            } else {
                SupplierLinksLoad.Error(formatInventoryError(e, "Could not load suppliers."))
            }
        } catch (e: Exception) {
            suppliersLoad = SupplierLinksLoad.Error(
                formatInventoryError(e, "Could not load suppliers."),
            )
        }
    }

    val printerNameById = remember(printers) {
        printers.associate { it.printer.id to it.printer.name }
    }

    val canSaveActiveTab = canEdit && !saving && resolvedBackend != null && when (activeTab) {
        TAB_LINKS_PRESETS -> !presetsLoading && presetsError == null
        TAB_LINKS_KPROFILES -> !kLoading && !kUnsupported && kError == null &&
            resolvedBackend == InventoryBackend.LOCAL
        TAB_LINKS_SUPPLIERS -> suppliersLoad is SupplierLinksLoad.Ready
        else -> false
    }

    val saveLabel = when (activeTab) {
        TAB_LINKS_PRESETS -> "Save presets"
        TAB_LINKS_KPROFILES -> "Save K-profiles"
        TAB_LINKS_SUPPLIERS -> "Save suppliers"
        else -> "Save"
    }

    WideDialogScaffold(
        title = "Spool links",
        subtitle = spoolDisplayTitle(spool),
        onDismiss = { if (!saving) onDismiss() },
        footer = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text("Close")
            }
            if (canEdit) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = canSaveActiveTab,
                    onClick = {
                        val detected = resolvedBackend ?: return@Button
                        feedbackMessage = null
                        when (activeTab) {
                            TAB_LINKS_PRESETS -> {
                                scope.launch {
                                    saving = true
                                    try {
                                        session.inventory.saveSpoolFilamentPresets(
                                            spoolId = spool.id,
                                            presets = presetsList,
                                            backend = detected,
                                        )
                                        presetsDirty = false
                                        feedbackIsError = false
                                        feedbackMessage = "Preset overrides saved."
                                        onSaved()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        feedbackIsError = true
                                        feedbackMessage = formatInventoryError(
                                            e,
                                            "Could not save preset overrides.",
                                        )
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                            TAB_LINKS_KPROFILES -> {
                                scope.launch {
                                    saving = true
                                    try {
                                        session.inventory.saveSpoolKProfiles(
                                            spoolId = spool.id,
                                            profiles = kList.map { it.toWireMap() },
                                        )
                                        kDirty = false
                                        feedbackIsError = false
                                        feedbackMessage = "K-profiles saved."
                                        onSaved()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        feedbackIsError = true
                                        feedbackMessage = formatInventoryError(
                                            e,
                                            "Could not save K-profiles.",
                                        )
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                            TAB_LINKS_SUPPLIERS -> {
                                val entries = supplierDrafts.values.toList()
                                if (entries.count { it.isPurchaseSource } > 1) {
                                    feedbackIsError = true
                                    feedbackMessage = "Only one supplier can be marked as the purchase source."
                                    return@Button
                                }
                                val payload = ArrayList<Map<String, Any?>>(entries.size)
                                for (item in entries) {
                                    val priceStr = item.quotedPriceText.trim()
                                    val price = if (priceStr.isEmpty()) {
                                        null
                                    } else {
                                        priceStr.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: run {
                                            feedbackIsError = true
                                            feedbackMessage = "Invalid price per kg for ${item.supplierName}."
                                            return@Button
                                        }
                                    }
                                    payload.add(
                                        linkedMapOf(
                                            "supplier_id" to item.supplierId,
                                            "supplier_article_number" to item.articleNumber.trim()
                                                .takeIf { it.isNotEmpty() },
                                            "quoted_price_per_kg" to price,
                                            "is_purchase_source" to item.isPurchaseSource,
                                        ),
                                    )
                                }
                                scope.launch {
                                    saving = true
                                    try {
                                        session.inventory.saveSpoolSuppliers(
                                            spoolId = spool.id,
                                            suppliers = payload,
                                            backend = detected,
                                        )
                                        suppliersDirty = false
                                        feedbackIsError = false
                                        feedbackMessage = "Suppliers saved."
                                        onSaved()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        feedbackIsError = true
                                        feedbackMessage = formatInventoryError(
                                            e,
                                            "Could not save suppliers.",
                                        )
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                        }
                    },
                ) {
                    if (saving) SmallButtonSpinner()
                    Text(saveLabel)
                }
            }
        },
    ) {
        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == TAB_LINKS_PRESETS,
                onClick = {
                    activeTab = TAB_LINKS_PRESETS
                    feedbackMessage = null
                },
                text = {
                    Text(
                        text = if (presetsDirty) "Presets •" else "Presets",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            Tab(
                selected = activeTab == TAB_LINKS_KPROFILES,
                onClick = {
                    activeTab = TAB_LINKS_KPROFILES
                    feedbackMessage = null
                },
                text = {
                    Text(
                        text = if (kDirty) "K-profiles •" else "K-profiles",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            Tab(
                selected = activeTab == TAB_LINKS_SUPPLIERS,
                onClick = {
                    activeTab = TAB_LINKS_SUPPLIERS
                    feedbackMessage = null
                },
                text = {
                    Text(
                        text = if (suppliersDirty) "Suppliers •" else "Suppliers",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        if (!feedbackMessage.isNullOrBlank()) {
            Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                DialogBanner(text = feedbackMessage!!, isError = feedbackIsError)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(min = 240.dp, max = 440.dp),
        ) {
            when {
                resolvedBackend == null && backendError != null -> ErrorState(
                    message = backendError!!,
                    onRetry = {
                        backendReloadNonce++
                        if (printersError != null) printersReloadNonce++
                    },
                )
                resolvedBackend == null -> LoadingState(message = "Checking inventory backend…")
                else -> when (activeTab) {
                TAB_LINKS_PRESETS -> when {
                    presetsLoading -> LoadingState(message = "Loading presets…")
                    presetsError != null -> ErrorState(
                        message = presetsError!!,
                        onRetry = {
                            presetsReloadNonce++
                            if (printersError != null) printersReloadNonce++
                        },
                    )
                    else -> SpoolPresetsLinksTab(
                        overrides = presetsList,
                        printers = printers,
                        printersLoading = printersLoading,
                        printersError = printersError,
                        onRetryPrinters = { printersReloadNonce++ },
                        localPresets = localPresets,
                        builtinPresets = builtinPresets,
                        catalogLoading = presetCatalogLoading,
                        catalogError = presetCatalogError,
                        onRetryCatalog = { presetCatalogReloadNonce++ },
                        canEdit = canEdit && !saving,
                        onChange = { next ->
                            presetsList = next
                            presetsDirty = true
                            feedbackMessage = null
                        },
                    )
                }
                TAB_LINKS_KPROFILES -> when {
                    kLoading -> LoadingState(message = "Loading K-profiles…")
                    kUnsupported -> EmptyState(
                        icon = Icons.Rounded.Info,
                        title = "Not available",
                        subtitle = if (resolvedBackend == InventoryBackend.SPOOLMAN) {
                            "Spool K-profiles are only wired for native inventory in this app version."
                        } else {
                            "K-profiles are not supported on this server."
                        },
                    )
                    kError != null -> ErrorState(
                        message = kError!!,
                        onRetry = {
                            kProfilesReloadNonce++
                            if (printersError != null) printersReloadNonce++
                        },
                    )
                    else -> SpoolKProfilesLinksTab(
                        session = session,
                        profiles = kList,
                        printers = printers,
                        printersLoading = printersLoading,
                        printersError = printersError,
                        onRetryPrinters = { printersReloadNonce++ },
                        printerNameById = printerNameById,
                        canEdit = canEdit && !saving,
                        onChange = { next ->
                            kList = next
                            kDirty = true
                            feedbackMessage = null
                        },
                    )
                }
                TAB_LINKS_SUPPLIERS -> when (val state = suppliersLoad) {
                    SupplierLinksLoad.Loading -> LoadingState(message = "Loading suppliers…")
                    SupplierLinksLoad.Unsupported -> EmptyState(
                        icon = Icons.Rounded.Storefront,
                        title = "Not available",
                        subtitle = "Supplier links are not supported on this server.",
                    )
                    is SupplierLinksLoad.Error -> ErrorState(
                        message = state.message,
                        onRetry = { suppliersReloadNonce++ },
                    )
                    SupplierLinksLoad.Ready -> SpoolSuppliersLinksTab(
                        options = supplierOptions,
                        drafts = supplierDrafts,
                        canEdit = canEdit && !saving,
                        onChange = { next ->
                            supplierDrafts = next
                            suppliersDirty = true
                            feedbackMessage = null
                        },
                    )
                }
            }
            }
        }
    }
}

private sealed interface FetchedSupplierLinks {
    data object Unsupported : FetchedSupplierLinks
    data class Ok(val links: List<SpoolSupplierDraft>) : FetchedSupplierLinks
}

/**
 * Reads a spool's currently assigned suppliers directly because `InventoryRepository`
 * only exposes `listSuppliers()` (global master list) and replace-all `saveSpoolSuppliers()`.
 * Native includes `suppliers` on `GET /api/v1/inventory/spools/{id}`; Spoolman exposes
 * `GET /api/v1/spoolman/inventory/spools/{id}/suppliers`.
 */
private suspend fun fetchSpoolSupplierLinks(
    session: Session,
    spoolId: Int,
    backend: InventoryBackend,
): FetchedSupplierLinks {
    val rawList: List<Any?> = when (backend) {
        InventoryBackend.LOCAL -> {
            val raw = session.api.get("/api/v1/inventory/spools/$spoolId")
            val obj = parseJsonObjectOrNull(raw) ?: return FetchedSupplierLinks.Unsupported
            if (!obj.has("suppliers")) return FetchedSupplierLinks.Unsupported
            obj.optJSONArray("suppliers")?.toList() ?: emptyList()
        }
        InventoryBackend.SPOOLMAN -> {
            val raw = try {
                session.api.get("/api/v1/spoolman/inventory/spools/$spoolId/suppliers")
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) return FetchedSupplierLinks.Unsupported
                throw e
            }
            parseJsonArrayOrNull(raw)?.toList() ?: return FetchedSupplierLinks.Unsupported
        }
    }
    val parsed = rawList.mapNotNull { entry ->
        val m = entry.asStringMap() ?: return@mapNotNull null
        val supplierId = m["supplier_id"].asIntOrNull() ?: return@mapNotNull null
        val price = m["quoted_price_per_kg"].asDoubleOrNull()
        SpoolSupplierDraft(
            supplierId = supplierId,
            supplierName = m["supplier_name"].asNonBlankString().orEmpty(),
            articleNumber = m["supplier_article_number"].asStringOrNull().orEmpty(),
            quotedPriceText = price?.let { formatDoubleCompact(it) }.orEmpty(),
            isPurchaseSource = m["is_purchase_source"].asBoolOrNull() ?: false,
        )
    }
    return FetchedSupplierLinks.Ok(parsed)
}

@Composable
private fun SpoolPresetsLinksTab(
    overrides: List<SpoolPresetOverride>,
    printers: List<PrinterWithStatus>,
    printersLoading: Boolean,
    printersError: String?,
    onRetryPrinters: () -> Unit,
    localPresets: List<LocalPreset>,
    builtinPresets: List<BuiltinFilamentPreset>,
    catalogLoading: Boolean,
    catalogError: String?,
    onRetryCatalog: () -> Unit,
    canEdit: Boolean,
    onChange: (List<SpoolPresetOverride>) -> Unit,
) {
    var printerModel by remember { mutableStateOf("") }
    var nozzleDiameter by remember { mutableStateOf("") }
    var presetId by remember { mutableStateOf("") }
    var presetName by remember { mutableStateOf("") }
    var presetFilter by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }

    val modelSuggestions = remember(printers) {
        val own = printers.mapNotNull { it.printer.model?.trim()?.takeIf { m -> m.isNotEmpty() } }
            .distinctBy { it.lowercase(Locale.US) }
        (own + BAMBU_MODEL_OPTIONS).distinctBy { it.lowercase(Locale.US) }
    }

    val allCatalogPresets = remember(localPresets, builtinPresets) {
        buildList {
            localPresets.forEach { add(it.id to it.name) }
            builtinPresets.forEach { add(it.filamentId to it.name) }
        }.distinctBy { it.first }
    }
    val filteredCatalogPresets = remember(allCatalogPresets, presetFilter) {
        val q = presetFilter.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            allCatalogPresets.take(20)
        } else {
            allCatalogPresets.filter { (id, name) ->
                name.lowercase(Locale.US).contains(q) || id.lowercase(Locale.US).contains(q)
            }.take(20)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (overrides.isEmpty()) {
            Text(
                text = "No per-printer preset overrides configured for this spool.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            overrides.forEachIndexed { index, item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val nozzleLabel = item.nozzleDiameter.ifBlank { "Any nozzle" }
                                .let { if (it == "Any nozzle") it else "$it mm" }
                            Text(
                                text = "${item.printerModel} · $nozzleLabel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = item.slicerFilamentName
                                    ?: item.slicerFilament
                                    ?: "No preset assigned",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.slicerFilamentName != null && item.slicerFilament != null) {
                                Text(
                                    text = item.slicerFilament,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (canEdit) {
                            IconButton(
                                onClick = {
                                    onChange(overrides.filterIndexed { i, _ -> i != index })
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove preset override",
                                )
                            }
                        }
                    }
                }
            }
        }

        if (canEdit) {
            HorizontalDivider()
            Text(
                text = "Add override",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (!addError.isNullOrBlank()) {
                DialogBanner(text = addError!!, isError = true)
            }
            if (printers.isEmpty() && printersError != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${printersError.trimEnd('.')}. Model suggestions may be incomplete.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = !printersLoading,
                        onClick = onRetryPrinters,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text("Retry")
                    }
                }
            }
            OutlinedTextField(
                value = printerModel,
                onValueChange = {
                    printerModel = it
                    addError = null
                },
                label = { Text("Printer model *") },
                placeholder = { Text("e.g. X1C, P1S, H2D") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(modelSuggestions, key = { it }) { model ->
                    FilterChip(
                        selected = printerModel.trim().equals(model, ignoreCase = true),
                        onClick = {
                            printerModel = model
                            addError = null
                        },
                        label = { Text(model) },
                    )
                }
            }
            Text(
                text = "Nozzle diameter",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "nozzle_any") {
                    FilterChip(
                        selected = nozzleDiameter.isEmpty(),
                        onClick = {
                            nozzleDiameter = ""
                            addError = null
                        },
                        label = { Text("Any") },
                    )
                }
                items(NOZZLE_DIAMETER_OPTIONS, key = { it }) { d ->
                    FilterChip(
                        selected = nozzleDiameter == d,
                        onClick = {
                            nozzleDiameter = d
                            addError = null
                        },
                        label = { Text("$d mm") },
                    )
                }
            }
            OutlinedTextField(
                value = presetName,
                onValueChange = {
                    presetName = it
                    addError = null
                },
                label = { Text("Preset name") },
                placeholder = { Text("e.g. Bambu PLA Basic") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = presetId,
                onValueChange = {
                    presetId = it
                    addError = null
                },
                label = { Text("Slicer filament ID") },
                placeholder = { Text("e.g. GFA00") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (catalogError != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${catalogError.trimEnd('.')}. You can still enter a preset ID manually.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = !catalogLoading,
                        onClick = onRetryCatalog,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text("Retry")
                    }
                }
            }
            if (allCatalogPresets.isNotEmpty()) {
                TextButton(
                    onClick = { showPicker = !showPicker },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (showPicker) "Hide server presets" else "Pick from server presets")
                }
                if (showPicker) {
                    SearchField(
                        query = presetFilter,
                        onQueryChange = { presetFilter = it },
                        placeholder = "Filter presets…",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        filteredCatalogPresets.forEach { (id, name) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        presetId = id
                                        presetName = name
                                        showPicker = false
                                        addError = null
                                    },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = id,
                                        style = MaterialTheme.typography.labelSmall,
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
            OutlinedButton(
                onClick = {
                    val model = printerModel.trim()
                    val nozzle = nozzleDiameter.trim()
                    val idVal = presetId.trim().takeIf { it.isNotEmpty() }
                    val nameVal = presetName.trim().takeIf { it.isNotEmpty() }
                    if (model.isEmpty()) {
                        addError = "Printer model is required."
                        return@OutlinedButton
                    }
                    if (idVal == null && nameVal == null) {
                        addError = "Enter a preset name or slicer filament ID."
                        return@OutlinedButton
                    }
                    val duplicate = overrides.any {
                        it.printerModel.equals(model, ignoreCase = true) && it.nozzleDiameter == nozzle
                    }
                    if (duplicate) {
                        addError = "An override for that model and nozzle already exists."
                        return@OutlinedButton
                    }
                    onChange(
                        overrides + SpoolPresetOverride(
                            printerModel = model,
                            nozzleDiameter = nozzle,
                            slicerFilament = idVal,
                            slicerFilamentName = nameVal,
                        ),
                    )
                    printerModel = ""
                    nozzleDiameter = ""
                    presetId = ""
                    presetName = ""
                    addError = null
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add override")
            }
        }
    }
}

private data class KProfileTarget(
    val printerId: Int,
    val nozzleDiameter: String,
)

@Composable
private fun SpoolKProfilesLinksTab(
    session: Session,
    profiles: List<SpoolKProfileDraft>,
    printers: List<PrinterWithStatus>,
    printersLoading: Boolean,
    printersError: String?,
    onRetryPrinters: () -> Unit,
    printerNameById: Map<Int, String>,
    canEdit: Boolean,
    onChange: (List<SpoolKProfileDraft>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedPrinterId by remember(printers) {
        mutableIntStateOf(printers.firstOrNull()?.printer?.id ?: -1)
    }
    var nozzleDiameter by remember { mutableStateOf("0.4") }
    var extruder by remember { mutableIntStateOf(0) }
    var nozzleType by remember { mutableStateOf("") }
    var kValueText by remember { mutableStateOf("") }
    var labelText by remember { mutableStateOf("") }
    var caliIdxText by remember { mutableStateOf("") }
    var settingId by remember { mutableStateOf<String?>(null) }
    var importedTarget by remember { mutableStateOf<KProfileTarget?>(null) }
    var importedFields by remember { mutableStateOf<Set<String>>(emptySet()) }
    var addError by remember { mutableStateOf<String?>(null) }

    var loadingFromPrinter by remember { mutableStateOf(false) }
    var printerKProfiles by remember { mutableStateOf<List<KProfile>?>(null) }
    var printerKProfilesTarget by remember { mutableStateOf<KProfileTarget?>(null) }
    var printerKError by remember { mutableStateOf<String?>(null) }
    var importJob by remember { mutableStateOf<Job?>(null) }
    var importRequestId by remember { mutableIntStateOf(0) }

    val selectedPrinter = printers.firstOrNull { it.printer.id == selectedPrinterId }?.printer
    val isDualNozzle = hasDualNozzle(selectedPrinter?.model) || (selectedPrinter?.nozzleCount ?: 1) >= 2
    val selectedTarget = KProfileTarget(selectedPrinterId, nozzleDiameter)

    fun clearImportedFields() {
        if ("k" in importedFields) kValueText = ""
        if ("label" in importedFields) labelText = ""
        if ("caliIdx" in importedFields) caliIdxText = ""
        if ("extruder" in importedFields) extruder = 0
        settingId = null
        importedTarget = null
        importedFields = emptySet()
    }

    LaunchedEffect(selectedPrinterId, nozzleDiameter) {
        importRequestId++
        importJob?.cancel()
        importJob = null
        loadingFromPrinter = false
        printerKProfiles = null
        printerKProfilesTarget = null
        printerKError = null
        val activeImported = importedTarget
        if (activeImported != null && activeImported != selectedTarget) {
            clearImportedFields()
        }
        if (!isDualNozzle && extruder != 0) extruder = 0
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (profiles.isEmpty()) {
            Text(
                text = "No K-profiles saved for this spool.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            profiles.forEachIndexed { index, item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val pName = printerNameById[item.printerId] ?: "Printer #${item.printerId}"
                            Text(
                                text = "$pName · ${item.nozzleDiameter} mm",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val meta = buildList {
                                add("K = ${formatKValue(item.kValue)}")
                                if (item.extruder > 0) add("Extruder ${item.extruder}")
                                item.nozzleType?.let { add(it) }
                                item.caliIdx?.let { add("Slot $it") }
                            }
                            Text(
                                text = meta.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            item.name?.let { n ->
                                Text(
                                    text = n,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (canEdit) {
                            IconButton(
                                onClick = {
                                    onChange(profiles.filterIndexed { i, _ -> i != index })
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove K-profile",
                                )
                            }
                        }
                    }
                }
            }
        }

        if (canEdit) {
            HorizontalDivider()
            Text(
                text = "Add K-profile",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (printers.isEmpty()) {
                when {
                    printersLoading -> {
                        Text(
                            text = "Loading printers…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    printersError != null -> {
                        DialogBanner(text = printersError, isError = true)
                        OutlinedButton(
                            onClick = onRetryPrinters,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Retry loading printers")
                        }
                    }
                    else -> {
                        Text(
                            text = "Configure a printer first to link K-profiles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                if (!addError.isNullOrBlank()) {
                    DialogBanner(text = addError!!, isError = true)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(printers, key = { it.printer.id }) { entry ->
                        FilterChip(
                            selected = selectedPrinterId == entry.printer.id,
                            onClick = {
                                selectedPrinterId = entry.printer.id
                                addError = null
                            },
                            label = { Text(entry.printer.name) },
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NOZZLE_DIAMETER_OPTIONS, key = { it }) { d ->
                        FilterChip(
                            selected = nozzleDiameter == d,
                            onClick = {
                                nozzleDiameter = d
                                addError = null
                            },
                            label = { Text("$d mm") },
                        )
                    }
                }
                if (isDualNozzle) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Extruder 0", 1 to "Extruder 1").forEach { (idx, lbl) ->
                            FilterChip(
                                selected = extruder == idx,
                                onClick = {
                                    if (idx == extruder) return@FilterChip
                                    extruder = idx
                                    if ("caliIdx" in importedFields) caliIdxText = ""
                                    settingId = null
                                    importedFields = importedFields - "extruder" - "caliIdx"
                                    if (importedFields.isEmpty()) importedTarget = null
                                },
                                label = { Text(lbl) },
                            )
                        }
                    }
                }
                TextButton(
                    enabled = !loadingFromPrinter && selectedPrinterId > 0,
                    onClick = {
                        val requestTarget = KProfileTarget(selectedPrinterId, nozzleDiameter)
                        if (requestTarget.printerId <= 0) return@TextButton
                        val requestId = ++importRequestId
                        importJob?.cancel()
                        loadingFromPrinter = true
                        printerKError = null
                        fun isCurrentRequest(): Boolean =
                            requestId == importRequestId &&
                                selectedPrinterId == requestTarget.printerId &&
                                nozzleDiameter == requestTarget.nozzleDiameter
                        importJob = scope.launch {
                            try {
                                val loaded = session.printers.getKProfiles(
                                    printerId = requestTarget.printerId,
                                    nozzleDiameter = requestTarget.nozzleDiameter,
                                )
                                if (isCurrentRequest()) {
                                    printerKProfiles = loaded
                                    printerKProfilesTarget = requestTarget
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (isCurrentRequest()) {
                                    printerKError = formatInventoryError(
                                        e,
                                        "Could not load printer K-profiles.",
                                    )
                                }
                            } finally {
                                if (isCurrentRequest()) {
                                    loadingFromPrinter = false
                                    importJob = null
                                }
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    if (loadingFromPrinter) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import from printer")
                }
                if (!printerKError.isNullOrBlank()) {
                    Text(
                        text = printerKError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                val fetched = printerKProfiles?.takeIf { printerKProfilesTarget == selectedTarget }
                if (fetched != null) {
                    if (fetched.isEmpty()) {
                        Text(
                            text = "No K-profiles reported by printer for $nozzleDiameter mm.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            fetched.forEach { kp ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            val current = KProfileTarget(selectedPrinterId, nozzleDiameter)
                                            val sourceTarget = printerKProfilesTarget
                                            if (sourceTarget == null || sourceTarget != current) {
                                                printerKProfiles = null
                                                printerKProfilesTarget = null
                                                return@clickable
                                            }
                                            kValueText = formatKValue(kp.k)
                                            labelText = kp.name
                                            caliIdxText = kp.slotId.toString()
                                            extruder = kp.extruderId
                                            settingId = kp.settingId
                                            importedTarget = sourceTarget
                                            importedFields = setOf("k", "label", "caliIdx", "extruder")
                                            printerKProfiles = null
                                            printerKProfilesTarget = null
                                            addError = null
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = kp.name.ifBlank { "Slot ${kp.slotId}" },
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "K = ${kp.kValue}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = kValueText,
                        onValueChange = {
                            kValueText = it
                            settingId = null
                            importedFields = importedFields - "k"
                            if (importedFields.isEmpty()) importedTarget = null
                            addError = null
                        },
                        label = { Text("K-value *") },
                        placeholder = { Text("0.020") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = caliIdxText,
                        onValueChange = {
                            caliIdxText = it
                            settingId = null
                            importedFields = importedFields - "caliIdx"
                            if (importedFields.isEmpty()) importedTarget = null
                            addError = null
                        },
                        label = { Text("Cali slot") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = labelText,
                        onValueChange = {
                            labelText = it
                            importedFields = importedFields - "label"
                            if (importedFields.isEmpty()) importedTarget = null
                        },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = nozzleType,
                        onValueChange = { nozzleType = it },
                        label = { Text("Nozzle type") },
                        placeholder = { Text("hardened_steel") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (selectedPrinterId <= 0) {
                            addError = "Select a printer."
                            return@OutlinedButton
                        }
                        val currentTarget = KProfileTarget(selectedPrinterId, nozzleDiameter)
                        val activeImported = importedTarget
                        if (activeImported != null && activeImported != currentTarget) {
                            clearImportedFields()
                            addError = "Imported K-profile belonged to another printer or nozzle and was cleared."
                            return@OutlinedButton
                        }
                        val kVal = kValueText.trim().toDoubleOrNull()
                            ?.takeIf { it.isFinite() && it >= 0.0 }
                            ?: run {
                            addError = "Enter a valid non-negative K-value."
                            return@OutlinedButton
                        }
                        val caliStr = caliIdxText.trim()
                        val cali = if (caliStr.isEmpty()) {
                            null
                        } else {
                            caliStr.toIntOrNull() ?: run {
                                addError = "Calibration slot must be a whole number."
                                return@OutlinedButton
                            }
                        }
                        val nType = nozzleType.trim().takeIf { it.isNotEmpty() }
                        val duplicate = profiles.any {
                            it.printerId == selectedPrinterId &&
                                it.extruder == extruder &&
                                it.nozzleDiameter == nozzleDiameter &&
                                it.nozzleType.equals(nType, ignoreCase = true)
                        }
                        if (duplicate) {
                            addError = "A K-profile for that printer and nozzle already exists."
                            return@OutlinedButton
                        }
                        onChange(
                            profiles + SpoolKProfileDraft(
                                printerId = selectedPrinterId,
                                extruder = extruder,
                                nozzleDiameter = nozzleDiameter,
                                nozzleType = nType,
                                kValue = kVal,
                                name = labelText.trim().takeIf { it.isNotEmpty() },
                                caliIdx = cali,
                                settingId = settingId.takeIf { activeImported == currentTarget },
                            ),
                        )
                        kValueText = ""
                        labelText = ""
                        caliIdxText = ""
                        nozzleType = ""
                        if ("extruder" in importedFields) extruder = 0
                        settingId = null
                        importedTarget = null
                        importedFields = emptySet()
                        addError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add K-profile")
                }
            }
        }
    }
}

@Composable
private fun SpoolSuppliersLinksTab(
    options: List<SupplierOption>,
    drafts: Map<Int, SpoolSupplierDraft>,
    canEdit: Boolean,
    onChange: (Map<Int, SpoolSupplierDraft>) -> Unit,
) {
    if (options.isEmpty()) {
        EmptyState(
            icon = Icons.Rounded.Storefront,
            title = "No suppliers",
            subtitle = "Add suppliers in Printbuddy web settings to link them to spools.",
        )
        return
    }

    val visibleOptions = if (canEdit) {
        options
    } else {
        options.filter { drafts.containsKey(it.id) }
    }

    if (visibleOptions.isEmpty()) {
        EmptyState(
            icon = Icons.Rounded.Storefront,
            title = "No suppliers linked",
            subtitle = "This spool is not assigned to any suppliers.",
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Star at most one supplier as the purchase source for this spool.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        visibleOptions.forEach { option ->
            val current = drafts[option.id]
            val linked = current != null
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (linked) {
                    MaterialTheme.colorScheme.surfaceContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (linked) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (canEdit) {
                            Checkbox(
                                checked = linked,
                                onCheckedChange = { checked ->
                                    val next = LinkedHashMap(drafts)
                                    if (checked) {
                                        next[option.id] = SpoolSupplierDraft(
                                            supplierId = option.id,
                                            supplierName = option.name,
                                        )
                                    } else {
                                        next.remove(option.id)
                                    }
                                    onChange(next)
                                },
                            )
                        } else {
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (linked) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = buildList {
                                if (current?.isPurchaseSource == true) add("Purchase source")
                                if (!canEdit && current != null) {
                                    current.articleNumber.takeIf { it.isNotBlank() }?.let { add("SKU $it") }
                                    current.quotedPriceText.takeIf { it.isNotBlank() }?.let { add("$it/kg") }
                                } else if (option.spoolCount > 0) {
                                    add("${option.spoolCount} ${if (option.spoolCount == 1) "spool" else "spools"}")
                                }
                            }
                            if (sub.isNotEmpty()) {
                                Text(
                                    text = sub.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (current?.isPurchaseSource == true) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                        if (linked && current != null) {
                            IconButton(
                                enabled = canEdit,
                                onClick = {
                                    val nextPrimary = !current.isPurchaseSource
                                    val next = LinkedHashMap<Int, SpoolSupplierDraft>(drafts.size)
                                    for ((id, item) in drafts) {
                                        next[id] = item.copy(
                                            isPurchaseSource = if (id == option.id) nextPrimary else false,
                                        )
                                    }
                                    onChange(next)
                                },
                            ) {
                                Icon(
                                    imageVector = if (current.isPurchaseSource) {
                                        Icons.Rounded.Star
                                    } else {
                                        Icons.Rounded.StarOutline
                                    },
                                    contentDescription = if (current.isPurchaseSource) {
                                        "Clear purchase source"
                                    } else {
                                        "Mark as purchase source"
                                    },
                                    tint = if (current.isPurchaseSource) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }

                    if (canEdit && current != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 8.dp, end = 8.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = current.articleNumber,
                                onValueChange = { value ->
                                    val next = LinkedHashMap(drafts)
                                    next[option.id] = current.copy(articleNumber = value)
                                    onChange(next)
                                },
                                label = { Text("Article #") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = current.quotedPriceText,
                                onValueChange = { value ->
                                    val next = LinkedHashMap(drafts)
                                    next[option.id] = current.copy(quotedPriceText = value)
                                    onChange(next)
                                },
                                label = { Text("Price / kg") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilamentCatalogDialog(
    session: Session,
    onDismiss: () -> Unit,
) {
    var activeTab by remember(session) { mutableIntStateOf(TAB_CATALOG_FILAMENTS) }
    var query by remember(session) { mutableStateOf("") }

    var catalog by remember(session) { mutableStateOf<List<FilamentCatalogEntry>>(emptyList()) }
    var catalogLoading by remember(session) { mutableStateOf(true) }
    var catalogError by remember(session) { mutableStateOf<String?>(null) }

    var coreWeights by remember(session) { mutableStateOf<List<CoreWeightEntry>>(emptyList()) }
    var coresLoading by remember(session) { mutableStateOf(true) }
    var coresError by remember(session) { mutableStateOf<String?>(null) }

    var reloadNonce by remember(session) { mutableIntStateOf(0) }

    LaunchedEffect(session, reloadNonce) {
        catalogLoading = true
        catalogError = null
        coresLoading = true
        coresError = null
        coroutineScope {
            launch {
                try {
                    catalog = session.inventory.listFilamentCatalog()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    catalogError = formatInventoryError(e, "Could not load filament catalog.")
                } finally {
                    catalogLoading = false
                }
            }
            launch {
                try {
                    coreWeights = session.inventory.listCoreWeights()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    coresError = formatInventoryError(e, "Could not load core weights.")
                } finally {
                    coresLoading = false
                }
            }
        }
    }

    val filteredCatalog = remember(catalog, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            catalog
        } else {
            catalog.filter { entry ->
                entry.name.lowercase(Locale.US).contains(q) ||
                    entry.type.lowercase(Locale.US).contains(q) ||
                    entry.brand?.lowercase(Locale.US)?.contains(q) == true
            }
        }
    }

    val filteredCores = remember(coreWeights, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            coreWeights
        } else {
            coreWeights.filter { entry ->
                entry.name.lowercase(Locale.US).contains(q) ||
                    entry.weight.toString().contains(q)
            }
        }
    }

    WideDialogScaffold(
        title = "Catalog & core weights",
        subtitle = "Server reference entries",
        onDismiss = onDismiss,
        footer = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    ) {
        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == TAB_CATALOG_FILAMENTS,
                onClick = { activeTab = TAB_CATALOG_FILAMENTS },
                text = { Text("Catalog") },
            )
            Tab(
                selected = activeTab == TAB_CATALOG_CORES,
                onClick = { activeTab = TAB_CATALOG_CORES },
                text = { Text("Core weights") },
            )
        }

        SearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = if (activeTab == TAB_CATALOG_FILAMENTS) {
                "Search catalog…"
            } else {
                "Search core weights…"
            },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(min = 200.dp, max = 400.dp),
        ) {
            if (activeTab == TAB_CATALOG_FILAMENTS) {
                when {
                    catalogLoading -> LoadingState(message = "Loading catalog…")
                    catalogError != null -> ErrorState(
                        message = catalogError!!,
                        onRetry = { reloadNonce++ },
                    )
                    filteredCatalog.isEmpty() -> EmptyState(
                        icon = if (catalog.isEmpty()) Icons.Rounded.Inventory2 else Icons.Rounded.SearchOff,
                        title = if (catalog.isEmpty()) "No catalog entries" else "No matching entries",
                        subtitle = if (catalog.isEmpty()) {
                            "Server filament catalog entries appear here."
                        } else {
                            "Try a different search term."
                        },
                    )
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(filteredCatalog, key = { idx, item -> "${item.id}_$idx" }) { _, entry ->
                            FilamentCatalogRow(entry = entry)
                        }
                    }
                }
            } else {
                when {
                    coresLoading -> LoadingState(message = "Loading core weights…")
                    coresError != null -> ErrorState(
                        message = coresError!!,
                        onRetry = { reloadNonce++ },
                    )
                    filteredCores.isEmpty() -> EmptyState(
                        icon = if (coreWeights.isEmpty()) Icons.Rounded.Scale else Icons.Rounded.SearchOff,
                        title = if (coreWeights.isEmpty()) "No core weights" else "No matching entries",
                        subtitle = if (coreWeights.isEmpty()) {
                            "Empty spool tare weights configured on Printbuddy appear here."
                        } else {
                            "Try a different search term."
                        },
                    )
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(filteredCores, key = { idx, item -> "${item.id}_$idx" }) { _, entry ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (entry.isDefault) {
                                        InventoryBadgePill(
                                            text = "Default",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                    Text(
                                        text = "${entry.weight} g",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilamentCatalogRow(entry: FilamentCatalogEntry) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilamentSwatch(hex = entry.colorHex, size = 30.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.name.ifBlank { entry.type.ifBlank { "Filament #${entry.id}" } },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    entry.brand?.let { add(it) }
                    entry.type.takeIf { it.isNotBlank() }?.let { add(it) }
                    formatTempRange(entry.printTempMin, entry.printTempMax)?.let { add(it) }
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                entry.costPerKg?.let { cost ->
                    Text(
                        text = "${String.format(Locale.US, "%.2f", cost)}/kg",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                entry.spoolWeightG?.let { weight ->
                    Text(
                        text = "${formatDoubleCompact(weight)} g",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun BulkUpdateSpoolsDialog(
    session: Session,
    spoolIds: List<Int>,
    submitting: Boolean,
    submitError: String?,
    onClearSubmitError: () -> Unit,
    onSubmit: (SpoolBulkPatch) -> Unit,
    onDismiss: () -> Unit,
    backend: InventoryBackend? = null,
    warningMessage: String? = null,
    confirmEnabled: Boolean = true,
) {
    var resolvedBackend by remember(session, backend) { mutableStateOf(backend) }
    var locations by remember(session) { mutableStateOf<List<StorageLocation>>(emptyList()) }

    var setLocation by remember { mutableStateOf(false) }
    var locationText by remember { mutableStateOf("") }
    var setBrand by remember { mutableStateOf(false) }
    var brandText by remember { mutableStateOf("") }
    var setMaterial by remember { mutableStateOf(false) }
    var materialText by remember { mutableStateOf("") }
    var setSubtype by remember { mutableStateOf(false) }
    var subtypeText by remember { mutableStateOf("") }
    var setCost by remember { mutableStateOf(false) }
    var costText by remember { mutableStateOf("") }
    var setCategory by remember { mutableStateOf(false) }
    var categoryText by remember { mutableStateOf("") }
    var setThreshold by remember { mutableStateOf(false) }
    var thresholdText by remember { mutableStateOf("") }
    var setMaterialNumber by remember { mutableStateOf(false) }
    var materialNumberText by remember { mutableStateOf("") }
    var setNote by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }

    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun clearErrors() {
        errorMessage = null
        onClearSubmitError()
    }

    LaunchedEffect(session, backend) {
        val detected = try {
            backend ?: session.inventory.detectBackend()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            InventoryBackend.LOCAL
        }
        resolvedBackend = detected
        locations = try {
            session.inventory.listLocations()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    val isLocal = resolvedBackend == InventoryBackend.LOCAL
    val anySelected = setLocation || setBrand || setMaterial || setSubtype || setCost ||
        setNote || (isLocal && (setCategory || setThreshold || setMaterialNumber))

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Column {
                Text("Bulk update spools")
                Text(
                    text = "${spoolIds.size} ${if (spoolIds.size == 1) "spool" else "spools"} selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Only checked fields will be applied. Unchecked fields stay unchanged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!warningMessage.isNullOrBlank()) {
                    DialogBanner(text = warningMessage, isError = false)
                }
                val activeError = errorMessage ?: submitError
                if (!activeError.isNullOrBlank()) {
                    DialogBanner(text = activeError, isError = true)
                }

                BulkToggleField(
                    checked = setLocation,
                    onCheckedChange = {
                        setLocation = it
                        clearErrors()
                    },
                    label = "Storage location",
                    value = locationText,
                    onValueChange = {
                        locationText = it
                        if (!setLocation && it.isNotEmpty()) setLocation = true
                        clearErrors()
                    },
                    placeholder = "e.g. Dry box A",
                    enabled = !submitting,
                    capitalization = KeyboardCapitalization.Sentences,
                )
                if (locations.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(start = 36.dp),
                    ) {
                        items(locations, key = { "${it.id}_${it.name}" }) { loc ->
                            FilterChip(
                                selected = setLocation && locationText.trim() == loc.name,
                                onClick = {
                                    if (!submitting) {
                                        locationText = loc.name
                                        setLocation = true
                                        clearErrors()
                                    }
                                },
                                label = {
                                    Text(
                                        if (loc.spoolCount > 0) "${loc.name} (${loc.spoolCount})" else loc.name,
                                    )
                                },
                            )
                        }
                    }
                }

                BulkToggleField(
                    checked = setBrand,
                    onCheckedChange = {
                        setBrand = it
                        clearErrors()
                    },
                    label = "Brand",
                    value = brandText,
                    onValueChange = {
                        brandText = it
                        if (!setBrand && it.isNotEmpty()) setBrand = true
                        clearErrors()
                    },
                    enabled = !submitting,
                    capitalization = KeyboardCapitalization.Words,
                )

                BulkToggleField(
                    checked = setMaterial,
                    onCheckedChange = {
                        setMaterial = it
                        clearErrors()
                    },
                    label = "Material",
                    value = materialText,
                    onValueChange = {
                        materialText = it
                        if (!setMaterial && it.isNotEmpty()) setMaterial = true
                        clearErrors()
                    },
                    placeholder = "e.g. PLA, PETG",
                    enabled = !submitting,
                    capitalization = KeyboardCapitalization.Characters,
                )

                BulkToggleField(
                    checked = setSubtype,
                    onCheckedChange = {
                        setSubtype = it
                        clearErrors()
                    },
                    label = "Subtype / finish",
                    value = subtypeText,
                    onValueChange = {
                        subtypeText = it
                        if (!setSubtype && it.isNotEmpty()) setSubtype = true
                        clearErrors()
                    },
                    placeholder = "e.g. Basic, Matte",
                    enabled = !submitting,
                    capitalization = KeyboardCapitalization.Words,
                )

                BulkToggleField(
                    checked = setCost,
                    onCheckedChange = {
                        setCost = it
                        clearErrors()
                    },
                    label = "Cost per kg",
                    value = costText,
                    onValueChange = {
                        costText = it
                        if (!setCost && it.isNotEmpty()) setCost = true
                        clearErrors()
                    },
                    enabled = !submitting,
                    keyboardType = KeyboardType.Decimal,
                )

                if (isLocal) {
                    BulkToggleField(
                        checked = setCategory,
                        onCheckedChange = {
                            setCategory = it
                            clearErrors()
                        },
                        label = "Category",
                        value = categoryText,
                        onValueChange = {
                            categoryText = it
                            if (!setCategory && it.isNotEmpty()) setCategory = true
                            clearErrors()
                        },
                        enabled = !submitting,
                        capitalization = KeyboardCapitalization.Sentences,
                    )

                    BulkToggleField(
                        checked = setThreshold,
                        onCheckedChange = {
                            setThreshold = it
                            clearErrors()
                        },
                        label = "Low-stock threshold (%)",
                        value = thresholdText,
                        onValueChange = {
                            thresholdText = it
                            if (!setThreshold && it.isNotEmpty()) setThreshold = true
                            clearErrors()
                        },
                        placeholder = "1–99",
                        enabled = !submitting,
                        keyboardType = KeyboardType.Number,
                    )

                    BulkToggleField(
                        checked = setMaterialNumber,
                        onCheckedChange = {
                            setMaterialNumber = it
                            clearErrors()
                        },
                        label = "Lot / material number",
                        value = materialNumberText,
                        onValueChange = {
                            materialNumberText = it
                            if (!setMaterialNumber && it.isNotEmpty()) setMaterialNumber = true
                            clearErrors()
                        },
                        enabled = !submitting,
                    )
                }

                BulkToggleField(
                    checked = setNote,
                    onCheckedChange = {
                        setNote = it
                        clearErrors()
                    },
                    label = "Notes",
                    value = noteText,
                    onValueChange = {
                        noteText = it
                        if (!setNote && it.isNotEmpty()) setNote = true
                        clearErrors()
                    },
                    enabled = !submitting,
                    singleLine = false,
                    capitalization = KeyboardCapitalization.Sentences,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting && confirmEnabled && anySelected && spoolIds.isNotEmpty(),
                onClick = {
                    if (submitting || !confirmEnabled || spoolIds.isEmpty()) return@Button
                    clearErrors()
                    val costVal = if (setCost) {
                        costText.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: run {
                            errorMessage = "Cost per kg must be 0 or greater."
                            return@Button
                        }
                    } else {
                        null
                    }
                    val thresholdVal = if (isLocal && setThreshold) {
                        thresholdText.trim().toIntOrNull()?.takeIf { it in 1..99 } ?: run {
                            errorMessage = "Low-stock threshold must be between 1 and 99."
                            return@Button
                        }
                    } else {
                        null
                    }
                    fun checkedText(checked: Boolean, raw: String, field: String): String? {
                        if (!checked) return null
                        return raw.trim().takeIf { it.isNotEmpty() } ?: run {
                            errorMessage = "Enter a value for $field, or uncheck it."
                            null
                        }
                    }
                    val matVal = checkedText(setMaterial, materialText, "material")
                    if (errorMessage != null) return@Button
                    val subtypeVal = checkedText(setSubtype, subtypeText, "subtype")
                    if (errorMessage != null) return@Button
                    val brandVal = checkedText(setBrand, brandText, "brand")
                    if (errorMessage != null) return@Button
                    val locationVal = checkedText(setLocation, locationText, "storage location")
                    if (errorMessage != null) return@Button
                    val categoryVal = checkedText(isLocal && setCategory, categoryText, "category")
                    if (errorMessage != null) return@Button
                    val matNumVal = checkedText(
                        isLocal && setMaterialNumber,
                        materialNumberText,
                        "lot / material number",
                    )
                    if (errorMessage != null) return@Button
                    val patch = SpoolBulkPatch(
                        material = matVal,
                        subtype = subtypeVal,
                        brand = brandVal,
                        storageLocation = locationVal,
                        costPerKg = costVal,
                        note = if (setNote) noteText.trim() else null,
                        category = categoryVal,
                        lowStockThresholdPct = thresholdVal,
                        materialNumber = matNumVal,
                    )
                    onSubmit(patch)
                },
            ) {
                if (submitting) SmallButtonSpinner()
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(if (!warningMessage.isNullOrBlank()) "Review" else "Cancel")
            }
        },
    )
}

@Composable
private fun BulkToggleField(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.size(36.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it) } },
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else 3,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                capitalization = capitalization,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun WideDialogScaffold(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 640.dp)
                .imePadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                        )
                    }
                }
                HorizontalDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    content()
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    footer()
                }
            }
        }
    }
}

@Composable
internal fun DialogBanner(text: String, isError: Boolean) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun SmallButtonSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onPrimary,
    )
    Spacer(modifier = Modifier.width(8.dp))
}

internal fun formatBulkOutcome(
    verbPast: String,
    outcome: BulkSpoolOutcome,
    skippedLabel: String? = null,
): String {
    val parts = buildList {
        add("$verbPast ${outcome.ok} ${if (outcome.ok == 1) "spool" else "spools"}")
        if (outcome.skipped > 0) {
            val label = skippedLabel ?: "skipped"
            add("${outcome.skipped} $label")
        }
        if (outcome.failed > 0) {
            add("${outcome.failed} failed")
        }
    }
    return parts.joinToString(", ") + "."
}

private fun formatKValue(value: Double): String {
    val formatted = String.format(Locale.US, "%.4f", value)
    val trimmed = formatted.trimEnd('0').trimEnd('.')
    return trimmed.ifEmpty { "0" }
}

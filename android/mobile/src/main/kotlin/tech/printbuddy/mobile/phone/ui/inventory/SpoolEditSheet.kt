package tech.printbuddy.mobile.phone.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.FilamentSpool
import tech.printbuddy.mobile.phone.data.model.InventoryBackend
import tech.printbuddy.mobile.phone.data.model.OfdSpoolPrefill
import tech.printbuddy.mobile.phone.data.model.SpoolCreateUpdate
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.nfc.OPENPRINTTAG_DATA_ORIGIN
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.parseFilamentColor
import kotlin.math.roundToInt

private val COMMON_MATERIALS = listOf(
    "PLA",
    "PETG",
    "ABS",
    "ASA",
    "TPU",
    "PA",
    "PC",
    "PVA",
    "HIPS",
)

private val QUICK_SWATCHES = listOf(
    "White" to "FFFFFFFF",
    "Black" to "1C1C1CFF",
    "Gray" to "808080FF",
    "Red" to "D32F2FFF",
    "Orange" to "F57C00FF",
    "Yellow" to "FBC02DFF",
    "Green" to "2E7D32FF",
    "Cyan" to "00ACC1FF",
    "Blue" to "1976D2FF",
    "Purple" to "7B1FA2FF",
)

/**
 * Create/edit bottom sheet for a filament spool, shared by [InventoryScreen] and
 * [OfdBrowserScreen]. Normalizes `rgba` to 8 uppercase hex digits without `#`
 * before passing [SpoolCreateUpdate] to [onSave].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpoolEditSheet(
    initialSpool: FilamentSpool? = null,
    prefill: OfdSpoolPrefill? = null,
    backend: InventoryBackend = InventoryBackend.LOCAL,
    saving: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSave: (SpoolCreateUpdate) -> Unit,
    onOpenOfdBrowser: (() -> Unit)? = null,
    onScanNfc: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEdit = initialSpool != null
    val isLocal = backend == InventoryBackend.LOCAL
    val stateKey = Triple(initialSpool?.id, prefill, backend)

    val initialLabelText = remember(stateKey) {
        initialSpool?.labelWeight?.takeIf { it > 0 }?.toString()
            ?: prefill?.labelWeight?.takeIf { it > 0 }?.toString()
            ?: "1000"
    }
    val initialRemainingText = remember(stateKey) {
        when {
            initialSpool != null && initialSpool.labelWeight > 0 ->
                initialSpool.remainingWeight.roundToInt().toString()
            prefill?.remainingWeight != null ->
                prefill.remainingWeight.roundToInt().toString()
            else -> ""
        }
    }

    var material by remember(stateKey) {
        mutableStateOf(initialSpool?.material ?: prefill?.material.orEmpty())
    }
    var subtype by remember(stateKey) {
        mutableStateOf(initialSpool?.subtype ?: prefill?.subtype.orEmpty())
    }
    var brand by remember(stateKey) {
        mutableStateOf(initialSpool?.brand ?: prefill?.brand.orEmpty())
    }
    var colorName by remember(stateKey) {
        mutableStateOf(initialSpool?.colorName ?: prefill?.colorName.orEmpty())
    }
    var colorHex by remember(stateKey) {
        val seed = initialSpool?.rgba ?: prefill?.rgba
        mutableStateOf(FilamentMapping.normalizeRgba8(seed) ?: seed?.removePrefix("#").orEmpty())
    }
    var labelWeightText by remember(stateKey) { mutableStateOf(initialLabelText) }
    var remainingWeightText by remember(stateKey) { mutableStateOf(initialRemainingText) }
    var coreWeightText by remember(stateKey) {
        val core = initialSpool?.coreWeight?.takeIf { it > 0 } ?: prefill?.coreWeight?.takeIf { it > 0 }
        mutableStateOf(core?.toString().orEmpty())
    }
    var nozzleMinText by remember(stateKey) {
        mutableStateOf((initialSpool?.nozzleTempMin ?: prefill?.nozzleTempMin)?.toString().orEmpty())
    }
    var nozzleMaxText by remember(stateKey) {
        mutableStateOf((initialSpool?.nozzleTempMax ?: prefill?.nozzleTempMax)?.toString().orEmpty())
    }
    var storageLocation by remember(stateKey) {
        mutableStateOf(initialSpool?.storageLocation ?: prefill?.storageLocation.orEmpty())
    }
    var materialNumber by remember(stateKey) {
        mutableStateOf(initialSpool?.materialNumber.orEmpty())
    }
    var note by remember(stateKey) {
        mutableStateOf(initialSpool?.note ?: prefill?.note.orEmpty())
    }
    var validationError by remember(stateKey) { mutableStateOf<String?>(null) }

    val trimmedColorHex = colorHex.trim()
    val normalizedRgba = remember(trimmedColorHex) {
        if (trimmedColorHex.isEmpty()) null else FilamentMapping.normalizeRgba8(trimmedColorHex)
    }
    val colorHexInvalid = trimmedColorHex.isNotEmpty() && normalizedRgba == null

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isEdit) "Edit spool" else "Add spool",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!isEdit && prefill == null && (onOpenOfdBrowser != null || onScanNfc != null)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onScanNfc != null) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onScanNfc()
                                },
                                enabled = !saving,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Nfc,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text("Scan NFC", maxLines = 1)
                            }
                        }
                        if (onOpenOfdBrowser != null) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenOfdBrowser()
                                },
                                enabled = !saving,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoStories,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text("OFD catalog", maxLines = 1)
                            }
                        }
                    }
                }

                val linkedTagUid = if (!isEdit) prefill?.tagUid?.takeIf { it.isNotBlank() } else null
                if (linkedTagUid != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Nfc,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (prefill?.dataOrigin == OPENPRINTTAG_DATA_ORIGIN) {
                                    "OpenPrintTag scanned · NFC tag $linkedTagUid will link on save"
                                } else {
                                    "NFC tag $linkedTagUid will link on save"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                val bannerText = errorMessage ?: validationError
                if (!bannerText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = material,
                    onValueChange = {
                        material = it
                        validationError = null
                    },
                    label = { Text("Material *") },
                    placeholder = { Text("e.g. PLA, PETG, ABS") },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 0.dp),
                ) {
                    items(COMMON_MATERIALS) { preset ->
                        FilterChip(
                            selected = material.trim().equals(preset, ignoreCase = true),
                            onClick = {
                                if (!saving) {
                                    material = preset
                                    validationError = null
                                }
                            },
                            label = { Text(preset) },
                        )
                    }
                }

                OutlinedTextField(
                    value = subtype,
                    onValueChange = { subtype = it },
                    label = { Text("Subtype / finish") },
                    placeholder = { Text("e.g. Basic, Matte, Silk") },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text("Brand") },
                    placeholder = { Text("e.g. Bambu Lab, Prusament") },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = colorName,
                    onValueChange = { colorName = it },
                    label = { Text("Color name") },
                    placeholder = { Text("e.g. Jade White") },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = colorHex,
                    onValueChange = { raw ->
                        val cleaned = raw.trim().removePrefix("#").take(8)
                        colorHex = cleaned
                        validationError = null
                    },
                    label = { Text("Color hex (RGBA)") },
                    placeholder = { Text("FF0000FF") },
                    singleLine = true,
                    enabled = !saving,
                    isError = colorHexInvalid,
                    leadingIcon = {
                        FilamentSwatch(hex = colorHex, size = 24.dp)
                    },
                    supportingText = {
                        Text(
                            text = when {
                                colorHexInvalid -> "Enter 6 or 8 hex digits without # (e.g. FF0000FF)"
                                normalizedRgba != null -> "Sent as $normalizedRgba"
                                else -> "6 or 8 hex digits; alpha defaults to FF"
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(QUICK_SWATCHES) { (swatchName, swatchHex) ->
                        val isSelected = normalizedRgba == swatchHex
                        val fill = parseFilamentColor(swatchHex) ?: Color.Transparent
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(fill)
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                    },
                                    shape = CircleShape,
                                )
                                .clickable(enabled = !saving) {
                                    colorHex = swatchHex
                                    if (colorName.isBlank()) colorName = swatchName
                                    validationError = null
                                },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = remainingWeightText,
                        onValueChange = {
                            remainingWeightText = it
                            validationError = null
                        },
                        label = { Text("Remaining (g)") },
                        placeholder = { Text(if (isEdit) "—" else "Full") },
                        singleLine = true,
                        enabled = !saving,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = labelWeightText,
                        onValueChange = {
                            labelWeightText = it
                            validationError = null
                        },
                        label = { Text("Total (g)") },
                        placeholder = { Text("1000") },
                        singleLine = true,
                        enabled = !saving,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = coreWeightText,
                    onValueChange = {
                        coreWeightText = it
                        validationError = null
                    },
                    label = { Text("Empty spool weight (g)") },
                    placeholder = { Text("250") },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (isLocal) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = nozzleMinText,
                            onValueChange = {
                                nozzleMinText = it
                                validationError = null
                            },
                            label = { Text("Nozzle min (°C)") },
                            singleLine = true,
                            enabled = !saving,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = nozzleMaxText,
                            onValueChange = {
                                nozzleMaxText = it
                                validationError = null
                            },
                            label = { Text("Nozzle max (°C)") },
                            singleLine = true,
                            enabled = !saving,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OutlinedTextField(
                    value = storageLocation,
                    onValueChange = { storageLocation = it },
                    label = { Text("Storage location") },
                    placeholder = { Text("e.g. Dry box A, Shelf 2") },
                    singleLine = true,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (isLocal) {
                    OutlinedTextField(
                        value = materialNumber,
                        onValueChange = { materialNumber = it },
                        label = { Text("Lot / material number") },
                        singleLine = true,
                        enabled = !saving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Notes") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(4.dp))
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !saving) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = !saving && material.isNotBlank() && !colorHexInvalid,
                    onClick = {
                        val trimmedMaterial = material.trim()
                        if (trimmedMaterial.isEmpty()) {
                            validationError = "Material is required."
                            return@Button
                        }
                        if (colorHexInvalid) {
                            validationError = "Color hex must be 6 or 8 hex digits."
                            return@Button
                        }
                        val labelStr = labelWeightText.trim()
                        val labelWeight = if (labelStr.isEmpty()) {
                            null
                        } else {
                            labelStr.toIntOrNull()?.takeIf { it > 0 } ?: run {
                                validationError = "Total weight must be a positive whole number."
                                return@Button
                            }
                        }
                        val remStr = remainingWeightText.trim()
                        val remainingWeight = if (remStr.isEmpty()) {
                            null
                        } else {
                            remStr.toDoubleOrNull()?.takeIf { it >= 0.0 } ?: run {
                                validationError = "Remaining weight must be 0 or greater."
                                return@Button
                            }
                        }
                        val coreStr = coreWeightText.trim()
                        val coreWeight = if (coreStr.isEmpty()) {
                            null
                        } else {
                            coreStr.toIntOrNull()?.takeIf { it >= 0 } ?: run {
                                validationError = "Empty spool weight must be 0 or greater."
                                return@Button
                            }
                        }
                        val nozzleMin = if (isLocal) {
                            val s = nozzleMinText.trim()
                            if (s.isEmpty()) {
                                null
                            } else {
                                s.toIntOrNull()?.takeIf { it in 0..500 } ?: run {
                                    validationError = "Nozzle min temp must be between 0 and 500 °C."
                                    return@Button
                                }
                            }
                        } else {
                            null
                        }
                        val nozzleMax = if (isLocal) {
                            val s = nozzleMaxText.trim()
                            if (s.isEmpty()) {
                                null
                            } else {
                                s.toIntOrNull()?.takeIf { it in 0..500 } ?: run {
                                    validationError = "Nozzle max temp must be between 0 and 500 °C."
                                    return@Button
                                }
                            }
                        } else {
                            null
                        }
                        if (nozzleMin != null && nozzleMax != null && nozzleMin > nozzleMax) {
                            validationError = "Nozzle min temp cannot exceed max temp."
                            return@Button
                        }

                        // Avoid writing weight_used on edit unless the user changed weight:
                        // on native inventory, writing weight_used sets weight_locked = true.
                        val weightEdited = remStr != initialRemainingText || labelStr != initialLabelText
                        val effectiveTotal = labelWeight ?: initialSpool?.labelWeight ?: 0
                        val weightUsed: Double? = when {
                            !isEdit -> {
                                if (remainingWeight != null && effectiveTotal > 0) {
                                    (effectiveTotal.toDouble() - remainingWeight).coerceIn(
                                        0.0,
                                        effectiveTotal.toDouble(),
                                    )
                                } else {
                                    0.0
                                }
                            }
                            weightEdited && remainingWeight != null && effectiveTotal > 0 -> {
                                (effectiveTotal.toDouble() - remainingWeight).coerceIn(
                                    0.0,
                                    effectiveTotal.toDouble(),
                                )
                            }
                            else -> null
                        }

                        val subtypeVal = subtype.trim().takeIf { it.isNotEmpty() }
                        val brandVal = brand.trim().takeIf { it.isNotEmpty() }
                        val colorNameVal = colorName.trim().takeIf { it.isNotEmpty() }
                        val locationVal = storageLocation.trim().takeIf { it.isNotEmpty() }
                        val noteVal = note.trim().takeIf { it.isNotEmpty() }
                        val matNumVal = if (isLocal) {
                            materialNumber.trim().takeIf { it.isNotEmpty() }
                        } else {
                            null
                        }

                        val clears = LinkedHashSet<String>()
                        if (initialSpool != null) {
                            if (subtypeVal == null && initialSpool.subtype != null) clears.add("subtype")
                            if (brandVal == null && initialSpool.brand != null) clears.add("brand")
                            if (colorNameVal == null && initialSpool.colorName != null) {
                                clears.add("color_name")
                            }
                            if (normalizedRgba == null && initialSpool.rgba != null && isLocal) {
                                clears.add("rgba")
                            }
                            if (locationVal == null && initialSpool.storageLocation != null) {
                                clears.add("storage_location")
                            }
                            if (noteVal == null && initialSpool.note != null) clears.add("note")
                            if (isLocal && matNumVal == null && initialSpool.materialNumber != null) {
                                clears.add("material_number")
                            }
                            if (isLocal && nozzleMin == null && initialSpool.nozzleTempMin != null) {
                                clears.add("nozzle_temp_min")
                            }
                            if (isLocal && nozzleMax == null && initialSpool.nozzleTempMax != null) {
                                clears.add("nozzle_temp_max")
                            }
                        }

                        onSave(
                            SpoolCreateUpdate(
                                material = trimmedMaterial,
                                subtype = subtypeVal,
                                brand = brandVal,
                                colorName = colorNameVal,
                                rgba = normalizedRgba,
                                extraColors = if (!isEdit) prefill?.extraColors else null,
                                labelWeight = labelWeight,
                                weightUsed = weightUsed,
                                coreWeight = coreWeight,
                                storageLocation = locationVal,
                                nozzleTempMin = nozzleMin,
                                nozzleTempMax = nozzleMax,
                                slicerFilament = if (!isEdit) prefill?.slicerFilament else null,
                                slicerFilamentName = if (!isEdit) prefill?.slicerFilamentName else null,
                                note = noteVal,
                                materialNumber = matNumVal,
                                dataOrigin = if (!isEdit) prefill?.dataOrigin else null,
                                clears = clears,
                            ),
                        )
                    },
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isEdit) "Save" else "Add spool")
                }
            }
        }
    }
}

@Composable
internal fun InventoryBadgePill(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    borderColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = borderColor?.let { BorderStroke(1.dp, it) },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

internal fun formatInventoryError(error: Throwable, fallback: String): String {
    val api = error as? ApiException ?: return fallback
    val detail = api.detail?.trim()?.takeIf { it.isNotEmpty() }
    if (detail != null) return detail
    return when (api.code) {
        ApiErrorCode.UNAUTHORIZED -> "Session expired. Sign in again."
        ApiErrorCode.FORBIDDEN -> "You don't have permission for this action."
        ApiErrorCode.NOT_FOUND, ApiErrorCode.ROUTE_ABSENT -> "Not available on this server."
        ApiErrorCode.NETWORK -> "Network error. Check your server connection."
        ApiErrorCode.BAD_CERTIFICATE, ApiErrorCode.CLIENT_CERT_REFUSED ->
            "TLS certificate rejected by the server."
        ApiErrorCode.EDGE_ACCESS_REQUIRED, ApiErrorCode.EDGE_ACCESS_REJECTED ->
            "Access gateway authentication required."
        else -> fallback
    }
}

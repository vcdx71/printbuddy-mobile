package tech.printbuddy.mobile.phone.ui.printers

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterCreateUpdate
import tech.printbuddy.mobile.phone.data.model.PrinterProvider
import tech.printbuddy.mobile.phone.data.model.providerOption
import tech.printbuddy.mobile.phone.data.model.withProviderOption
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.repo.CreatePrinterFailure
import tech.printbuddy.mobile.phone.data.repo.PrintersRepository
import tech.printbuddy.mobile.phone.data.store.AuthMode
import java.util.Locale

private enum class ProviderAddressKind { HOST, UUID, FROM_URL }

private enum class ProviderSecretKind { OPTIONAL_TOKEN, API_KEY, PASSWORD, ACCESS_TOKEN, NONE }

private data class ProviderFormConfig(
    val address: ProviderAddressKind,
    val secret: ProviderSecretKind,
    val urlRequired: Boolean = false,
    val urlOptional: Boolean = false,
    val hasUsername: Boolean = false,
    val urlPlaceholder: String = "http://host",
) {
    val showsUrl: Boolean get() = urlRequired || urlOptional
    val showsSecret: Boolean get() = secret != ProviderSecretKind.NONE
    val secretRequired: Boolean
        get() = secret == ProviderSecretKind.API_KEY || secret == ProviderSecretKind.ACCESS_TOKEN
}

private fun formConfigFor(provider: PrinterProvider): ProviderFormConfig? = when {
    provider.isMoonraker -> ProviderFormConfig(
        address = ProviderAddressKind.HOST,
        secret = ProviderSecretKind.OPTIONAL_TOKEN,
        urlOptional = true,
        urlPlaceholder = "http://host:7125",
    )
    provider == PrinterProvider.OCTOPRINT -> ProviderFormConfig(
        address = ProviderAddressKind.FROM_URL,
        secret = ProviderSecretKind.API_KEY,
        urlRequired = true,
        urlPlaceholder = "http://host",
    )
    provider == PrinterProvider.PRUSALINK -> ProviderFormConfig(
        address = ProviderAddressKind.HOST,
        secret = ProviderSecretKind.PASSWORD,
        urlOptional = true,
        hasUsername = true,
        urlPlaceholder = "http://host",
    )
    provider == PrinterProvider.PRUSACONNECT -> ProviderFormConfig(
        address = ProviderAddressKind.UUID,
        secret = ProviderSecretKind.ACCESS_TOKEN,
    )
    provider == PrinterProvider.ELEGOO_SDCP -> ProviderFormConfig(
        address = ProviderAddressKind.HOST,
        secret = ProviderSecretKind.NONE,
    )
    else -> null
}

private data class PickedImageMeta(
    val fileName: String,
    val contentType: String?,
    val sizeBytes: Long?,
)

private fun queryPickedImage(contentResolver: ContentResolver, uri: Uri): PickedImageMeta {
    var displayName: String? = null
    var sizeBytes: Long? = null
    val contentType = try {
        contentResolver.getType(uri)
    } catch (_: Exception) {
        null
    }
    try {
        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    displayName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx).takeIf { it >= 0L }
                }
            }
        }
    } catch (_: Exception) {
        // Fall back to MIME-derived filename and unknown size.
    }
    val ext = when (contentType?.lowercase(Locale.US)) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }
    val resolvedName = displayName ?: "printer_image.$ext"
    return PickedImageMeta(
        fileName = resolvedName,
        contentType = contentType,
        sizeBytes = sizeBytes,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditPrinterSheet(
    session: Session,
    printer: Printer?,
    onDismiss: () -> Unit,
    onSaved: (Printer) -> Unit,
    onImageUpdated: (Printer) -> Unit = {},
) {
    val isEditing = printer != null
    val isApiKey = session.profile.authMode == AuthMode.API_KEY
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val providerOptions = remember(printer?.provider) {
        val current = printer?.provider
        if (current != null && !current.known && current !in PrinterProvider.REGISTRY) {
            listOf(current) + PrinterProvider.REGISTRY
        } else {
            PrinterProvider.REGISTRY
        }
    }

    var provider by remember(printer?.id) {
        mutableStateOf(printer?.provider ?: PrinterProvider.BAMBU)
    }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }

    var name by remember(printer?.id) { mutableStateOf(printer?.name.orEmpty()) }
    var model by remember(printer?.id) { mutableStateOf(printer?.model.orEmpty()) }
    var ipAddress by remember(printer?.id) { mutableStateOf(printer?.ipAddress.orEmpty()) }
    var serialNumber by remember(printer?.id) { mutableStateOf(printer?.serialNumber.orEmpty()) }
    var username by remember(printer?.id) {
        mutableStateOf(providerOption(printer?.providerOptions, "username").orEmpty())
    }
    var notes by remember(printer?.id) { mutableStateOf(printer?.notes.orEmpty()) }
    var powerWattsText by remember(printer?.id) {
        mutableStateOf(printer?.powerWatts?.let(::formatDoubleCompact).orEmpty())
    }
    var autoArchive by remember(printer?.id) { mutableStateOf(printer?.autoArchive ?: true) }
    var isActive by remember(printer?.id) { mutableStateOf(printer?.active ?: true) }
    var requirePlateClear by remember(printer?.id) { mutableStateOf(printer?.requirePlateClear) }
    var noCloud by remember(printer?.id) { mutableStateOf(printer?.noCloud ?: false) }
    var noCloudTouched by remember(printer?.id) { mutableStateOf(false) }
    var externalCameraEnabled by remember(printer?.id) {
        mutableStateOf(printer?.hasExternalCamera ?: false)
    }
    var clearApiUrl by remember(printer?.id) { mutableStateOf(false) }

    // Write-only credentials ALWAYS start blank so saved secrets are never displayed.
    var accessCode by remember(printer?.id) { mutableStateOf("") }
    var authToken by remember(printer?.id) { mutableStateOf("") }
    var apiUrl by remember(printer?.id) { mutableStateOf("") }
    var externalCameraUrl by remember(printer?.id) { mutableStateOf("") }
    var showAccessCode by remember { mutableStateOf(false) }
    var showAuthToken by remember { mutableStateOf(false) }

    var imageFilename by remember(printer?.id) { mutableStateOf(printer?.customImageFilename) }
    var imageNonce by remember(printer?.id) { mutableIntStateOf(0) }
    var imageBusy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        val target = printer ?: return@rememberLauncherForActivityResult
        if (uri == null || imageBusy || saving) return@rememberLauncherForActivityResult
        scope.launch {
            errorMessage = null
            val meta = queryPickedImage(context.contentResolver, uri)
            if (meta.sizeBytes != null && meta.sizeBytes > PrintersRepository.MAX_PRINTER_IMAGE_BYTES) {
                errorMessage = "Image exceeds the 10 MB upload limit."
                return@launch
            }
            imageBusy = true
            try {
                val updated = session.printers.uploadPrinterImage(
                    printerId = target.id,
                    contentResolver = context.contentResolver,
                    uri = uri,
                    fileName = meta.fileName,
                    contentType = meta.contentType,
                    contentLength = meta.sizeBytes,
                )
                imageFilename = updated.customImageFilename ?: meta.fileName
                imageNonce++
                onImageUpdated(updated)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = apiErrorMessage(e, "Could not upload printer image")
            } finally {
                imageBusy = false
            }
        }
    }

    val config = remember(provider) { formConfigFor(provider) }
    val showPlateClear = printer != null &&
        (Printer.KEY_REQUIRE_PLATE_CLEAR in printer.servedKeys || printer.requirePlateClear != null)
    val keepExistingHint = "Leave blank to keep existing"
    val controlsEnabled = !saving && !imageBusy

    fun submit() {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            errorMessage = "Printer name is required."
            return
        }
        val trimmedIp = ipAddress.trim()
        val trimmedSerial = serialNumber.trim()
        val trimmedApiUrl = apiUrl.trim()

        if (provider.isBambu) {
            if (trimmedIp.isEmpty()) {
                errorMessage = "IP address is required."
                return
            }
            if (!isEditing && trimmedSerial.isEmpty()) {
                errorMessage = "Serial number is required."
                return
            }
            if (!isEditing && accessCode.isBlank()) {
                errorMessage = "Access code is required."
                return
            }
        } else if (config != null) {
            if (config.address == ProviderAddressKind.HOST && trimmedIp.isEmpty()) {
                errorMessage = "IP address or host is required."
                return
            }
            if (config.address == ProviderAddressKind.UUID && trimmedIp.isEmpty()) {
                errorMessage = "Printer UUID is required."
                return
            }
            if (config.urlRequired && trimmedApiUrl.isEmpty() && (printer == null || printer.apiUrlDisplay.isNullOrBlank())) {
                errorMessage = "API URL is required."
                return
            }
            if (config.secretRequired && !isEditing && authToken.isBlank()) {
                errorMessage = "Authentication credential is required."
                return
            }
        }

        val trimmedPower = powerWattsText.trim().replace(',', '.')
        val parsedPower: Double? = if (trimmedPower.isEmpty()) {
            null
        } else {
            val value = trimmedPower.toDoubleOrNull()
            if (value == null || value.isNaN() || value.isInfinite() || value < 0.0) {
                errorMessage = "Power rating must be a valid non-negative number."
                return
            }
            value
        }

        val updatedOptions: String? = if (config?.hasUsername == true) {
            withProviderOption(printer?.providerOptions, "username", username)
                ?: run {
                    errorMessage = "Existing provider options could not be updated."
                    return
                }
        } else {
            null
        }

        val trimmedExtCamUrl = externalCameraUrl.trim()
        val sendExtCamUrl = if (externalCameraEnabled) trimmedExtCamUrl.takeIf { it.isNotEmpty() } else null
        val sendExtCamEnabled: Boolean? = if (printer != null) {
            val changed = externalCameraEnabled != printer.hasExternalCamera
            if (changed || sendExtCamUrl != null) externalCameraEnabled else null
        } else {
            if (externalCameraEnabled || sendExtCamUrl != null) true else null
        }

        val sendNoCloud: Boolean? = if (provider.isBambu && (noCloudTouched || printer?.noCloud != null)) {
            noCloud
        } else {
            null
        }

        val sendIp: String? = when {
            provider.isBambu -> trimmedIp
            config?.address == ProviderAddressKind.FROM_URL -> null
            else -> trimmedIp.takeIf { it.isNotEmpty() }
        }

        scope.launch {
            errorMessage = null
            saving = true
            try {
                val result = if (printer == null) {
                    session.printers.create(
                        PrinterCreateUpdate(
                            name = trimmedName,
                            ipAddress = sendIp,
                            serialNumber = if (provider.isBambu) trimmedSerial else null,
                            accessCode = if (provider.isBambu) accessCode.takeIf { it.isNotBlank() } else null,
                            model = model.trim().takeIf { it.isNotEmpty() },
                            provider = provider,
                            apiUrl = trimmedApiUrl.takeIf { it.isNotEmpty() },
                            authToken = if (!provider.isBambu) authToken.takeIf { it.isNotBlank() } else null,
                            providerOptions = updatedOptions,
                            autoArchive = autoArchive,
                            noCloud = sendNoCloud,
                            powerWatts = parsedPower,
                            notes = notes.trim().takeIf { it.isNotEmpty() },
                            externalCameraUrl = sendExtCamUrl,
                            externalCameraEnabled = sendExtCamEnabled,
                        ),
                    )
                } else {
                    // Omit KEY_WEAR_COST_PER_HOUR and untouched optional keys so PATCH never clears them.
                    val preservedServedKeys = printer.servedKeys -
                        Printer.KEY_WEAR_COST_PER_HOUR -
                        if (showPlateClear) emptySet() else setOf(Printer.KEY_REQUIRE_PLATE_CLEAR)
                    session.printers.update(
                        printerId = printer.id,
                        request = PrinterCreateUpdate(
                            name = trimmedName,
                            ipAddress = sendIp,
                            accessCode = if (provider.isBambu) accessCode.takeIf { it.isNotBlank() } else null,
                            model = model.trim(),
                            apiUrl = if (clearApiUrl) null else trimmedApiUrl.takeIf { it.isNotEmpty() },
                            clearApiUrl = clearApiUrl,
                            authToken = if (!provider.isBambu) authToken.takeIf { it.isNotBlank() } else null,
                            providerOptions = updatedOptions,
                            autoArchive = autoArchive,
                            isActive = isActive,
                            requirePlateClear = if (showPlateClear) requirePlateClear else null,
                            noCloud = sendNoCloud,
                            powerWatts = parsedPower,
                            notes = notes.trim(),
                            externalCameraUrl = sendExtCamUrl,
                            externalCameraEnabled = sendExtCamEnabled,
                            servedKeys = preservedServedKeys,
                        ),
                    )
                }
                onSaved(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                errorMessage = if (printer == null) {
                    formatCreatePrinterError(e)
                } else {
                    apiErrorMessage(e, "Could not update printer")
                }
            } catch (e: Throwable) {
                errorMessage = apiErrorMessage(
                    e,
                    if (printer == null) "Could not add printer" else "Could not update printer",
                )
            } finally {
                saving = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (controlsEnabled) onDismiss() },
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
            Text(
                text = if (isEditing) "Edit printer" else "Add printer",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            val currentError = errorMessage
            if (currentError != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = currentError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            if (printer != null) {
                PrinterImageEditor(
                    printerId = printer.id,
                    printerName = printer.name,
                    imageFilename = imageFilename,
                    imageNonce = imageNonce,
                    session = session,
                    busy = imageBusy,
                    enabled = controlsEnabled && !isApiKey,
                    onUploadClick = { imagePicker.launch("image/*") },
                    onRemoveClick = {
                        scope.launch {
                            errorMessage = null
                            imageBusy = true
                            try {
                                val updated = session.printers.deletePrinterImage(printer.id)
                                imageFilename = null
                                imageNonce++
                                onImageUpdated(updated)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                errorMessage = apiErrorMessage(e, "Could not remove printer image")
                            } finally {
                                imageBusy = false
                            }
                        }
                    },
                )
                HorizontalDivider()
            }

            ExposedDropdownMenuBox(
                expanded = providerMenuExpanded && !isEditing,
                onExpandedChange = { if (!isEditing && controlsEnabled) providerMenuExpanded = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = providerDisplayName(provider),
                    onValueChange = {},
                    readOnly = true,
                    enabled = !isEditing && controlsEnabled,
                    label = { Text("Provider") },
                    trailingIcon = {
                        if (!isEditing) {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerMenuExpanded)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(
                            type = ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                            enabled = !isEditing && controlsEnabled,
                        ),
                )
                ExposedDropdownMenu(
                    expanded = providerMenuExpanded && !isEditing,
                    onDismissRequest = { providerMenuExpanded = false },
                ) {
                    for (option in providerOptions) {
                        DropdownMenuItem(
                            text = { Text(providerDisplayName(option)) },
                            onClick = {
                                provider = option
                                providerMenuExpanded = false
                                clearApiUrl = false
                                errorMessage = null
                            },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                enabled = controlsEnabled,
                modifier = Modifier.fillMaxWidth(),
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    placeholder = {
                        Text(if (provider.isBambu) "e.g. X1C, P1S, A1, H2D" else "Optional model name")
                    },
                    singleLine = true,
                    enabled = controlsEnabled,
                    trailingIcon = if (provider.isBambu) {
                        {
                            IconButton(
                                onClick = { modelMenuExpanded = true },
                                enabled = controlsEnabled,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Choose Bambu model",
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (provider.isBambu) {
                    DropdownMenu(
                        expanded = modelMenuExpanded,
                        onDismissRequest = { modelMenuExpanded = false },
                    ) {
                        for (option in BAMBU_MODEL_OPTIONS) {
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    model = option
                                    modelMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            when {
                provider.isBambu -> {
                    OutlinedTextField(
                        value = ipAddress,
                        onValueChange = { ipAddress = it },
                        label = { Text("IP address") },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        enabled = controlsEnabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = serialNumber,
                        onValueChange = { serialNumber = it },
                        label = { Text("Serial number") },
                        singleLine = true,
                        readOnly = isEditing,
                        enabled = !isEditing && controlsEnabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SecretTextField(
                        value = accessCode,
                        onValueChange = { accessCode = it },
                        label = "Access code",
                        supportingText = if (isEditing) keepExistingHint else null,
                        revealed = showAccessCode,
                        onToggleReveal = { showAccessCode = !showAccessCode },
                        enabled = controlsEnabled,
                    )
                }
                config != null -> {
                    if (config.address == ProviderAddressKind.HOST || config.address == ProviderAddressKind.UUID) {
                        OutlinedTextField(
                            value = ipAddress,
                            onValueChange = { ipAddress = it },
                            label = {
                                Text(
                                    if (config.address == ProviderAddressKind.UUID) {
                                        "Printer UUID"
                                    } else {
                                        "IP address or host"
                                    },
                                )
                            },
                            singleLine = true,
                            enabled = controlsEnabled,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (config.showsUrl) {
                        val display = printer?.apiUrlDisplay
                        if (isEditing && !display.isNullOrBlank()) {
                            Text(
                                text = "Current address: $display",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = apiUrl,
                            onValueChange = {
                                apiUrl = it
                                if (it.isNotBlank()) clearApiUrl = false
                            },
                            label = {
                                Text(if (config.urlOptional) "API URL (optional)" else "API URL")
                            },
                            placeholder = { Text(config.urlPlaceholder) },
                            supportingText = {
                                val hint = when {
                                    isEditing -> keepExistingHint
                                    config.urlOptional -> "Overrides the default derived from host"
                                    else -> null
                                }
                                if (hint != null) Text(hint)
                            },
                            singleLine = true,
                            enabled = controlsEnabled && !clearApiUrl,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (isEditing && config.urlOptional && !display.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = clearApiUrl,
                                    enabled = controlsEnabled,
                                    onCheckedChange = { checked ->
                                        clearApiUrl = checked
                                        if (checked) apiUrl = ""
                                    },
                                )
                                Text(
                                    text = "Clear custom URL",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                    if (config.hasUsername) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            placeholder = { Text("maker") },
                            singleLine = true,
                            enabled = controlsEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (config.showsSecret) {
                        val secretLabel = when (config.secret) {
                            ProviderSecretKind.API_KEY -> "API key"
                            ProviderSecretKind.PASSWORD -> "Password or API key"
                            ProviderSecretKind.ACCESS_TOKEN -> "Access token"
                            ProviderSecretKind.OPTIONAL_TOKEN -> "Auth token (optional)"
                            ProviderSecretKind.NONE -> "Auth token"
                        }
                        SecretTextField(
                            value = authToken,
                            onValueChange = { authToken = it },
                            label = secretLabel,
                            supportingText = if (isEditing) keepExistingHint else null,
                            revealed = showAuthToken,
                            onToggleReveal = { showAuthToken = !showAuthToken },
                            enabled = controlsEnabled,
                        )
                    }
                }
                else -> {
                    OutlinedTextField(
                        value = ipAddress,
                        onValueChange = { ipAddress = it },
                        label = { Text("IP address or host") },
                        singleLine = true,
                        enabled = controlsEnabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val display = printer?.apiUrlDisplay
                    if (isEditing && !display.isNullOrBlank()) {
                        Text(
                            text = "Current address: $display",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SecretTextField(
                        value = authToken,
                        onValueChange = { authToken = it },
                        label = "Auth token",
                        supportingText = if (isEditing) keepExistingHint else null,
                        revealed = showAuthToken,
                        onToggleReveal = { showAuthToken = !showAuthToken },
                        enabled = controlsEnabled,
                    )
                }
            }

            HorizontalDivider()

            SwitchRow(
                label = "External camera",
                checked = externalCameraEnabled,
                enabled = controlsEnabled,
                onCheckedChange = { externalCameraEnabled = it },
            )
            if (externalCameraEnabled) {
                OutlinedTextField(
                    value = externalCameraUrl,
                    onValueChange = { externalCameraUrl = it },
                    label = { Text("External camera URL") },
                    placeholder = { Text("rtsp:// or http://") },
                    supportingText = if (isEditing) {
                        { Text(keepExistingHint) }
                    } else {
                        null
                    },
                    singleLine = true,
                    enabled = controlsEnabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = powerWattsText,
                onValueChange = { powerWattsText = it },
                label = { Text("Power rating (W)") },
                placeholder = { Text("Optional, e.g. 120") },
                singleLine = true,
                enabled = controlsEnabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            SwitchRow(
                label = "Auto-archive prints",
                checked = autoArchive,
                enabled = controlsEnabled,
                onCheckedChange = { autoArchive = it },
            )

            if (isEditing) {
                SwitchRow(
                    label = "Active",
                    checked = isActive,
                    enabled = controlsEnabled,
                    onCheckedChange = { isActive = it },
                )
            }

            if (provider.isBambu && (printer == null || printer.noCloud != null)) {
                SwitchRow(
                    label = "LAN only (no cloud)",
                    checked = noCloud,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        noCloud = it
                        noCloudTouched = true
                    },
                )
            }

            if (showPlateClear) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Require plate clear",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = requirePlateClear == null,
                            enabled = controlsEnabled,
                            onClick = { requirePlateClear = null },
                            label = { Text("Server default") },
                        )
                        FilterChip(
                            selected = requirePlateClear == true,
                            enabled = controlsEnabled,
                            onClick = { requirePlateClear = true },
                            label = { Text("Always") },
                        )
                        FilterChip(
                            selected = requirePlateClear == false,
                            enabled = controlsEnabled,
                            onClick = { requirePlateClear = false },
                            label = { Text("Never") },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 4,
                enabled = controlsEnabled,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = controlsEnabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = ::submit,
                    enabled = controlsEnabled,
                    modifier = Modifier.weight(1f),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    }
                    Text(if (isEditing) "Save" else "Add printer")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrinterImageEditor(
    printerId: Int,
    printerName: String,
    imageFilename: String?,
    imageNonce: Int,
    session: Session,
    busy: Boolean,
    enabled: Boolean,
    onUploadClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    val hasImage = !imageFilename.isNullOrBlank()
    val version = resolveImageVersion(imageFilename, imageNonce)
    val imageUrl = remember(session, printerId, version, hasImage) {
        if (hasImage) {
            session.printers.imageUrl(printerId, version).takeIf { it.isNotBlank() }
        } else {
            null
        }
    }
    var loaded by remember(imageUrl) { mutableStateOf(false) }
    var failed by remember(imageUrl) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Printer image",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                modifier = Modifier.size(76.dp),
                shape = RoundedCornerShape(14.dp),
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
                            contentDescription = printerName,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    if (imageUrl != null && !failed) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = printerName,
                            imageLoader = session.imageLoader,
                            contentScale = ContentScale.Crop,
                            onSuccess = { loaded = true },
                            onError = { failed = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onUploadClick,
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Upload image")
                }
                if (hasImage) {
                    OutlinedButton(
                        onClick = onRemoveClick,
                        enabled = enabled,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Remove image")
                    }
                }
            }
        }
        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
            )
        }
    }
}

@Composable
private fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    supportingText: String?,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    enabled: Boolean,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supportingText?.let { hint -> { Text(hint) } },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (revealed) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
        ),
        trailingIcon = {
            IconButton(onClick = onToggleReveal, enabled = enabled) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (revealed) "Hide value" else "Show value",
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

private fun formatCreatePrinterError(error: ApiException): String {
    val classified = PrintersRepository.classifyCreateError(error)
    return when (classified.failure) {
        CreatePrinterFailure.CONNECTION_FAILED ->
            error.detail ?: "Could not connect to printer. Check address and credentials."
        CreatePrinterFailure.OCTOPRINT_KEY_REJECTED ->
            "OctoPrint rejected the API key. Use a user or application key from OctoPrint settings."
        CreatePrinterFailure.OCTOPRINT_PERMISSIONS_MISSING -> {
            if (classified.missingPermissions.isNotEmpty()) {
                "OctoPrint API key is missing permissions: ${classified.missingPermissions.joinToString(", ")}."
            } else {
                "OctoPrint API key is missing required permissions."
            }
        }
        CreatePrinterFailure.DUPLICATE_SERIAL ->
            "A printer with this serial number already exists."
        CreatePrinterFailure.FORBIDDEN ->
            error.detail ?: "You do not have permission to add printers."
        CreatePrinterFailure.OTHER ->
            apiErrorMessage(error, "Could not add printer")
    }
}

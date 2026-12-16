package tech.printbuddy.mobile.phone.ui.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.ColorImage
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.data.model.AmsTray
import tech.printbuddy.mobile.phone.data.model.AmsUnit
import tech.printbuddy.mobile.phone.data.model.ArchiveStats
import tech.printbuddy.mobile.phone.data.model.FailureAnalysis
import tech.printbuddy.mobile.phone.data.model.FilamentSpool
import tech.printbuddy.mobile.phone.data.model.GyroidVaultFile
import tech.printbuddy.mobile.phone.data.model.GyroidVaultModel
import tech.printbuddy.mobile.phone.data.model.GyroidVaultTag
import tech.printbuddy.mobile.phone.data.model.HmsCatalog
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterFanSpeeds
import tech.printbuddy.mobile.phone.data.model.PrinterProvider
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.ServerStats
import tech.printbuddy.mobile.phone.data.model.SmartPlug
import tech.printbuddy.mobile.phone.data.model.SmartPlugEnergy
import tech.printbuddy.mobile.phone.data.model.SmartPlugReading
import tech.printbuddy.mobile.phone.data.model.SmartPlugStatus
import tech.printbuddy.mobile.phone.data.model.SpoolAssignment
import tech.printbuddy.mobile.phone.data.net.WsConnectionState
import tech.printbuddy.mobile.phone.data.repo.ArchiveSlim
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.extras.StatsContent
import tech.printbuddy.mobile.phone.ui.extras.StatsRange
import tech.printbuddy.mobile.phone.ui.extras.StatsSnapshot
import tech.printbuddy.mobile.phone.ui.gyroidvault.ModelCard
import tech.printbuddy.mobile.phone.ui.inventory.SpoolCard
import tech.printbuddy.mobile.phone.ui.printers.AmsUnitCard
import tech.printbuddy.mobile.phone.ui.printers.DetailHeaderCard
import tech.printbuddy.mobile.phone.ui.printers.DetailSectionCard
import tech.printbuddy.mobile.phone.ui.printers.PrinterDashboardCard
import tech.printbuddy.mobile.phone.ui.printers.SmartPlugCard
import tech.printbuddy.mobile.phone.ui.printers.TempSlot
import tech.printbuddy.mobile.phone.ui.printers.TemperatureTile
import tech.printbuddy.mobile.phone.ui.printers.WsConnectionBadge
import tech.printbuddy.mobile.phone.ui.queue.ActiveQueueCard
import tech.printbuddy.mobile.phone.ui.queue.GateResumeBanner
import tech.printbuddy.mobile.phone.ui.theme.AccentPreset
import tech.printbuddy.mobile.phone.ui.theme.PrintbuddyPhoneTheme

private const val PHONE_BG = 0xFF0A0F12

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun PreviewTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val handler = remember(context) {
        AsyncImagePreviewHandler { request ->
            val resId = when (request.data.toString()) {
                "preview://gv_box" -> R.drawable.preview_gv_box
                "preview://gv_drypod" -> R.drawable.preview_gv_drypod
                "preview://gv_rack" -> R.drawable.preview_gv_rack
                "preview://gv_hook" -> R.drawable.preview_gv_hook
                "preview://gv_carousel" -> R.drawable.preview_gv_carousel
                "preview://print_bin" -> R.drawable.preview_print_bin
                "preview://print_skadis" -> R.drawable.preview_print_skadis
                "preview://printer_x1c" -> R.drawable.preview_printer_x1c
                "preview://printer_a1mini" -> R.drawable.preview_printer_a1mini
                "preview://printer_voron" -> R.drawable.preview_printer_voron
                else -> null
            }
            resId?.let { ContextCompat.getDrawable(context, it)?.asImage() }
                ?: ColorImage(0xFF161E24.toInt())
        }
    }
    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides handler) {
        PrintbuddyPhoneTheme(darkTheme = true, accentPreset = AccentPreset.CYAN, content = content)
    }
}

private data class PreviewTab(val label: String, val icon: ImageVector)

private val PREVIEW_TABS = listOf(
    PreviewTab("Printers", Icons.Rounded.Print),
    PreviewTab("Queue", Icons.AutoMirrored.Rounded.FormatListBulleted),
    PreviewTab("Archive", Icons.Rounded.History),
    PreviewTab("Filaments", Icons.Rounded.Album),
    PreviewTab("Library", Icons.Rounded.Folder),
)

@Composable
private fun PreviewBottomBar(selectedIndex: Int) {
    NavigationBar {
        PREVIEW_TABS.forEachIndexed { idx, tab ->
            NavigationBarItem(
                selected = idx == selectedIndex,
                onClick = {},
                icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
                label = {
                    Text(
                        text = tab.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

private val sampleX1cAms = AmsUnit(
    id = 0,
    name = "AMS 1",
    humidity = 22,
    temp = 26.4,
    trays = listOf(
        AmsTray(id = 0, trayColor = "1E88E5FF", trayType = "PLA", traySubBrands = "PLA Matte", remain = 78, exists = true, inHotend = true),
        AmsTray(id = 1, trayColor = "F5F5F5FF", trayType = "PLA", traySubBrands = "PLA Basic", remain = 62, exists = true),
        AmsTray(id = 2, trayColor = "263238FF", trayType = "PETG", traySubBrands = "PETG HF", remain = 91, exists = true),
        AmsTray(id = 3, trayColor = "FF7043FF", trayType = "PETG", traySubBrands = "PETG Basic", remain = 44, exists = true),
    ),
)

private val sampleA1Ams = AmsUnit(
    id = 0,
    name = "AMS lite",
    trays = listOf(
        AmsTray(id = 0, trayColor = "26A69AFF", trayType = "PLA", remain = 85, exists = true),
        AmsTray(id = 1, trayColor = "FDD835FF", trayType = "PLA", remain = 35, exists = true),
        AmsTray(id = 2, trayColor = "8E24AAFF", trayType = "PLA", remain = 54, exists = true),
        AmsTray(id = 3, trayColor = "CFD8DCFF", trayType = "PLA", remain = 100, exists = true),
    ),
)

private val samplePrinters = listOf(
    Printer(id = 1, name = "Studio X1C", model = "X1C", provider = PrinterProvider.BAMBU, hasCustomImage = true, customImageFilename = "preview://printer_x1c"),
    Printer(id = 2, name = "Bench A1 Mini", model = "A1 Mini", provider = PrinterProvider.BAMBU, hasCustomImage = true, customImageFilename = "preview://printer_a1mini"),
    Printer(id = 3, name = "Voron 2.4 350", model = "Voron 2.4", provider = PrinterProvider.MAINSAIL, hasExternalCamera = true, hasCustomImage = true, customImageFilename = "preview://printer_voron"),
)

private val sampleX1cStatus = PrinterStatus(
    id = 1,
    name = "Studio X1C",
    connected = true,
    state = "RUNNING",
    currentPrint = "Gridfinity 4x2 Deep Bin — Plate 1",
    progress = 68.0,
    remainingTime = 84,
    layerNum = 142,
    totalLayers = 210,
    stgCurName = "Printing",
    chamberLightOn = true,
    speedLevel = 2,
    temperatures = mapOf("nozzle" to 220.0, "bed" to 55.0, "chamber" to 36.0),
    targets = mapOf("nozzle" to 220.0, "bed" to 55.0, "chamber" to 0.0),
    fanSpeeds = PrinterFanSpeeds(part = 80, aux = 30, chamber = 40),
    ams = listOf(sampleX1cAms),
    wifiSignal = -48,
    trayNow = 0,
    coverUrl = "preview://print_bin",
    chamberLightSupported = true,
)

private val sampleA1Status = PrinterStatus(
    id = 2,
    name = "Bench A1 Mini",
    connected = true,
    state = "FINISH",
    currentPrint = "Cable Comb Set (12x)",
    progress = 100.0,
    awaitingPlateClear = true,
    temperatures = mapOf("nozzle" to 31.0, "bed" to 28.0),
    targets = mapOf("nozzle" to 0.0, "bed" to 0.0),
    ams = listOf(sampleA1Ams),
)

private val sampleVoronStatus = PrinterStatus(
    id = 3,
    name = "Voron 2.4 350",
    connected = true,
    state = "IDLE",
    temperatures = mapOf("nozzle" to 24.0, "bed" to 23.0, "chamber" to 24.0),
    targets = mapOf("nozzle" to 0.0, "bed" to 0.0, "chamber" to 0.0),
)

private val sampleX1cPlug = SmartPlugReading(
    plug = SmartPlug(id = 10, name = "Studio X1C Outlet", printerId = 1, lastState = "ON"),
    status = SmartPlugStatus(
        state = "ON",
        reachable = true,
        powerW = 146.4,
        energy = SmartPlugEnergy(power = 146.4, today = 1.42),
    ),
)

private val sampleA1Plug = SmartPlugReading(
    plug = SmartPlug(id = 11, name = "A1 Mini Outlet", printerId = 2, lastState = "ON"),
    status = SmartPlugStatus(state = "ON", reachable = true, powerW = 6.2),
)

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Printers Dashboard", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = PHONE_BG)
@Composable
fun PrintersDashboardPreview() {
    PreviewTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Menu, contentDescription = "Menu") }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Printers")
                            WsConnectionBadge(WsConnectionState.CONNECTED)
                        }
                    },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                    },
                )
            },
            bottomBar = { PreviewBottomBar(selectedIndex = 0) },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = {},
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add printer") },
                )
            },
        ) { inner ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    PrinterDashboardCard(
                        printer = samplePrinters[0],
                        status = sampleX1cStatus,
                        plugReading = sampleX1cPlug,
                        session = null,
                        imageRevision = 0,
                        is24Hour = false,
                        canViewCamera = true,
                        canClearPlate = true,
                        isClearingPlate = false,
                        isTogglingPlug = false,
                        onOpen = {},
                        onRequestEdit = {},
                        onOpenCamera = {},
                        onClearPlate = {},
                        onRequestTogglePlug = {},
                        onRefreshStatus = {},
                    )
                }
                item {
                    PrinterDashboardCard(
                        printer = samplePrinters[1],
                        status = sampleA1Status,
                        plugReading = sampleA1Plug,
                        session = null,
                        imageRevision = 0,
                        is24Hour = false,
                        canViewCamera = true,
                        canClearPlate = true,
                        isClearingPlate = false,
                        isTogglingPlug = false,
                        onOpen = {},
                        onRequestEdit = {},
                        onOpenCamera = {},
                        onClearPlate = {},
                        onRequestTogglePlug = {},
                        onRefreshStatus = {},
                    )
                }
                item {
                    PrinterDashboardCard(
                        printer = samplePrinters[2],
                        status = sampleVoronStatus,
                        plugReading = null,
                        session = null,
                        imageRevision = 0,
                        is24Hour = false,
                        canViewCamera = true,
                        canClearPlate = true,
                        isClearingPlate = false,
                        isTogglingPlug = false,
                        onOpen = {},
                        onRequestEdit = {},
                        onOpenCamera = {},
                        onClearPlate = {},
                        onRequestTogglePlug = {},
                        onRefreshStatus = {},
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Printer Detail", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = PHONE_BG)
@Composable
fun PrinterDetailPreview() {
    PreviewTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {}) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Studio X1C", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Videocam, contentDescription = "Camera") }
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Edit, contentDescription = "Edit") }
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                    },
                )
            },
        ) { inner ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    DetailHeaderCard(
                        printer = samplePrinters[0],
                        status = sampleX1cStatus,
                        session = null,
                        imageRevision = 0,
                        hmsCatalog = HmsCatalog.EMPTY,
                        is24Hour = false,
                        canClearPlate = true,
                        clearingPlate = false,
                        onClearPlate = {},
                        onOpenQueue = {},
                    )
                }
                item {
                    DetailSectionCard(title = "Print controls") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.width(6.dp))
                                Text("Pause")
                            }
                            OutlinedButton(
                                onClick = {},
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val speeds = listOf("Silent", "Standard", "Sport", "Ludicrous")
                            items(speeds.size) { i ->
                                FilterChip(
                                    selected = i == 1,
                                    onClick = {},
                                    label = { Text(speeds[i]) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Chamber light", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = true, onCheckedChange = {})
                        }
                    }
                }
                item {
                    DetailSectionCard(title = "Temperatures") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TemperatureTile(
                                slot = TempSlot("Nozzle", 220.0, 220.0, true, 320, listOf(200, 220, 250)) {},
                                enabled = true,
                                onClick = {},
                                modifier = Modifier.weight(1f),
                            )
                            TemperatureTile(
                                slot = TempSlot("Bed", 55.0, 55.0, true, 140, listOf(55, 70, 100)) {},
                                enabled = true,
                                onClick = {},
                                modifier = Modifier.weight(1f),
                            )
                            TemperatureTile(
                                slot = TempSlot("Chamber", 36.0, 0.0, false, 65, emptyList()) {},
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                item {
                    AmsUnitCard(unit = sampleX1cAms, position = 0, status = sampleX1cStatus)
                }
                item {
                    SmartPlugCard(reading = sampleX1cPlug, busy = false, enabled = true, onToggle = {})
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Print Queue", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = PHONE_BG)
@Composable
fun QueuePreview() {
    PreviewTheme {
        val items = listOf(
            QueueItem(
                id = 101,
                position = 1,
                status = "printing",
                printerId = 1,
                printerName = "Studio X1C",
                libraryFileId = 42,
                libraryFileName = "Gridfinity 4x2 Deep Bin",
                libraryFileThumbnail = "preview://print_bin",
                printTimeSeconds = 11_400,
                filamentUsedGrams = 148.5,
                filamentType = "PLA",
                filamentColor = "#1E88E5,#F5F5F5",
                createdAt = "2026-12-16T16:15:00Z",
            ),
            QueueItem(
                id = 102,
                position = 2,
                status = "pending",
                printerId = 1,
                printerName = "Studio X1C",
                libraryFileId = 43,
                libraryFileName = "Gridfinity Rugged Box (5x4)",
                libraryFileThumbnail = "preview://gv_box",
                printTimeSeconds = 10_200,
                filamentUsedGrams = 132.0,
                filamentType = "PLA",
                filamentColor = "#1E88E5",
                createdAt = "2026-12-16T16:18:00Z",
            ),
            QueueItem(
                id = 103,
                position = 3,
                status = "pending",
                targetModel = "X1C",
                libraryFileId = 51,
                libraryFileName = "Skadis Hex Driver Rack",
                libraryFileThumbnail = "preview://print_skadis",
                printTimeSeconds = 5_700,
                filamentUsedGrams = 64.2,
                filamentType = "PETG",
                filamentColor = "#263238,#FF7043",
                manualStart = true,
                createdAt = "2026-12-16T17:02:00Z",
            ),
        )
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Menu, contentDescription = "Menu") }
                    },
                    title = { Text("Queue") },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                    },
                )
            },
            bottomBar = { PreviewBottomBar(selectedIndex = 1) },
        ) { inner ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
            ) {
                PrimaryTabRow(selectedTabIndex = 0) {
                    Tab(selected = true, onClick = {}, text = { Text("Active (3)") })
                    Tab(selected = false, onClick = {}, text = { Text("History") })
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        GateResumeBanner(
                            message = "Bench A1 Mini is waiting for the build plate to be cleared.",
                            busy = false,
                            onResume = {},
                        )
                    }
                    items(items.size) { i ->
                        val item = items[i]
                        ActiveQueueCard(
                            session = null,
                            item = item,
                            printerName = item.printerName,
                            printerBusy = item.printerId == 1,
                            waitingIndex = if (item.status == "pending") i - 1 else null,
                            waitingCount = 2,
                            isBusy = false,
                            isReordering = false,
                            canUpdate = true,
                            canDelete = true,
                            canStart = true,
                            showDuplicate = false,
                            showStartNow = false,
                            is24Hour = false,
                            onMoveUp = {},
                            onMoveDown = {},
                            onStart = {},
                            onStartNow = {},
                            onOpenMapping = {},
                            onOpenPrinter = {},
                            onEdit = {},
                            onDuplicate = {},
                            onRequestCancel = {},
                            onRequestStop = {},
                            onRequestDelete = {},
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "GyroidVault", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = PHONE_BG)
@Composable
fun GyroidVaultPreview() {
    PreviewTheme {
        val context = LocalContext.current
        val imageLoader = remember(context) { ImageLoader.Builder(context).build() }
        val models = listOf(
            GyroidVaultModel(
                id = 1,
                name = "Gridfinity Rugged Box (5x4)",
                description = "Parametric latched storage case with gasket groove.",
                categoryName = "Organization",
                thumbnailPath = "preview://gv_box",
                fileCount = 4,
                fileTypes = listOf("3mf", "stl"),
                printCount = 12,
                tags = listOf(GyroidVaultTag(1, "gridfinity"), GyroidVaultTag(2, "storage")),
                files = listOf(GyroidVaultFile(11, "box_5x4.3mf", "3mf", 2_450_000L, true, importedLibraryFileId = 42)),
            ),
            GyroidVaultModel(
                id = 2,
                name = "AMS Silica Dry Pod v3",
                description = "Snap-fit desiccant pods with hygrometer window for AMS.",
                categoryName = "Printer Mods",
                thumbnailPath = "preview://gv_drypod",
                fileCount = 3,
                fileTypes = listOf("3mf"),
                printCount = 8,
                tags = listOf(GyroidVaultTag(3, "ams"), GyroidVaultTag(4, "bambu")),
            ),
            GyroidVaultModel(
                id = 3,
                name = "Modular 10-Inch Rack Shelf",
                description = "Ventilated 1U mini-PC and switch tray with cable tie slots.",
                categoryName = "Homelab",
                thumbnailPath = "preview://gv_rack",
                fileCount = 6,
                fileTypes = listOf("3mf", "step"),
                printCount = 5,
                tags = listOf(GyroidVaultTag(5, "rack"), GyroidVaultTag(6, "petg")),
            ),
            GyroidVaultModel(
                id = 4,
                name = "Under-Desk Headphone Hook",
                description = "No-supports curved clamp for 20–38 mm desks.",
                categoryName = "Desk",
                thumbnailPath = "preview://gv_hook",
                fileCount = 2,
                fileTypes = listOf("3mf", "stl"),
                printCount = 3,
            ),
            GyroidVaultModel(
                id = 5,
                name = "Hex-Bit Driver Carousel",
                description = "36-bit rotating magnetic stand with print-in-place bearing.",
                categoryName = "Workshop",
                thumbnailPath = "preview://gv_carousel",
                fileCount = 3,
                fileTypes = listOf("3mf"),
                printCount = 9,
                files = listOf(GyroidVaultFile(51, "carousel.3mf", "3mf", 1_120_000L, true, importedLibraryFileId = 77)),
            ),
        )
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {}) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("GyroidVault") },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                    },
                )
            },
        ) { inner ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
            ) {
                PrimaryTabRow(selectedTabIndex = 0) {
                    Tab(selected = true, onClick = {}, text = { Text("Browse") })
                    Tab(selected = false, onClick = {}, text = { Text("Recent imports") })
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        SearchField(query = "", onQueryChange = {}, placeholder = "Search GyroidVault")
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val chips = listOf("Updated" to true, "3MF" to true, "Organization" to false, "Printer Mods" to false, "Homelab" to false)
                            items(chips) { (label, selected) ->
                                FilterChip(selected = selected, onClick = {}, label = { Text(label) })
                            }
                        }
                    }
                    items(models) { model ->
                        ModelCard(
                            model = model,
                            thumbnailUrl = model.thumbnailPath,
                            imageLoader = imageLoader,
                            isImported = model.id == 1 || model.id == 5,
                            onClick = {},
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Filaments", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = PHONE_BG)
@Composable
fun FilamentsPreview() {
    PreviewTheme {
        val spools = listOf(
            FilamentSpool(
                id = 1,
                material = "PLA",
                subtype = "Matte",
                colorName = "Marine Blue",
                rgba = "1E88E5FF",
                brand = "Bambu Lab",
                labelWeight = 1000,
                weightUsed = 220.0,
                storageLocation = "AMS 1",
                dataOrigin = "ofdb",
            ),
            FilamentSpool(
                id = 2,
                material = "PETG",
                subtype = "HF",
                colorName = "Dark Charcoal",
                rgba = "263238FF",
                brand = "Polymaker",
                labelWeight = 1000,
                weightUsed = 90.0,
                storageLocation = "AMS 1",
                dataOrigin = "ofdb",
            ),
            FilamentSpool(
                id = 3,
                material = "PETG",
                subtype = "Basic",
                colorName = "Signal Orange",
                rgba = "FF7043FF",
                brand = "Prusament",
                labelWeight = 1000,
                weightUsed = 560.0,
                storageLocation = "Drybox B",
            ),
            FilamentSpool(
                id = 4,
                material = "PLA",
                subtype = "Basic",
                colorName = "Teal",
                rgba = "26A69AFF",
                brand = "eSUN",
                labelWeight = 1000,
                weightUsed = 150.0,
                storageLocation = "AMS lite",
                dataOrigin = "ofdb",
            ),
            FilamentSpool(
                id = 5,
                material = "ASA",
                colorName = "Galaxy Black",
                rgba = "1F2428FF",
                brand = "Prusament",
                labelWeight = 850,
                weightUsed = 710.0,
                lowStockThresholdPct = 20,
                storageLocation = "Shelf 2",
            ),
        )
        val assignments = mapOf(
            1 to listOf(SpoolAssignment(spoolId = 1, printerId = 1, amsId = 0, trayId = 0, printerName = "Studio X1C", amsLabel = "AMS 1")),
            2 to listOf(SpoolAssignment(spoolId = 2, printerId = 1, amsId = 0, trayId = 2, printerName = "Studio X1C", amsLabel = "AMS 1")),
            4 to listOf(SpoolAssignment(spoolId = 4, printerId = 2, amsId = 0, trayId = 0, printerName = "Bench A1 Mini", amsLabel = "AMS lite")),
        )
        val printerNames = mapOf(1 to "Studio X1C", 2 to "Bench A1 Mini", 3 to "Voron 2.4 350")
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Menu, contentDescription = "Menu") }
                    },
                    title = { Text("Filaments") },
                    actions = {
                        TextButton(onClick = {}) {
                            Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Catalog")
                        }
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                    },
                )
            },
            bottomBar = { PreviewBottomBar(selectedIndex = 3) },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = {},
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add spool") },
                )
            },
        ) { inner ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
            ) {
                PrimaryTabRow(selectedTabIndex = 0) {
                    Tab(selected = true, onClick = {}, text = { Text("Spools") })
                    Tab(selected = false, onClick = {}, text = { Text("Presets") })
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        SearchField(query = "", onQueryChange = {}, placeholder = "Search spools, brands, materials")
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val mats = listOf("All", "PLA", "PETG", "ASA", "TPU")
                            items(mats.size) { i ->
                                FilterChip(selected = i == 0, onClick = {}, label = { Text(mats[i]) })
                            }
                        }
                    }
                    items(spools) { spool ->
                        SpoolCard(
                            spool = spool,
                            assignments = assignments[spool.id].orEmpty(),
                            printerNameById = printerNames,
                            canEdit = true,
                            busy = false,
                            onEdit = {},
                            onAssign = {},
                            onUnassign = {},
                            onDelete = {},
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Statistics", widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = PHONE_BG)
@Composable
fun StatsPreview() {
    PreviewTheme {
        val dailyCounts = listOf(
            2, 1, 3, 0, 4, 2, 1, 0, 3, 5,
            2, 1, 2, 0, 4, 3, 6, 2, 1, 3,
            0, 2, 4, 5, 3, 2, 1, 4, 6, 3,
        )
        val materials = listOf("PLA", "PLA", "PETG", "PLA", "PETG", "ASA", "PLA", "TPU")
        val slim = buildList {
            var idx = 0
            for (offset in 0 until 30) {
                val month = if (offset < 14) 11 else 12
                val day = if (offset < 14) 17 + offset else offset - 13
                val dateStr = String.format(java.util.Locale.US, "2026-%02d-%02dT14:00:00Z", month, day)
                repeat(dailyCounts[offset]) {
                    val mat = materials[idx % materials.size]
                    val printerId = (idx % 3) + 1
                    val grams = when (mat) {
                        "PLA" -> 95.0
                        "PETG" -> 115.0
                        "ASA" -> 82.0
                        else -> 48.0
                    }
                    add(
                        ArchiveSlim(
                            status = if (idx == 19 || idx == 41 || idx == 58) "failed" else "completed",
                            createdAt = dateStr,
                            printerId = printerId,
                            printName = "Part ${idx + 1}",
                            printTimeSeconds = 7200,
                            actualTimeSeconds = 7080,
                            filamentUsedGrams = grams,
                            filamentType = mat,
                        ),
                    )
                    idx++
                }
            }
        }
        val snapshot = StatsSnapshot(
            serverStats = ServerStats(
                archiveStats = ArchiveStats(
                    totalPrints = 84,
                    successfulPrints = 79,
                    failedPrints = 3,
                    cancelledPrints = 2,
                    totalPrintTimeHours = 196.4,
                    totalFilamentGrams = 6_420.0,
                    printsByFilamentType = mapOf("PLA" to 46, "PETG" to 27, "ASA" to 8, "TPU" to 3),
                    printsByPrinter = mapOf("1" to 48, "2" to 24, "3" to 12),
                    printerNames = mapOf("1" to "Studio X1C", "2" to "Bench A1 Mini", "3" to "Voron 2.4 350"),
                    averageTimeAccuracy = 97.4,
                    totalEnergyKwh = 28.6,
                ),
                failureAnalysis = FailureAnalysis(
                    periodDays = 30,
                    totalPrints = 84,
                    failedPrints = 3,
                    failureRate = 3.6,
                    failuresByReason = mapOf("Bed adhesion" to 2, "Filament tangle" to 1),
                ),
            ),
            slim = slim,
            printerNames = mapOf(1 to "Studio X1C", 2 to "Bench A1 Mini", 3 to "Voron 2.4 350"),
            archiveStatsUnavailable = false,
            failureAnalysisUnavailable = false,
        )
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {}) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = { Text("Statistics") },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                    },
                )
            },
        ) { inner ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatsRange.entries.forEach { range ->
                        FilterChip(
                            selected = range == StatsRange.DAYS_30,
                            onClick = {},
                            label = { Text(range.label) },
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                StatsContent(range = StatsRange.DAYS_30, snapshot = snapshot)
            }
        }
    }
}

package tech.printbuddy.mobile.wear.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import tech.printbuddy.mobile.wear.data.PrinterStatus
import tech.printbuddy.mobile.wear.data.WatchThemeConfig
import tech.printbuddy.mobile.wear.data.WearState
import tech.printbuddy.mobile.wear.ui.PrintProgressBlock
import tech.printbuddy.mobile.wear.ui.PrintbuddyWearTheme
import tech.printbuddy.mobile.wear.ui.WearListScreen
import tech.printbuddy.mobile.wear.ui.WearSectionHeader
import tech.printbuddy.mobile.wear.ui.WearStatusPill
import tech.printbuddy.mobile.wear.ui.colorIn

@Preview(device = "id:wearos_large_round", showSystemUi = true, showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun WearFleetPreview() {
    PrintbuddyWearTheme(config = WatchThemeConfig()) {
        val scheme = MaterialTheme.colorScheme
        val state = rememberTransformingLazyColumnState()
        AppScaffold {
            WearListScreen(
                state = state,
                edgeButton = {
                    EdgeButton(onClick = {}, buttonSize = EdgeButtonSize.Small) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                    }
                },
            ) { spec ->
                item { WearSectionHeader(title = "Printers", spec = spec) }
                val rows = listOf(
                    Triple("Studio X1C", "68% · 1h 24m", WearState.PRINTING),
                    Triple("Bench A1 Mini", "Finished", WearState.FINISHED),
                    Triple("Voron 2.4", "Ready", WearState.IDLE),
                )
                rows.forEach { (name, sub, wearState) ->
                    val dot = wearState.colorIn(scheme)
                    item {
                        FilledTonalButton(
                            onClick = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(dot),
                                )
                            },
                            label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            secondaryLabel = { Text(sub, color = dot, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                item { Spacer(Modifier.height(4.dp)) }
                item {
                    OutlinedButton(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null) },
                        label = { Text("Queue · 3", maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Preview(device = "id:wearos_large_round", showSystemUi = true, showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun WearPrintingPreview() {
    PrintbuddyWearTheme(config = WatchThemeConfig()) {
        val state = rememberTransformingLazyColumnState()
        val status = PrinterStatus(
            id = 1,
            name = "Studio X1C",
            connected = true,
            state = "RUNNING",
            currentPrint = "Gridfinity 4x2 Deep Bin",
            progress = 68.0,
            remainingTime = 84,
            layerNum = 142,
            totalLayers = 210,
        )
        AppScaffold {
            WearListScreen(state = state) { spec ->
                item { WearSectionHeader(title = "Studio X1C", spec = spec) }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        contentAlignment = Alignment.Center,
                    ) {
                        WearStatusPill(state = WearState.PRINTING)
                    }
                }
                item {
                    PrintProgressBlock(
                        status = status,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .transformedHeight(this, spec),
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .transformedHeight(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    ) {
                        FilledIconButton(
                            onClick = {},
                            colors = IconButtonDefaults.filledIconButtonColors(),
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                        }
                        FilledIconButton(
                            onClick = {},
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop")
                        }
                    }
                }
                item {
                    FilledTonalButton(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Videocam, contentDescription = null) },
                        label = { Text("Camera", maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Preview(device = "id:wearos_large_round", showSystemUi = true, showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun WearIdlePreview() {
    PrintbuddyWearTheme(config = WatchThemeConfig()) {
        val state = rememberTransformingLazyColumnState()
        AppScaffold {
            WearListScreen(state = state) { spec ->
                item { WearSectionHeader(title = "Voron 2.4", spec = spec) }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        contentAlignment = Alignment.Center,
                    ) {
                        WearStatusPill(state = WearState.IDLE)
                    }
                }
                item {
                    FilledTonalButton(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                        label = { Text("Start next", maxLines = 1) },
                    )
                }
                item {
                    OutlinedButton(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Videocam, contentDescription = null) },
                        label = { Text("Camera", maxLines = 1) },
                    )
                }
                item {
                    OutlinedButton(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null) },
                        label = { Text("Queue · 3", maxLines = 1) },
                    )
                }
                item {
                    OutlinedButton(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        label = { Text("Settings", maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Preview(device = "id:wearos_large_round", showSystemUi = true, showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun WearQueuePreview() {
    PrintbuddyWearTheme(config = WatchThemeConfig()) {
        val state = rememberTransformingLazyColumnState()
        val scheme = MaterialTheme.colorScheme
        AppScaffold {
            WearListScreen(state = state) { spec ->
                item { WearSectionHeader(title = "Queue", spec = spec) }
                val jobs = listOf(
                    Triple("Gridfinity Deep Bin", "Printing · X1C", WearState.PRINTING),
                    Triple("Rugged Box (5x4)", "#1 · X1C · 2h 50m", WearState.IDLE),
                    Triple("Skadis Driver Rack", "#2 · Any X1C", WearState.IDLE),
                )
                jobs.forEach { (title, sub, wearState) ->
                    item {
                        FilledTonalButton(
                            onClick = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(wearState.colorIn(scheme)),
                                )
                            },
                            label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            secondaryLabel = { Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        }
    }
}

package tech.printbuddy.mobile.phone.ui.printers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tech.printbuddy.mobile.phone.data.model.FirmwareUpdateInfo
import tech.printbuddy.mobile.phone.data.model.LocationHaSensorReading
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorReading
import tech.printbuddy.mobile.phone.data.net.ApiException

internal const val HA_POLL_INTERVAL_MS: Long = 15_000L

internal fun ApiException.isIntegrationUnsupported(): Boolean =
    isRouteAbsent || statusCode == 501

/** Tracks per-select write generations so delayed HA select polls cannot overwrite newer writes. */
internal class HaSelectWriteTracker {
    private var epoch: Long = 0L
    private val writeGenById = HashMap<Int, Long>()

    @Synchronized
    fun currentEpoch(): Long = epoch

    @Synchronized
    fun recordWrite(selectId: Int) {
        epoch += 1L
        writeGenById[selectId] = epoch
    }

    @Synchronized
    fun staleIdsSince(pollStartedEpoch: Long): Set<Int> {
        if (epoch <= pollStartedEpoch || writeGenById.isEmpty()) return emptySet()
        return writeGenById.entries
            .asSequence()
            .filter { it.value > pollStartedEpoch }
            .map { it.key }
            .toSet()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HaSensorChipsRow(
    readings: List<PrinterHaSensorReading>,
    modifier: Modifier = Modifier,
) {
    if (readings.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (reading in readings) {
            HaSensorChip(
                label = "${reading.name}: ${reading.displayValue}",
                reachable = reading.reachable,
                alerting = reading.alerting,
                blockPrint = reading.blockPrint,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocationHaSensorChipsRow(
    readings: List<LocationHaSensorReading>,
    locationName: String?,
    modifier: Modifier = Modifier,
) {
    if (readings.isEmpty()) return
    val cleanLocation = locationName?.trim()?.takeIf { it.isNotEmpty() }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (cleanLocation != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = cleanLocation,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (reading in readings) {
                HaSensorChip(
                    label = "${reading.name}: ${reading.displayValue}",
                    reachable = reading.reachable,
                    alerting = reading.alerting,
                    blockPrint = false,
                )
            }
        }
    }
}

@Composable
private fun HaSensorChip(
    label: String,
    reachable: Boolean,
    alerting: Boolean,
    blockPrint: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = when {
        !reachable -> colors.surfaceContainerHighest
        alerting -> colors.errorContainer
        blockPrint -> StatusAmber.copy(alpha = 0.16f)
        else -> colors.surfaceContainer
    }
    val borderColor = when {
        !reachable -> colors.outlineVariant
        alerting -> colors.error.copy(alpha = 0.6f)
        blockPrint -> StatusAmber.copy(alpha = 0.5f)
        else -> colors.outlineVariant
    }
    val contentColor = when {
        !reachable -> colors.onSurfaceVariant
        alerting -> colors.onErrorContainer
        else -> colors.onSurface
    }
    val icon: ImageVector? = when {
        !reachable -> null
        alerting && blockPrint -> Icons.Rounded.Block
        alerting -> Icons.Rounded.WarningAmber
        blockPrint -> Icons.Rounded.Block
        else -> null
    }
    val iconTint = when {
        alerting -> colors.error
        blockPrint -> StatusAmber
        else -> contentColor
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (alerting) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HaSelectChipsRow(
    selects: List<PrinterHaSelectState>,
    pendingIds: Set<Int>,
    canControl: Boolean,
    onSelectOption: (PrinterHaSelectState, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selects.isEmpty()) return
    var openMenuId by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(selects, pendingIds, canControl) {
        val currentOpen = openMenuId ?: return@LaunchedEffect
        val item = selects.firstOrNull { it.id == currentOpen }
        if (item == null ||
            !canControl ||
            !item.reachable ||
            item.options.isEmpty() ||
            item.id in pendingIds
        ) {
            openMenuId = null
        }
    }

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (item in selects) {
            val isPending = item.id in pendingIds
            val enabled = canControl && item.reachable && item.options.isNotEmpty() && !isPending
            val valueLabel = when {
                !item.reachable -> "Unavailable"
                item.activeOption != null -> item.activeOption
                item.state != null -> item.state
                else -> null
            }
            val chipLabel = if (valueLabel != null) "${item.name}: $valueLabel" else item.name
            val expanded = openMenuId == item.id && enabled

            Box {
                FilterChip(
                    selected = item.activeOption != null,
                    enabled = enabled,
                    onClick = { openMenuId = item.id },
                    leadingIcon = {
                        if (isPending) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                    label = {
                        Text(
                            text = chipLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                    },
                    trailingIcon = if (canControl && item.reachable && item.options.isNotEmpty()) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { openMenuId = null },
                ) {
                    // Preserve exact option ordering and casing for HA's case-sensitive select_option.
                    for (option in item.options) {
                        val isSelected = item.activeOption == option
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                openMenuId = null
                                onSelectOption(item, option)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FirmwareUpdateBadge(
    info: FirmwareUpdateInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!info.updateAvailable) return
    val version = info.latestVersion?.trim()?.takeIf { it.isNotEmpty() }
    val label = if (version != null) "FW $version" else "Update"
    val colors = MaterialTheme.colorScheme

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = colors.tertiaryContainer,
        border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudDownload,
                contentDescription = null,
                tint = colors.onTertiaryContainer,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onTertiaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal enum class BannerTone { INFO, WARNING, ERROR }

@Composable
internal fun SheetInlineBanner(
    message: String,
    tone: BannerTone = BannerTone.INFO,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (bg, border, fg, icon) = when (tone) {
        BannerTone.INFO -> BannerStyle(
            bg = colors.secondaryContainer.copy(alpha = 0.7f),
            border = colors.secondary.copy(alpha = 0.4f),
            fg = colors.onSecondaryContainer,
            icon = Icons.Rounded.Info,
        )
        BannerTone.WARNING -> BannerStyle(
            bg = StatusAmber.copy(alpha = 0.16f),
            border = StatusAmber.copy(alpha = 0.5f),
            fg = colors.onSurface,
            icon = Icons.Rounded.WarningAmber,
        )
        BannerTone.ERROR -> BannerStyle(
            bg = colors.errorContainer,
            border = colors.error.copy(alpha = 0.5f),
            fg = colors.onErrorContainer,
            icon = Icons.Rounded.ErrorOutline,
        )
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (tone == BannerTone.WARNING) StatusAmber else fg,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private data class BannerStyle(
    val bg: androidx.compose.ui.graphics.Color,
    val border: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val icon: ImageVector,
)

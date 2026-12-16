package tech.printbuddy.mobile.phone.ui.extras

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveStats
import tech.printbuddy.mobile.phone.data.model.FailureAnalysis
import tech.printbuddy.mobile.phone.data.model.ServerStats
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.repo.ArchiveSlim
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.MetricTile
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val MAX_SLIM_FOR_CHARTS = 2_000
private const val ALL_TIME_FAILURE_ANCHOR = "2000-01-01"
private const val MAX_BREAKDOWN_ROWS = 6
private const val MAX_FAILURE_REASONS = 8

internal enum class StatsRange(val label: String, val days: Int?) {
    DAYS_7("7d", 7),
    DAYS_30("30d", 30),
    DAYS_90("90d", 90),
    ALL("All", null),
}

private data class StatsDateWindow(
    val dateFrom: String?,
    val dateTo: String?,
    val todayIso: String,
)

internal data class StatsSnapshot(
    val serverStats: ServerStats,
    val slim: List<ArchiveSlim>,
    val printerNames: Map<Int, String>,
    val archiveStatsUnavailable: Boolean,
    val failureAnalysisUnavailable: Boolean,
)

private data class BarDatum(
    val label: String,
    val value: Double,
    val formattedValue: String,
    val sharePercent: Double,
)

private data class ActivityBucket(
    val label: String,
    val count: Int,
)

private data class ActivitySeries(
    val title: String,
    val buckets: List<ActivityBucket>,
    val maxCount: Int,
)

@Composable
fun StatsScreen(
    session: Session,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedRange by remember { mutableStateOf(StatsRange.DAYS_30) }
    var snapshot by remember { mutableStateOf<StatsSnapshot?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeRequestId by remember { mutableIntStateOf(0) }

    suspend fun loadStats(range: StatsRange, refreshing: Boolean, reset: Boolean) {
        val reqId = ++activeRequestId
        if (reset) {
            snapshot = null
            isLoading = true
            isRefreshing = false
        } else if (refreshing) {
            isRefreshing = true
        } else if (snapshot == null) {
            isLoading = true
        }
        errorMessage = null

        var snackbarError: String? = null
        try {
            val window = resolveDateWindow(range)
            val loaded = fetchStatsSnapshot(session, range, window)
            if (reqId != activeRequestId) return
            snapshot = loaded
            errorMessage = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (reqId != activeRequestId) return
            val message = extrasErrorMessage(e, "Failed to load statistics.")
            if (snapshot != null) {
                snackbarError = message
            } else {
                errorMessage = message
            }
        } finally {
            if (reqId == activeRequestId) {
                isLoading = false
                isRefreshing = false
            }
        }
        snackbarError?.let { snackbarHostState.showSnackbar(it) }
    }

    LaunchedEffect(session, selectedRange) {
        loadStats(range = selectedRange, refreshing = false, reset = true)
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Statistics",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                loadStats(
                                    range = selectedRange,
                                    refreshing = true,
                                    reset = false,
                                )
                            }
                        },
                        enabled = !isLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (range in StatsRange.entries) {
                    FilterChip(
                        selected = selectedRange == range,
                        onClick = {
                            if (selectedRange != range) {
                                selectedRange = range
                            }
                        },
                        label = { Text(text = range.label) },
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        loadStats(
                            range = selectedRange,
                            refreshing = true,
                            reset = false,
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val current = snapshot
                val err = errorMessage
                when {
                    isLoading && current == null -> {
                        LoadingState(message = "Loading statistics...")
                    }
                    err != null && current == null -> {
                        PullRefreshPlaceholder {
                            ErrorState(
                                message = err,
                                onRetry = {
                                    scope.launch {
                                        loadStats(
                                            range = selectedRange,
                                            refreshing = false,
                                            reset = true,
                                        )
                                    }
                                },
                                modifier = it,
                            )
                        }
                    }
                    current == null ||
                        (current.archiveStatsUnavailable &&
                            current.slim.isEmpty() &&
                            current.serverStats.failureAnalysis == null) -> {
                        PullRefreshPlaceholder {
                            EmptyState(
                                icon = Icons.Rounded.BarChart,
                                title = "Statistics unavailable",
                                subtitle = "This server does not expose print statistics for your account.",
                                modifier = it,
                            )
                        }
                    }
                    else -> {
                        val stats = current.serverStats.archiveStats
                        val failures = current.serverStats.failureAnalysis
                        if (stats.isEmpty && current.slim.isEmpty() && (failures == null || failures.isEmpty)) {
                            PullRefreshPlaceholder {
                                EmptyState(
                                    icon = Icons.Rounded.BarChart,
                                    title = "No print statistics yet",
                                    subtitle = "Prints recorded in this range will appear here.",
                                    modifier = it,
                                )
                            }
                        } else {
                            StatsContent(
                                range = selectedRange,
                                snapshot = current,
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun fetchStatsSnapshot(
    session: Session,
    range: StatsRange,
    window: StatsDateWindow,
): StatsSnapshot = coroutineScope {
    val slimDef = async {
        try {
            session.extras.getArchiveSlim(
                dateFrom = window.dateFrom,
                dateTo = window.dateTo,
                maxItems = MAX_SLIM_FOR_CHARTS,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val printersDef = async {
        try {
            session.printers.list().associate { it.id to it.name }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    var archiveStatsUnavailable = false
    var failureUnavailable = false
    val serverStats: ServerStats = if (range.days != null) {
        val combined = try {
            session.extras.getServerStats(
                days = range.days,
                dateFrom = window.dateFrom,
                dateTo = window.dateTo,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isRouteAbsent || e.isForbidden) {
                archiveStatsUnavailable = true
                null
            } else {
                throw e
            }
        }
        if (combined != null) {
            failureUnavailable = combined.failureAnalysis == null
            combined
        } else {
            val fallbackFailures = fetchOptionalFailureAnalysis(
                session = session,
                days = range.days,
                dateFrom = window.dateFrom,
                dateTo = window.dateTo,
            )
            failureUnavailable = fallbackFailures == null
            ServerStats(archiveStats = ArchiveStats(), failureAnalysis = fallbackFailures)
        }
    } else {
        val archiveDef = async {
            try {
                session.extras.getArchiveStats()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent || e.isForbidden) null else throw e
            }
        }
        // Without explicit bounds the failure endpoint defaults to 30 days.
        val failureDef = async {
            fetchOptionalFailureAnalysis(
                session = session,
                days = null,
                dateFrom = ALL_TIME_FAILURE_ANCHOR,
                dateTo = window.todayIso,
            )
        }
        val archiveStats = archiveDef.await()
        val failureStats = failureDef.await()
        archiveStatsUnavailable = archiveStats == null
        failureUnavailable = failureStats == null
        ServerStats(
            archiveStats = archiveStats ?: ArchiveStats(),
            failureAnalysis = failureStats,
        )
    }

    val slim = slimDef.await()
    val printerNames = printersDef.await()
    val resolvedArchive = if (archiveStatsUnavailable && slim.isNotEmpty()) {
        summarizeSlim(slim)
    } else {
        serverStats.archiveStats
    }
    StatsSnapshot(
        serverStats = serverStats.copy(archiveStats = resolvedArchive),
        slim = slim,
        printerNames = printerNames,
        archiveStatsUnavailable = archiveStatsUnavailable,
        failureAnalysisUnavailable = failureUnavailable,
    )
}

private suspend fun fetchOptionalFailureAnalysis(
    session: Session,
    days: Int?,
    dateFrom: String?,
    dateTo: String?,
): FailureAnalysis? = try {
    session.extras.getFailureAnalysis(
        days = days,
        dateFrom = dateFrom,
        dateTo = dateTo,
    )
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    if (e.isUnauthorized) throw e
    null
} catch (_: Exception) {
    null
}

@Composable
internal fun StatsContent(
    range: StatsRange,
    snapshot: StatsSnapshot,
) {
    val stats = snapshot.serverStats.archiveStats
    val failures = snapshot.serverStats.failureAnalysis
    val colorScheme = MaterialTheme.colorScheme
    val palette = remember(colorScheme) { chartPalette(colorScheme) }

    val materialBreakdown = remember(stats, snapshot.slim) {
        buildMaterialBreakdown(stats, snapshot.slim)
    }
    val printerBreakdown = remember(stats, snapshot.slim, snapshot.printerNames) {
        buildPrinterBreakdown(stats, snapshot.slim, snapshot.printerNames)
    }
    val activitySeries = remember(range, snapshot.slim) {
        buildActivitySeries(range, snapshot.slim)
    }

    val decided = stats.successfulPrints + stats.failedPrints
    val hasAccuracy = stats.averageTimeAccuracy.isFinite() && stats.averageTimeAccuracy > 0.0
    val hasEnergy = stats.totalEnergyKwh.isFinite() && stats.totalEnergyKwh > 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "kpi_row_1") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    label = "Total prints",
                    value = stats.totalPrints.toString(),
                    icon = Icons.Rounded.Print,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "Success rate",
                    value = if (decided > 0) formatPercent(stats.successRate) else "—",
                    icon = Icons.Rounded.CheckCircleOutline,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "kpi_row_2") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    label = "Print time",
                    value = formatPrintHours(stats.totalPrintTimeHours),
                    icon = Icons.Rounded.Schedule,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "Filament",
                    value = formatFilamentGrams(stats.totalFilamentGrams),
                    icon = Icons.Rounded.Layers,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "kpi_row_3") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    label = "Failed prints",
                    value = stats.failedPrints.toString(),
                    icon = Icons.Rounded.ErrorOutline,
                    modifier = Modifier.weight(1f),
                )
                if (hasAccuracy) {
                    MetricTile(
                        label = "Time accuracy",
                        value = formatPercent(stats.averageTimeAccuracy),
                        icon = Icons.Rounded.Speed,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    MetricTile(
                        label = "Stopped",
                        value = stats.cancelledPrints.toString(),
                        icon = Icons.Rounded.Cancel,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        val showStoppedRow4 = hasAccuracy && stats.cancelledPrints > 0
        if (showStoppedRow4 || hasEnergy) {
            item(key = "kpi_row_4") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (showStoppedRow4) {
                        MetricTile(
                            label = "Stopped",
                            value = stats.cancelledPrints.toString(),
                            icon = Icons.Rounded.Cancel,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (hasEnergy) {
                        MetricTile(
                            label = "Energy",
                            value = String.format(Locale.US, "%.1f kWh", stats.totalEnergyKwh),
                            icon = Icons.Rounded.BarChart,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (showStoppedRow4 != hasEnergy) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (stats.successfulPrints + stats.failedPrints + stats.cancelledPrints > 0) {
            item(key = "status_breakdown") {
                StatusBreakdownCard(
                    completed = stats.successfulPrints,
                    failed = stats.failedPrints,
                    stopped = stats.cancelledPrints,
                )
            }
        }

        if (activitySeries != null && activitySeries.maxCount > 0) {
            item(key = "activity_chart") {
                ActivityBarChartCard(
                    series = activitySeries,
                    truncated = snapshot.slim.size >= MAX_SLIM_FOR_CHARTS,
                )
            }
        }

        if (materialBreakdown.isNotEmpty()) {
            item(key = "material_breakdown") {
                HorizontalBarChartCard(
                    title = "Filament breakdown",
                    items = materialBreakdown,
                    colors = palette,
                )
            }
        }

        if (printerBreakdown.isNotEmpty()) {
            item(key = "printer_breakdown") {
                HorizontalBarChartCard(
                    title = "Prints by printer",
                    items = printerBreakdown,
                    colors = palette.drop(1) + palette.first(),
                )
            }
        }

        if (failures != null && (failures.failedPrints > 0 || failures.failuresByReason.isNotEmpty())) {
            item(key = "failure_analysis") {
                FailureAnalysisCard(analysis = failures)
            }
        } else if (snapshot.failureAnalysisUnavailable && stats.failedPrints > 0) {
            item(key = "failure_unavailable") {
                Text(
                    text = "Detailed failure analysis is unavailable on this server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusBreakdownCard(
    completed: Int,
    failed: Int,
    stopped: Int,
) {
    val colorScheme = MaterialTheme.colorScheme
    val segments = listOf(
        Triple("Completed", completed.coerceAtLeast(0), colorScheme.primary),
        Triple("Failed", failed.coerceAtLeast(0), colorScheme.error),
        Triple("Stopped", stopped.coerceAtLeast(0), colorScheme.outline),
    )
    val total = segments.sumOf { it.second }.coerceAtLeast(1)
    val nonZero = segments.filter { it.second > 0 }

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Status breakdown",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
                if (size.width <= 0f || size.height <= 0f || nonZero.isEmpty()) return@Canvas
                val gap = if (nonZero.size > 1) 2.dp.toPx() else 0f
                val totalGap = gap * (nonZero.size - 1)
                val usableWidth = (size.width - totalGap).coerceAtLeast(1f)
                var cursor = 0f
                nonZero.forEachIndexed { index, (_, count, color) ->
                    val segWidth = if (index == nonZero.lastIndex) {
                        (size.width - cursor).coerceAtLeast(0f)
                    } else {
                        usableWidth * (count.toFloat() / total.toFloat())
                    }
                    if (segWidth > 0f) {
                        drawRect(
                            color = color,
                            topLeft = Offset(cursor, 0f),
                            size = Size(segWidth, size.height),
                        )
                    }
                    cursor += segWidth + gap
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for ((label, count, color) in segments) {
                    val pct = (count.toDouble() / total.toDouble()) * 100.0
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(color),
                        )
                        Column {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$count (${formatPercent(pct)})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HorizontalBarChartCard(
    title: String,
    items: List<BarDatum>,
    colors: List<Color>,
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxVal = items.maxOfOrNull { it.value }?.takeIf { it > 0.0 } ?: 1.0
    val trackColor = colorScheme.surfaceContainerHighest

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
            )
            items.forEachIndexed { index, datum ->
                val barColor = colors[index % colors.size]
                val fraction = (datum.value / maxVal).toFloat().coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = datum.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${datum.formattedValue} · ${formatPercent(datum.sharePercent)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp),
                    ) {
                        if (size.width <= 0f || size.height <= 0f) return@Canvas
                        val radius = size.height / 2f
                        drawRoundRect(
                            color = trackColor,
                            size = size,
                            cornerRadius = CornerRadius(radius, radius),
                        )
                        if (fraction > 0f) {
                            val minWidth = size.height.coerceAtMost(size.width)
                            val fillWidth = (size.width * fraction).coerceIn(minWidth, size.width)
                            drawRoundRect(
                                color = barColor,
                                size = Size(fillWidth, size.height),
                                cornerRadius = CornerRadius(radius, radius),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityBarChartCard(
    series: ActivitySeries,
    truncated: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    val barColor = colorScheme.primary
    val guideColor = colorScheme.outlineVariant.copy(alpha = 0.6f)
    val buckets = series.buckets
    val maxCount = series.maxCount.coerceAtLeast(1)

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Peak $maxCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
            ) {
                if (size.width <= 0f || size.height <= 0f || buckets.isEmpty()) return@Canvas
                val baselineY = size.height - 1.dp.toPx()
                val midY = baselineY / 2f
                drawLine(
                    color = guideColor,
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = guideColor,
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 1.dp.toPx(),
                )

                val count = buckets.size
                val slotWidth = size.width / count.toFloat()
                val gap = (slotWidth * 0.28f).coerceIn(1.dp.toPx(), 6.dp.toPx())
                val barWidth = (slotWidth - gap).coerceAtLeast(2.dp.toPx())
                val corner = (barWidth / 3f).coerceAtMost(4.dp.toPx())
                val maxBarHeight = (baselineY - 4.dp.toPx()).coerceAtLeast(4.dp.toPx())

                buckets.forEachIndexed { index, bucket ->
                    if (bucket.count <= 0) return@forEachIndexed
                    val ratio = (bucket.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
                    val height = (maxBarHeight * ratio).coerceAtLeast(3.dp.toPx())
                    val left = index * slotWidth + (slotWidth - barWidth) / 2f
                    val top = baselineY - height
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(corner, corner),
                    )
                }
            }
            if (buckets.isNotEmpty()) {
                val firstLabel = buckets.first().label
                val midLabel = if (buckets.size >= 3) buckets[buckets.size / 2].label else ""
                val lastLabel = if (buckets.size >= 2) buckets.last().label else ""
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = firstLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (midLabel.isNotEmpty()) {
                        Text(
                            text = midLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (lastLabel.isNotEmpty()) {
                        Text(
                            text = lastLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (truncated) {
                Text(
                    text = "Chart reflects the latest $MAX_SLIM_FOR_CHARTS prints in range.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FailureAnalysisCard(analysis: FailureAnalysis) {
    val colorScheme = MaterialTheme.colorScheme
    val reasons = remember(analysis.failuresByReason) {
        analysis.failuresByReason.entries
            .filter { it.value > 0 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(MAX_FAILURE_REASONS)
    }
    val reasonTotal = reasons.sumOf { it.value }
    val denominator = analysis.failedPrints.coerceAtLeast(reasonTotal).coerceAtLeast(1)
    val maxReason = reasons.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
    val rate = analysis.failureRate.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0
    val rateColor = when {
        rate > 15.0 -> colorScheme.error
        rate > 5.0 -> colorScheme.tertiary
        else -> colorScheme.primary
    }
    val trackColor = colorScheme.surfaceContainerHighest

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Failure analysis",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    label = "${formatPercent(rate)} failed",
                    color = rateColor,
                )
            }
            if (reasons.isEmpty()) {
                Text(
                    text = "No specific failure reasons recorded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            } else {
                reasons.forEachIndexed { index, (reason, count) ->
                    if (index > 0) HorizontalDivider()
                    val share = (count.toDouble() / denominator.toDouble()) * 100.0
                    val fraction = (count.toFloat() / maxReason.toFloat()).coerceIn(0f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = reason.trim().ifEmpty { "Unspecified" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "$count (${formatPercent(share)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                        ) {
                            if (size.width <= 0f || size.height <= 0f) return@Canvas
                            val radius = size.height / 2f
                            drawRoundRect(
                                color = trackColor,
                                size = size,
                                cornerRadius = CornerRadius(radius, radius),
                            )
                            val fillWidth = (size.width * fraction)
                                .coerceIn(size.height.coerceAtMost(size.width), size.width)
                            drawRoundRect(
                                color = colorScheme.error,
                                size = Size(fillWidth, size.height),
                                cornerRadius = CornerRadius(radius, radius),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun chartPalette(colorScheme: ColorScheme): List<Color> = listOf(
    colorScheme.primary,
    colorScheme.tertiary,
    colorScheme.secondary,
    lerp(colorScheme.primary, colorScheme.tertiary, 0.5f),
    lerp(colorScheme.secondary, colorScheme.primary, 0.5f),
    colorScheme.error,
    colorScheme.outline,
)

private fun resolveDateWindow(range: StatsRange): StatsDateWindow {
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayIso = formatIsoCalendarDate(today)
    val days = range.days ?: return StatsDateWindow(
        dateFrom = null,
        dateTo = null,
        todayIso = todayIso,
    )
    val start = (today.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, -(days - 1))
    }
    return StatsDateWindow(
        dateFrom = formatIsoCalendarDate(start),
        dateTo = todayIso,
        todayIso = todayIso,
    )
}

private fun summarizeSlim(items: List<ArchiveSlim>): ArchiveStats {
    var ok = 0
    var failed = 0
    var cancelled = 0
    var seconds = 0L
    var grams = 0.0
    val byFilament = LinkedHashMap<String, Int>()
    val byPrinter = LinkedHashMap<String, Int>()
    for (item in items) {
        when (item.status.trim().lowercase(Locale.US)) {
            "completed", "archived", "success" -> ok += 1
            "failed", "error" -> failed += 1
            "cancelled", "canceled", "aborted", "stopped" -> cancelled += 1
        }
        val dur = item.actualTimeSeconds ?: item.printTimeSeconds ?: 0
        if (dur > 0) seconds += dur.toLong()
        val used = item.filamentUsedGrams
        if (used != null && used.isFinite() && used > 0.0) grams += used
        val mat = item.filamentType?.trim()?.takeIf { it.isNotEmpty() }
        if (mat != null) byFilament[mat] = (byFilament[mat] ?: 0) + 1
        val pid = item.printerId?.toString()
        if (pid != null) byPrinter[pid] = (byPrinter[pid] ?: 0) + 1
    }
    return ArchiveStats(
        totalPrints = items.size,
        successfulPrints = ok,
        failedPrints = failed,
        cancelledPrints = cancelled,
        totalPrintTimeHours = seconds.toDouble() / 3600.0,
        totalFilamentGrams = grams,
        printsByFilamentType = byFilament,
        printsByPrinter = byPrinter,
    )
}

private fun buildMaterialBreakdown(
    stats: ArchiveStats,
    slim: List<ArchiveSlim>,
): List<BarDatum> {
    val gramsByMaterial = LinkedHashMap<String, Double>()
    var totalGrams = 0.0
    for (item in slim) {
        val grams = item.filamentUsedGrams?.takeIf { it.isFinite() && it > 0.0 } ?: continue
        val label = item.filamentType?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown"
        gramsByMaterial[label] = (gramsByMaterial[label] ?: 0.0) + grams
        totalGrams += grams
    }
    if (totalGrams > 0.0) {
        val sorted = gramsByMaterial.entries.sortedByDescending { it.value }
        return capAndFormatBars(sorted, totalGrams) { formatFilamentGrams(it) }
    }
    val counts = stats.printsByFilamentType.entries
        .filter { it.value > 0 }
        .map { (it.key.trim().ifEmpty { "Unknown" }) to it.value.toDouble() }
        .sortedByDescending { it.second }
    val totalCount = counts.sumOf { it.second }
    if (totalCount <= 0.0) return emptyList()
    return capAndFormatPairs(counts, totalCount) { value ->
        val n = value.toInt()
        if (n == 1) "1 print" else "$n prints"
    }
}

private fun buildPrinterBreakdown(
    stats: ArchiveStats,
    slim: List<ArchiveSlim>,
    liveNames: Map<Int, String>,
): List<BarDatum> {
    val rawCounts: Map<String, Int> = if (stats.printsByPrinter.isNotEmpty()) {
        stats.printsByPrinter
    } else {
        buildMap {
            for (item in slim) {
                val pid = item.printerId?.toString() ?: continue
                put(pid, (get(pid) ?: 0) + 1)
            }
        }
    }
    if (rawCounts.isEmpty()) return emptyList()
    val merged = LinkedHashMap<String, Double>()
    for ((key, count) in rawCounts) {
        if (count <= 0) continue
        val id = key.trim().toIntOrNull()
        val label = (id?.let { liveNames[it] })
            ?: stats.printerNames[key]?.trim()?.takeIf { it.isNotEmpty() }
            ?: (if (id != null) "Printer #$id" else key.trim().ifEmpty { "Unknown" })
        merged[label] = (merged[label] ?: 0.0) + count.toDouble()
    }
    val sorted = merged.entries.sortedByDescending { it.value }
    val total = sorted.sumOf { it.value }
    if (total <= 0.0) return emptyList()
    return capAndFormatBars(sorted, total) { value ->
        val n = value.toInt()
        if (n == 1) "1 print" else "$n prints"
    }
}

private fun capAndFormatBars(
    sorted: List<Map.Entry<String, Double>>,
    total: Double,
    formatValue: (Double) -> String,
): List<BarDatum> = capAndFormatPairs(
    sorted = sorted.map { it.key to it.value },
    total = total,
    formatValue = formatValue,
)

private fun capAndFormatPairs(
    sorted: List<Pair<String, Double>>,
    total: Double,
    formatValue: (Double) -> String,
): List<BarDatum> {
    if (sorted.isEmpty() || total <= 0.0) return emptyList()
    val combined = if (sorted.size <= MAX_BREAKDOWN_ROWS) {
        sorted
    } else {
        val head = sorted.take(MAX_BREAKDOWN_ROWS - 1)
        val rest = sorted.drop(MAX_BREAKDOWN_ROWS - 1).sumOf { it.second }
        head + ("Other" to rest)
    }
    return combined.map { (label, value) ->
        BarDatum(
            label = label,
            value = value,
            formattedValue = formatValue(value),
            sharePercent = (value / total) * 100.0,
        )
    }
}

private fun buildActivitySeries(
    range: StatsRange,
    slim: List<ArchiveSlim>,
): ActivitySeries? {
    val timestamps = slim.mapNotNull {
        it.completedAtEpochMs ?: it.startedAtEpochMs ?: it.createdAtEpochMs
    }
    if (timestamps.isEmpty()) return null

    val dayFmt = SimpleDateFormat("MMM d", Locale.getDefault())
    val monthFmt = SimpleDateFormat("MMM yy", Locale.getDefault())

    return when (range) {
        StatsRange.DAYS_7, StatsRange.DAYS_30 -> {
            val days = range.days ?: 30
            val countsByDay = HashMap<String, Int>()
            val cal = Calendar.getInstance()
            for (ms in timestamps) {
                cal.timeInMillis = ms
                val key = formatIsoCalendarDate(cal)
                countsByDay[key] = (countsByDay[key] ?: 0) + 1
            }
            val cursor = startOfToday()
            cursor.add(Calendar.DAY_OF_YEAR, -(days - 1))
            val buckets = ArrayList<ActivityBucket>(days)
            var peak = 0
            repeat(days) {
                val key = formatIsoCalendarDate(cursor)
                val c = countsByDay[key] ?: 0
                if (c > peak) peak = c
                buckets.add(ActivityBucket(label = dayFmt.format(Date(cursor.timeInMillis)), count = c))
                cursor.add(Calendar.DAY_OF_YEAR, 1)
            }
            ActivitySeries(title = "Prints per day", buckets = buckets, maxCount = peak)
        }
        StatsRange.DAYS_90 -> {
            val countsByWeek = HashMap<String, Int>()
            for (ms in timestamps) {
                val key = formatIsoCalendarDate(startOfWeek(ms))
                countsByWeek[key] = (countsByWeek[key] ?: 0) + 1
            }
            val today = startOfToday()
            val endWeekKey = formatIsoCalendarDate(startOfWeek(today.timeInMillis))
            val startCal = (today.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -89)
            }
            val cursor = startOfWeek(startCal.timeInMillis)
            val buckets = ArrayList<ActivityBucket>()
            var peak = 0
            while (true) {
                val key = formatIsoCalendarDate(cursor)
                val c = countsByWeek[key] ?: 0
                if (c > peak) peak = c
                buckets.add(ActivityBucket(label = dayFmt.format(Date(cursor.timeInMillis)), count = c))
                if (key >= endWeekKey) break
                cursor.add(Calendar.DAY_OF_YEAR, 7)
            }
            ActivitySeries(title = "Prints per week", buckets = buckets, maxCount = peak)
        }
        StatsRange.ALL -> {
            val minMs = timestamps.min()
            val maxMs = timestamps.max()
            val spanDays = ((maxMs - minMs) / 86_400_000L).coerceAtLeast(0L)
            if (spanDays <= 31L) {
                val countsByDay = HashMap<String, Int>()
                val cal = Calendar.getInstance()
                for (ms in timestamps) {
                    cal.timeInMillis = ms
                    val key = formatIsoCalendarDate(cal)
                    countsByDay[key] = (countsByDay[key] ?: 0) + 1
                }
                val cursor = startOfDay(minMs)
                val endMs = startOfDay(maxMs).timeInMillis
                val buckets = ArrayList<ActivityBucket>()
                var peak = 0
                while (cursor.timeInMillis <= endMs) {
                    val key = formatIsoCalendarDate(cursor)
                    val c = countsByDay[key] ?: 0
                    if (c > peak) peak = c
                    buckets.add(ActivityBucket(label = dayFmt.format(Date(cursor.timeInMillis)), count = c))
                    cursor.add(Calendar.DAY_OF_YEAR, 1)
                }
                ActivitySeries(title = "Prints per day", buckets = buckets, maxCount = peak)
            } else if (spanDays <= 180L) {
                val countsByWeek = HashMap<String, Int>()
                for (ms in timestamps) {
                    val key = formatIsoCalendarDate(startOfWeek(ms))
                    countsByWeek[key] = (countsByWeek[key] ?: 0) + 1
                }
                val cursor = startOfWeek(minMs)
                val endWeekKey = formatIsoCalendarDate(startOfWeek(maxMs))
                val buckets = ArrayList<ActivityBucket>()
                var peak = 0
                while (true) {
                    val key = formatIsoCalendarDate(cursor)
                    val c = countsByWeek[key] ?: 0
                    if (c > peak) peak = c
                    buckets.add(ActivityBucket(label = dayFmt.format(Date(cursor.timeInMillis)), count = c))
                    if (key >= endWeekKey) break
                    cursor.add(Calendar.DAY_OF_YEAR, 7)
                }
                ActivitySeries(title = "Prints per week", buckets = buckets, maxCount = peak)
            } else {
                val countsByMonth = HashMap<String, Int>()
                val cal = Calendar.getInstance()
                for (ms in timestamps) {
                    cal.timeInMillis = ms
                    val key = String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
                    countsByMonth[key] = (countsByMonth[key] ?: 0) + 1
                }
                val endCal = startOfDay(maxMs).apply { set(Calendar.DAY_OF_MONTH, 1) }
                val startCal = startOfDay(minMs).apply { set(Calendar.DAY_OF_MONTH, 1) }
                // Cap at the latest 24 months so bars remain readable on narrow phones.
                val floorCal = (endCal.clone() as Calendar).apply { add(Calendar.MONTH, -23) }
                if (startCal.timeInMillis < floorCal.timeInMillis) {
                    startCal.timeInMillis = floorCal.timeInMillis
                }
                val buckets = ArrayList<ActivityBucket>()
                var peak = 0
                while (startCal.timeInMillis <= endCal.timeInMillis) {
                    val key = String.format(
                        Locale.US,
                        "%04d-%02d",
                        startCal.get(Calendar.YEAR),
                        startCal.get(Calendar.MONTH) + 1,
                    )
                    val c = countsByMonth[key] ?: 0
                    if (c > peak) peak = c
                    buckets.add(ActivityBucket(label = monthFmt.format(Date(startCal.timeInMillis)), count = c))
                    startCal.add(Calendar.MONTH, 1)
                }
                ActivitySeries(title = "Prints per month", buckets = buckets, maxCount = peak)
            }
        }
    }
}

private fun startOfToday(): Calendar = startOfDay(System.currentTimeMillis())

private fun startOfDay(epochMillis: Long): Calendar = Calendar.getInstance().apply {
    timeInMillis = epochMillis
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}

private fun startOfWeek(epochMillis: Long): Calendar = startOfDay(epochMillis).apply {
    firstDayOfWeek = Calendar.MONDAY
    val dow = get(Calendar.DAY_OF_WEEK)
    val offset = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
    add(Calendar.DAY_OF_YEAR, -offset)
}

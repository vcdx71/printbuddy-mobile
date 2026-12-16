package tech.printbuddy.mobile.phone.ui.gyroidvault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.GyroidVaultCategory
import tech.printbuddy.mobile.phone.data.model.GyroidVaultModel
import tech.printbuddy.mobile.phone.data.model.GyroidVaultRecentImport
import tech.printbuddy.mobile.phone.data.model.GyroidVaultStatus
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import java.util.Locale

private const val TAB_BROWSE = 0
private const val TAB_RECENT = 1
private const val PAGE_LIMIT = 24

private val FORMAT_OPTIONS = listOf("3mf", "stl", "gcode", "step", "obj")

private val SORT_OPTIONS = listOf(
    "updated" to "Updated",
    "created" to "Newest",
    "name" to "Name",
    "prints" to "Prints",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GyroidVaultScreen(
    session: Session,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenServerSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode
    val canImport = remember(currentUser, authMode) {
        authMode == AuthMode.NONE || (currentUser?.can(Permissions.LIBRARY_UPLOAD, authMode) ?: true)
    }

    var status by remember(session) { mutableStateOf<GyroidVaultStatus?>(null) }
    var statusLoading by remember(session) { mutableStateOf(true) }
    var statusError by remember(session) { mutableStateOf<String?>(null) }
    var statusNonce by remember(session) { mutableIntStateOf(0) }

    var selectedTab by remember(session) { mutableIntStateOf(TAB_BROWSE) }

    var searchQuery by remember(session) { mutableStateOf("") }
    var debouncedQuery by remember(session) { mutableStateOf("") }
    var categories by remember(session) { mutableStateOf<List<GyroidVaultCategory>>(emptyList()) }
    var selectedCategoryId by remember(session) { mutableStateOf<Int?>(null) }
    var selectedFormat by remember(session) { mutableStateOf<String?>(null) }
    var selectedSort by remember(session) { mutableStateOf("updated") }

    var models by remember(session) { mutableStateOf<List<GyroidVaultModel>>(emptyList()) }
    var totalItems by remember(session) { mutableIntStateOf(0) }
    var currentPage by remember(session) { mutableIntStateOf(1) }
    var totalPages by remember(session) { mutableIntStateOf(1) }
    var catalogLoaded by remember(session) { mutableStateOf(false) }
    var catalogLoading by remember(session) { mutableStateOf(false) }
    var catalogRefreshing by remember(session) { mutableStateOf(false) }
    var loadingMore by remember(session) { mutableStateOf(false) }
    var catalogError by remember(session) { mutableStateOf<String?>(null) }
    var browseNonce by remember(session) { mutableIntStateOf(0) }
    var importedModelIds by remember(session) { mutableStateOf<Set<Int>>(emptySet()) }

    var recentImports by remember(session) { mutableStateOf<List<GyroidVaultRecentImport>>(emptyList()) }
    var recentLoaded by remember(session) { mutableStateOf(false) }
    var recentLoading by remember(session) { mutableStateOf(false) }
    var recentRefreshing by remember(session) { mutableStateOf(false) }
    var recentError by remember(session) { mutableStateOf<String?>(null) }
    var recentNonce by remember(session) { mutableIntStateOf(0) }
    var folderNameById by remember(session) { mutableStateOf<Map<Int, String>>(emptyMap()) }

    var selectedModel by remember(session) { mutableStateOf<GyroidVaultModel?>(null) }

    val isConfigured = status?.configured == true && status?.enabled == true
    val isConnected = isConfigured && status?.connected == true

    fun showSnack(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(session, statusNonce) {
        statusLoading = true
        statusError = null
        try {
            status = session.gyroidVault.getStatus()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            statusError = formatVaultError(e, "Could not check GyroidVault status.")
        } finally {
            statusLoading = false
        }
    }

    LaunchedEffect(session, isConnected) {
        if (!isConnected) return@LaunchedEffect
        categories = try {
            session.gyroidVault.listCategories()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(session, isConfigured) {
        if (!isConfigured) return@LaunchedEffect
        folderNameById = try {
            LibraryFolder.flatten(session.files.listFolders()).associate { it.id to it.name }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    LaunchedEffect(searchQuery) {
        delay(350L)
        debouncedQuery = searchQuery.trim()
    }

    LaunchedEffect(
        session,
        isConnected,
        debouncedQuery,
        selectedCategoryId,
        selectedFormat,
        selectedSort,
        browseNonce,
    ) {
        if (!isConnected) return@LaunchedEffect
        if (catalogLoaded) {
            catalogRefreshing = true
        } else {
            catalogLoading = true
        }
        catalogError = null
        try {
            val response = session.gyroidVault.searchCatalog(
                query = debouncedQuery.takeIf { it.isNotEmpty() },
                categoryId = selectedCategoryId,
                format = selectedFormat,
                sort = selectedSort,
                page = 1,
                limit = PAGE_LIMIT,
            )
            models = response.models
            totalItems = response.totalItems
            currentPage = response.page
            totalPages = response.totalPages.coerceAtLeast(1)
            catalogLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = formatVaultError(e, "Could not load GyroidVault catalog.")
            if (catalogLoaded) {
                showSnack(msg)
            } else {
                catalogError = msg
            }
        } finally {
            catalogLoading = false
            catalogRefreshing = false
        }
    }

    LaunchedEffect(session, isConfigured, selectedTab, recentNonce) {
        if (!isConfigured || selectedTab != TAB_RECENT) return@LaunchedEffect
        if (recentLoaded) {
            recentRefreshing = true
        } else {
            recentLoading = true
        }
        recentError = null
        try {
            recentImports = session.gyroidVault.getRecentImports(limit = 20)
            recentLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = formatVaultError(e, "Could not load recent imports.")
            if (recentLoaded) {
                showSnack(msg)
            } else {
                recentError = msg
            }
        } finally {
            recentLoading = false
            recentRefreshing = false
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("GyroidVault") },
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
                            if (!isConfigured || (!isConnected && selectedTab == TAB_BROWSE)) {
                                statusNonce++
                            } else if (selectedTab == TAB_BROWSE) {
                                browseNonce++
                            } else {
                                recentNonce++
                            }
                        },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                statusLoading -> LoadingState(message = "Checking GyroidVault…")
                statusError != null -> ErrorState(
                    message = statusError ?: "Could not check GyroidVault status.",
                    onRetry = { statusNonce++ },
                )
                !isConfigured -> EmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = "GyroidVault is not configured",
                    subtitle = status?.error
                        ?: "Configure and enable a GyroidVault server in Printbuddy server settings to browse and import 3D models.",
                    actionLabel = "Server settings",
                    onAction = onOpenServerSettings,
                )
                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        PrimaryTabRow(selectedTabIndex = selectedTab) {
                            Tab(
                                selected = selectedTab == TAB_BROWSE,
                                onClick = { selectedTab = TAB_BROWSE },
                                text = { Text("Browse") },
                            )
                            Tab(
                                selected = selectedTab == TAB_RECENT,
                                onClick = { selectedTab = TAB_RECENT },
                                text = { Text("Recent imports") },
                            )
                        }

                        if (selectedTab == TAB_BROWSE) {
                            if (!isConnected) {
                                EmptyState(
                                    icon = Icons.Rounded.CloudOff,
                                    title = "GyroidVault unreachable",
                                    subtitle = status?.error
                                        ?: "Could not reach the configured GyroidVault instance.",
                                    actionLabel = "Server settings",
                                    onAction = onOpenServerSettings,
                                )
                            } else {
                                BrowseTabContent(
                                    session = session,
                                    searchQuery = searchQuery,
                                    categories = categories,
                                    selectedCategoryId = selectedCategoryId,
                                    selectedFormat = selectedFormat,
                                    selectedSort = selectedSort,
                                    models = models,
                                    totalItems = totalItems,
                                    hasMore = currentPage < totalPages,
                                    importedModelIds = importedModelIds,
                                    loading = catalogLoading,
                                    refreshing = catalogRefreshing,
                                    loadingMore = loadingMore,
                                    error = catalogError,
                                    onSearchChange = { searchQuery = it },
                                    onSelectCategory = { selectedCategoryId = it },
                                    onSelectFormat = { selectedFormat = it },
                                    onSelectSort = { selectedSort = it },
                                    onClearFilters = {
                                        searchQuery = ""
                                        debouncedQuery = ""
                                        selectedCategoryId = null
                                        selectedFormat = null
                                        selectedSort = "updated"
                                    },
                                    onRefresh = { browseNonce++ },
                                    onLoadMore = {
                                        if (loadingMore || currentPage >= totalPages) return@BrowseTabContent
                                        val nextPage = currentPage + 1
                                        val q = debouncedQuery.takeIf { it.isNotEmpty() }
                                        val cat = selectedCategoryId
                                        val fmt = selectedFormat
                                        val sort = selectedSort
                                        scope.launch {
                                            loadingMore = true
                                            try {
                                                val response = session.gyroidVault.searchCatalog(
                                                    query = q,
                                                    categoryId = cat,
                                                    format = fmt,
                                                    sort = sort,
                                                    page = nextPage,
                                                    limit = PAGE_LIMIT,
                                                )
                                                val stillMatches = debouncedQuery.takeIf { it.isNotEmpty() } == q &&
                                                    selectedCategoryId == cat &&
                                                    selectedFormat == fmt &&
                                                    selectedSort == sort
                                                if (stillMatches) {
                                                    val seen = models.mapTo(HashSet()) { it.id }
                                                    val added = response.models.filter { seen.add(it.id) }
                                                    models = models + added
                                                    totalItems = response.totalItems
                                                    currentPage = response.page
                                                    totalPages = response.totalPages.coerceAtLeast(1)
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                showSnack(
                                                    formatVaultError(e, "Could not load more models."),
                                                )
                                            } finally {
                                                loadingMore = false
                                            }
                                        }
                                    },
                                    onOpenModel = { selectedModel = it },
                                )
                            }
                        } else {
                            RecentImportsTabContent(
                                session = session,
                                items = recentImports,
                                folderNameById = folderNameById,
                                loading = recentLoading,
                                refreshing = recentRefreshing,
                                error = recentError,
                                onRefresh = { recentNonce++ },
                                onOpenFiles = onOpenFiles,
                            )
                        }
                    }
                }
            }
        }
    }

    val modelToInspect = selectedModel
    if (modelToInspect != null) {
        ModelDetailSheet(
            session = session,
            summary = modelToInspect,
            canImport = canImport,
            onDismiss = { selectedModel = null },
            onKnownImported = { modelId ->
                importedModelIds = importedModelIds + modelId
            },
            onImported = { modelId ->
                importedModelIds = importedModelIds + modelId
                recentNonce++
            },
            onOpenFiles = {
                selectedModel = null
                onOpenFiles()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseTabContent(
    session: Session,
    searchQuery: String,
    categories: List<GyroidVaultCategory>,
    selectedCategoryId: Int?,
    selectedFormat: String?,
    selectedSort: String,
    models: List<GyroidVaultModel>,
    totalItems: Int,
    hasMore: Boolean,
    importedModelIds: Set<Int>,
    loading: Boolean,
    refreshing: Boolean,
    loadingMore: Boolean,
    error: String?,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (Int?) -> Unit,
    onSelectFormat: (String?) -> Unit,
    onSelectSort: (String) -> Unit,
    onClearFilters: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenModel: (GyroidVaultModel) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SearchField(
            query = searchQuery,
            onQueryChange = onSearchChange,
            placeholder = "Search models…",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )

        // Sort + format chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(SORT_OPTIONS, key = { "sort_${it.first}" }) { (wire, label) ->
                FilterChip(
                    selected = selectedSort == wire,
                    onClick = { onSelectSort(wire) },
                    label = { Text(label) },
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
        ) {
            item(key = "fmt_all") {
                FilterChip(
                    selected = selectedFormat == null,
                    onClick = { onSelectFormat(null) },
                    label = { Text("All formats") },
                )
            }
            items(FORMAT_OPTIONS, key = { "fmt_$it" }) { fmt ->
                FilterChip(
                    selected = selectedFormat == fmt,
                    onClick = { onSelectFormat(if (selectedFormat == fmt) null else fmt) },
                    label = { Text(fmt.uppercase(Locale.US)) },
                )
            }
        }

        if (categories.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 4.dp),
            ) {
                item(key = "cat_all") {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { onSelectCategory(null) },
                        label = { Text("All categories") },
                    )
                }
                items(categories, key = { "cat_${it.id}" }) { cat ->
                    val label = if (cat.modelCount > 0) {
                        "${cat.name} (${cat.modelCount})"
                    } else {
                        cat.name
                    }
                    FilterChip(
                        selected = selectedCategoryId == cat.id,
                        onClick = {
                            onSelectCategory(if (selectedCategoryId == cat.id) null else cat.id)
                        },
                        label = { Text(label) },
                    )
                }
            }
        }

        when {
            loading && models.isEmpty() -> LoadingState(message = "Loading catalog…")
            error != null && models.isEmpty() -> ErrorState(message = error, onRetry = onRefresh)
            else -> {
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (models.isEmpty()) {
                        val hasFilters = searchQuery.isNotBlank() ||
                            selectedCategoryId != null ||
                            selectedFormat != null ||
                            selectedSort != "updated"
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.SearchOff,
                                title = "No models found",
                                subtitle = if (hasFilters) {
                                    "Try adjusting your search or filter chips."
                                } else {
                                    "Your GyroidVault catalog has no models yet."
                                },
                                actionLabel = if (hasFilters) "Clear filters" else null,
                                onAction = if (hasFilters) onClearFilters else null,
                                modifier = Modifier.padding(top = 48.dp, bottom = 48.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 6.dp,
                                bottom = 24.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item(key = "result_count") {
                                Text(
                                    text = if (totalItems == 1) "1 model" else "$totalItems models",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            items(models, key = { it.id }) { model ->
                                val isImported = model.id in importedModelIds ||
                                    model.files.any { it.importedLibraryFileId != null }
                                val thumbUrl = model.thumbnailPath
                                    ?.trim()
                                    ?.takeIf { it.isNotEmpty() }
                                    ?.let { session.gyroidVault.assetUrl(it) }
                                ModelCard(
                                    model = model,
                                    thumbnailUrl = thumbUrl,
                                    imageLoader = session.imageLoader,
                                    isImported = isImported,
                                    onClick = { onOpenModel(model) },
                                )
                            }
                            if (hasMore) {
                                item(key = "load_more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (loadingMore) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(28.dp),
                                                strokeWidth = 2.5.dp,
                                            )
                                        } else {
                                            OutlinedButton(onClick = onLoadMore) {
                                                Text("Load more")
                                            }
                                        }
                                    }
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
internal fun ModelCard(
    model: GyroidVaultModel,
    thumbnailUrl: String?,
    imageLoader: ImageLoader,
    isImported: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultThumbnail(
                url = thumbnailUrl,
                imageLoader = imageLoader,
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = model.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    model.categoryName?.let { add(it) }
                    if (model.fileCount > 0) {
                        add(if (model.fileCount == 1) "1 file" else "${model.fileCount} files")
                    }
                    val types = model.visibleFileTypes
                        .take(3)
                        .joinToString(", ") { it.uppercase(Locale.US) }
                    if (types.isNotEmpty()) add(types)
                }.joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val updatedRel = model.updatedAt?.let { raw ->
                    DateTimeUtils.parseUtcEpochMillis(raw)?.let { ms ->
                        "Updated ${DateTimeUtils.formatRelativeTime(ms)}"
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isImported) {
                        VaultBadge(
                            text = "Imported",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    if (updatedRel != null) {
                        Text(
                            text = updatedRel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentImportsTabContent(
    session: Session,
    items: List<GyroidVaultRecentImport>,
    folderNameById: Map<Int, String>,
    loading: Boolean,
    refreshing: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onOpenFiles: () -> Unit,
) {
    when {
        loading && items.isEmpty() -> LoadingState(message = "Loading recent imports…")
        error != null && items.isEmpty() -> ErrorState(message = error, onRetry = onRefresh)
        else -> {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = "No recent imports",
                            subtitle = "Files you import from GyroidVault will appear here.",
                            modifier = Modifier.padding(top = 48.dp, bottom = 48.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(items, key = { it.libraryFileId }) { item ->
                            val thumbUrl = if (item.hasThumbnail) {
                                session.files.thumbnailUrl(item.libraryFileId)
                            } else {
                                null
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenFiles),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    VaultThumbnail(
                                        url = thumbUrl,
                                        imageLoader = session.imageLoader,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = item.filename,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = buildList {
                                            val folderLabel = item.folderId?.let { id ->
                                                folderNameById[id] ?: "Folder #$id"
                                            } ?: "Library root"
                                            add(folderLabel)
                                            item.createdAt?.let { raw ->
                                                DateTimeUtils.parseUtcEpochMillis(raw)?.let { ms ->
                                                    add(DateTimeUtils.formatRelativeTime(ms))
                                                }
                                            }
                                        }.joinToString(" · ")
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Open in Library",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDetailSheet(
    session: Session,
    summary: GyroidVaultModel,
    canImport: Boolean,
    onDismiss: () -> Unit,
    onKnownImported: (Int) -> Unit,
    onImported: (Int) -> Unit,
    onOpenFiles: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetSnackbarHostState = remember { SnackbarHostState() }

    var detail by remember(summary.id) { mutableStateOf<GyroidVaultModel?>(null) }
    var loading by remember(summary.id) { mutableStateOf(true) }
    var error by remember(summary.id) { mutableStateOf<String?>(null) }
    var folders by remember(summary.id) { mutableStateOf<List<Pair<LibraryFolder, Int>>>(emptyList()) }
    var selectedFolderId by remember(summary.id) { mutableStateOf<Int?>(null) }
    var showFolderPicker by remember(summary.id) { mutableStateOf(false) }

    var selectedFileIds by remember(summary.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var seededSelection by remember(summary.id) { mutableStateOf(false) }
    var fileErrors by remember(summary.id) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var importing by remember(summary.id) { mutableStateOf(false) }
    var detailNonce by remember(summary.id) { mutableIntStateOf(0) }

    LaunchedEffect(summary.id, detailNonce) {
        if (detail == null) loading = true
        error = null
        try {
            val loaded = coroutineScope {
                val modelDeferred = async { session.gyroidVault.getModelDetail(summary.id) }
                val foldersDeferred = async {
                    if (folders.isNotEmpty()) {
                        folders
                    } else {
                        try {
                            flattenVaultFolders(session.files.listFolders()).filter { (f, _) ->
                                !f.isExternal && !f.externalReadonly && f.canWrite
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }
                }
                modelDeferred.await() to foldersDeferred.await()
            }
            detail = loaded.first
            folders = loaded.second
            if (loaded.first.files.any { it.importedLibraryFileId != null }) {
                onKnownImported(loaded.first.id)
            }
            if (!seededSelection) {
                seededSelection = true
                selectedFileIds = loaded.first.importCandidates.mapTo(LinkedHashSet()) { it.id }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = formatVaultError(e, "Could not load model details.")
            if (detail == null) {
                error = msg
            } else {
                scope.launch {
                    sheetSnackbarHostState.currentSnackbarData?.dismiss()
                    sheetSnackbarHostState.showSnackbar(msg)
                }
            }
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!importing) onDismiss() },
        sheetState = sheetState,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = detail?.name ?: summary.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss, enabled = !importing) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                when {
                    loading && detail == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    error != null && detail == null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = error ?: "Could not load model details.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            OutlinedButton(onClick = { detailNonce++ }) {
                                Text("Retry")
                            }
                        }
                    }
                    detail != null -> {
                        val model = detail ?: summary
                        val coverUrl = model.thumbnailPath
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { session.gyroidVault.assetUrl(it) }
                        val candidates = model.importCandidates
                        val activeSelectedIds = candidates
                            .map { it.id }
                            .filter { it in selectedFileIds }
                        val selectedFolderLabel = selectedFolderId?.let { id ->
                            folders.firstOrNull { it.first.id == id }?.first?.name ?: "Folder #$id"
                        } ?: "GyroidVault (default)"

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            VaultThumbnail(
                                url = coverUrl,
                                imageLoader = session.imageLoader,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(14.dp)),
                            )

                            val meta = buildList {
                                model.categoryName?.let { add(it) }
                                add(
                                    if (model.files.size == 1) {
                                        "1 file"
                                    } else {
                                        "${model.files.size} files"
                                    },
                                )
                                model.updatedAt?.let { raw ->
                                    DateTimeUtils.parseUtcEpochMillis(raw)?.let { ms ->
                                        add("Updated ${DateTimeUtils.formatRelativeTime(ms)}")
                                    }
                                }
                            }.joinToString(" · ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (model.tags.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(model.tags, key = { it.id }) { tag ->
                                        VaultBadge(
                                            text = tag.name,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            if (model.description.isNotBlank()) {
                                Text(
                                    text = model.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            if (model.printTips.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "Print tips",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = model.printTips,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            if (canImport) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !importing) { showFolderPicker = true },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Import to folder",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = selectedFolderLabel,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Choose folder",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Files",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                if (canImport && candidates.size > 1) {
                                    val allSelected = activeSelectedIds.size == candidates.size
                                    TextButton(
                                        enabled = !importing,
                                        onClick = {
                                            selectedFileIds = if (allSelected) {
                                                emptySet()
                                            } else {
                                                candidates.mapTo(LinkedHashSet()) { it.id }
                                            }
                                        },
                                    ) {
                                        Text(if (allSelected) "Clear" else "Select all")
                                    }
                                }
                            }

                            if (model.files.isEmpty()) {
                                Text(
                                    text = "No files attached to this model.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    model.files.forEach { file ->
                                        val imported = file.importedLibraryFileId != null
                                        val selectable = canImport && file.importable && !imported
                                        val checked = file.id in selectedFileIds && selectable
                                        val rowError = fileErrors[file.id]
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(enabled = selectable && !importing) {
                                                    selectedFileIds = if (checked) {
                                                        selectedFileIds - file.id
                                                    } else {
                                                        selectedFileIds + file.id
                                                    }
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (canImport) {
                                                    Checkbox(
                                                        checked = checked,
                                                        enabled = selectable && !importing,
                                                        onCheckedChange = { isChecked ->
                                                            selectedFileIds = if (isChecked) {
                                                                selectedFileIds + file.id
                                                            } else {
                                                                selectedFileIds - file.id
                                                            }
                                                        },
                                                    )
                                                } else {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                }
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        text = file.filename,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    val info = buildList {
                                                        if (file.fileType.isNotBlank()) {
                                                            add(file.fileType.uppercase(Locale.US))
                                                        }
                                                        if (file.fileSize > 0L) {
                                                            add(formatVaultSize(file.fileSize))
                                                        }
                                                    }.joinToString(" · ")
                                                    if (info.isNotEmpty()) {
                                                        Text(
                                                            text = info,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    if (rowError != null) {
                                                        Text(
                                                            text = rowError,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.error,
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                when {
                                                    imported -> VaultBadge(
                                                        text = "Imported",
                                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    )
                                                    !file.importable -> VaultBadge(
                                                        text = "Unsupported",
                                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(64.dp))
                        }

                        if (canImport) {
                            HorizontalDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                Button(
                                    enabled = !importing && activeSelectedIds.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        val ids = activeSelectedIds
                                        scope.launch {
                                            importing = true
                                            fileErrors = emptyMap()
                                            try {
                                                val result = session.gyroidVault.importModel(
                                                    modelId = model.id,
                                                    fileIds = ids,
                                                    folderId = selectedFolderId,
                                                )
                                                val errorsMap = LinkedHashMap<Int, String>()
                                                var remaining = selectedFileIds
                                                for (entry in result.files) {
                                                    val entryErr = entry.error
                                                    if (entryErr != null) {
                                                        errorsMap[entry.gyroidvaultFileId] = entryErr
                                                    } else {
                                                        remaining = remaining - entry.gyroidvaultFileId
                                                    }
                                                }
                                                fileErrors = errorsMap
                                                selectedFileIds = remaining
                                                val okCount = result.importedCount + result.existingCount
                                                val failCount = result.failedCount
                                                if (okCount > 0) {
                                                    onImported(model.id)
                                                }
                                                detailNonce++
                                                val message = when {
                                                    failCount == 0 && okCount == 1 -> "Imported 1 file."
                                                    failCount == 0 -> "Imported $okCount files."
                                                    okCount == 0 -> "Import failed for $failCount file(s)."
                                                    else -> "Imported $okCount, failed $failCount."
                                                }
                                                scope.launch {
                                                    sheetSnackbarHostState.currentSnackbarData?.dismiss()
                                                    val snackResult = sheetSnackbarHostState.showSnackbar(
                                                        message = message,
                                                        actionLabel = if (okCount > 0) "Open Library" else null,
                                                        duration = SnackbarDuration.Long,
                                                    )
                                                    if (snackResult == SnackbarResult.ActionPerformed) {
                                                        onOpenFiles()
                                                    }
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                val errMsg = formatVaultError(e, "Import failed.")
                                                scope.launch {
                                                    sheetSnackbarHostState.currentSnackbarData?.dismiss()
                                                    sheetSnackbarHostState.showSnackbar(errMsg)
                                                }
                                            } finally {
                                                importing = false
                                            }
                                        }
                                    },
                                ) {
                                    if (importing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Importing…")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize),
                                        )
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(
                                            text = if (activeSelectedIds.isEmpty()) {
                                                "Import to Library"
                                            } else {
                                                "Import to Library (${activeSelectedIds.size})"
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = sheetSnackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 68.dp),
            )
        }
    }

    if (showFolderPicker) {
        AlertDialog(
            onDismissRequest = { showFolderPicker = false },
            title = { Text("Import folder") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    VaultFolderOption(
                        label = "GyroidVault (default)",
                        depth = 0,
                        selected = selectedFolderId == null,
                        onClick = {
                            selectedFolderId = null
                            showFolderPicker = false
                        },
                    )
                    folders.forEach { (folder, depth) ->
                        VaultFolderOption(
                            label = folder.name,
                            depth = depth + 1,
                            selected = selectedFolderId == folder.id,
                            onClick = {
                                selectedFolderId = folder.id
                                showFolderPicker = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderPicker = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun VaultFolderOption(
    label: String,
    depth: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(start = (depth.coerceAtMost(5) * 14).dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun VaultThumbnail(
    url: String?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(
                imageVector = Icons.Rounded.ViewInAr,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun VaultBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun flattenVaultFolders(tree: List<LibraryFolder>): List<Pair<LibraryFolder, Int>> {
    val out = ArrayList<Pair<LibraryFolder, Int>>()
    val visited = HashSet<Int>()
    fun visit(nodes: List<LibraryFolder>, depth: Int) {
        for (node in nodes.sortedBy { it.name.lowercase(Locale.US) }) {
            if (!visited.add(node.id)) continue
            out.add(node to depth)
            if (node.children.isNotEmpty()) visit(node.children, depth + 1)
        }
    }
    visit(tree, 0)
    return out
}

private fun formatVaultSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun formatVaultError(error: Throwable, fallback: String): String {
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

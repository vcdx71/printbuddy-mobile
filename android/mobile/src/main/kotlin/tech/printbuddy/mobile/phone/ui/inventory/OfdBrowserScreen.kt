package tech.printbuddy.mobile.phone.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.InventoryBackend
import tech.printbuddy.mobile.phone.data.model.OfdBrand
import tech.printbuddy.mobile.phone.data.model.OfdFilament
import tech.printbuddy.mobile.phone.data.model.OfdFilamentDetail
import tech.printbuddy.mobile.phone.data.model.OfdMaterial
import tech.printbuddy.mobile.phone.data.model.OfdSpoolPrefill
import tech.printbuddy.mobile.phone.data.model.OfdVariant
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfdBrowserScreen(
    session: Session,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var brands by remember(session) { mutableStateOf<List<OfdBrand>>(emptyList()) }
    var brandsLoaded by remember(session) { mutableStateOf(false) }
    var loadingBrands by remember(session) { mutableStateOf(true) }
    var refreshing by remember(session) { mutableStateOf(false) }
    var brandsError by remember(session) { mutableStateOf<String?>(null) }
    var brandQuery by remember(session) { mutableStateOf("") }

    var selectedBrand by remember(session) { mutableStateOf<OfdBrand?>(null) }
    var materials by remember(session) { mutableStateOf<List<OfdMaterial>>(emptyList()) }
    var loadingBrandDetail by remember(session) { mutableStateOf(false) }
    var brandDetailError by remember(session) { mutableStateOf<String?>(null) }

    var selectedMaterial by remember(session) { mutableStateOf<OfdMaterial?>(null) }
    var filamentQuery by remember(session) { mutableStateOf("") }
    var debouncedFilamentQuery by remember(session) { mutableStateOf("") }
    var filaments by remember(session) { mutableStateOf<List<OfdFilament>>(emptyList()) }
    var loadingFilaments by remember(session) { mutableStateOf(false) }
    var filamentsError by remember(session) { mutableStateOf<String?>(null) }

    var loadingFilamentSlug by remember(session) { mutableStateOf<String?>(null) }
    var selectedFilament by remember(session) { mutableStateOf<OfdFilamentDetail?>(null) }
    var loadingVariantSlug by remember(session) { mutableStateOf<String?>(null) }

    var activePrefill by remember { mutableStateOf<OfdSpoolPrefill?>(null) }
    var detectedBackend by remember(session) { mutableStateOf(InventoryBackend.LOCAL) }
    var savingSpool by remember { mutableStateOf(false) }
    var sheetError by remember { mutableStateOf<String?>(null) }

    fun showSnack(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun ofdErrorText(error: Throwable, fallback: String): String {
        val api = error as? ApiException
        if (api?.statusCode == 503) {
            return "Filament database is temporarily unavailable."
        }
        return formatInventoryError(error, fallback)
    }

    suspend fun loadBrands(isRefresh: Boolean = false) {
        if (isRefresh && brandsLoaded) {
            refreshing = true
        } else {
            loadingBrands = true
        }
        brandsError = null
        try {
            brands = session.inventory.listOfdBrands()
            brandsLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = ofdErrorText(e, "Could not load filament database.")
            if (brandsLoaded) showSnack(msg) else brandsError = msg
        } finally {
            loadingBrands = false
            refreshing = false
        }
    }

    suspend fun openBrand(brand: OfdBrand) {
        selectedBrand = brand
        materials = emptyList()
        selectedMaterial = null
        filaments = emptyList()
        selectedFilament = null
        filamentQuery = ""
        debouncedFilamentQuery = ""
        brandDetailError = null
        filamentsError = null
        loadingBrandDetail = true
        try {
            val detail = session.inventory.getOfdBrand(brand.slug)
            materials = detail.materials
            selectedMaterial = detail.materials.firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            brandDetailError = ofdErrorText(e, "Could not load materials for ${brand.name}.")
        } finally {
            loadingBrandDetail = false
        }
    }

    suspend fun loadFilaments(brand: OfdBrand, material: OfdMaterial, query: String) {
        loadingFilaments = true
        filamentsError = null
        try {
            filaments = session.inventory.searchOfd(
                brandSlug = brand.slug,
                material = material.material,
                query = query,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            filamentsError = ofdErrorText(e, "Could not load ${material.material} filaments.")
        } finally {
            loadingFilaments = false
            refreshing = false
        }
    }

    suspend fun openPrefillSheet(prefill: OfdSpoolPrefill) {
        sheetError = null
        detectedBackend = try {
            session.inventory.detectBackend()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            InventoryBackend.LOCAL
        }
        activePrefill = prefill
    }

    LaunchedEffect(session) {
        loadBrands()
    }

    LaunchedEffect(filamentQuery) {
        delay(300L)
        debouncedFilamentQuery = filamentQuery.trim()
    }

    LaunchedEffect(selectedBrand?.slug, selectedMaterial?.material, debouncedFilamentQuery) {
        val brand = selectedBrand ?: return@LaunchedEffect
        val material = selectedMaterial ?: return@LaunchedEffect
        selectedFilament = null
        loadFilaments(brand, material, debouncedFilamentQuery)
    }

    val filteredBrands = remember(brands, brandQuery) {
        val q = brandQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            brands
        } else {
            val exact = ArrayList<OfdBrand>()
            val partial = ArrayList<OfdBrand>()
            for (b in brands) {
                val n = b.name.lowercase(Locale.US)
                val s = b.slug.lowercase(Locale.US)
                when {
                    n == q || s == q -> exact.add(b)
                    n.contains(q) || s.contains(q) -> partial.add(b)
                }
            }
            exact + partial
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Filament database") },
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
                                val brand = selectedBrand
                                val material = selectedMaterial
                                val currentFil = selectedFilament
                                when {
                                    brand == null -> loadBrands(isRefresh = true)
                                    material == null -> openBrand(brand)
                                    currentFil != null -> {
                                        try {
                                            selectedFilament = session.inventory.getOfdFilament(
                                                brandSlug = brand.slug,
                                                material = material.material,
                                                filamentSlug = currentFil.slug,
                                            )
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            showSnack(
                                                ofdErrorText(e, "Could not refresh filament details."),
                                            )
                                        }
                                    }
                                    else -> {
                                        refreshing = true
                                        loadFilaments(brand, material, debouncedFilamentQuery)
                                    }
                                }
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val brand = selectedBrand
            if (brand == null) {
                when {
                    loadingBrands && brands.isEmpty() -> {
                        LoadingState(message = "Loading filament database…")
                    }
                    brandsError != null && brands.isEmpty() -> {
                        ErrorState(
                            message = brandsError ?: "Could not load filament database.",
                            onRetry = { scope.launch { loadBrands() } },
                        )
                    }
                    else -> {
                        SearchField(
                            query = brandQuery,
                            onQueryChange = { brandQuery = it },
                            placeholder = "Search brands…",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = { scope.launch { loadBrands(isRefresh = true) } },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (filteredBrands.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    EmptyState(
                                        icon = if (brands.isEmpty()) {
                                            Icons.Rounded.AutoStories
                                        } else {
                                            Icons.Rounded.SearchOff
                                        },
                                        title = if (brands.isEmpty()) {
                                            "Catalog unavailable"
                                        } else {
                                            "No matching brands"
                                        },
                                        subtitle = if (brands.isEmpty()) {
                                            "The Open Filament Database is not available on this server."
                                        } else {
                                            "Try a different brand name."
                                        },
                                        modifier = Modifier.padding(top = 48.dp, bottom = 48.dp),
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 4.dp,
                                        bottom = 24.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(filteredBrands, key = { it.slug.ifEmpty { it.id } }) { item ->
                                        OfdBrandRow(
                                            brand = item,
                                            onClick = { scope.launch { openBrand(item) } },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Active brand chip + material filter chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "active_brand") {
                        FilterChip(
                            selected = true,
                            onClick = {
                                selectedBrand = null
                                materials = emptyList()
                                selectedMaterial = null
                                filaments = emptyList()
                                selectedFilament = null
                                filamentQuery = ""
                                debouncedFilamentQuery = ""
                            },
                            label = { Text(brand.name) },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear brand",
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                    items(materials, key = { it.slug.ifEmpty { it.material } }) { mat ->
                        val isSelected = selectedMaterial?.material == mat.material
                        val label = if (mat.filamentCount > 0) {
                            "${mat.material} (${mat.filamentCount})"
                        } else {
                            mat.material
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedMaterial = mat
                                selectedFilament = null
                                filamentQuery = ""
                                debouncedFilamentQuery = ""
                            },
                            label = { Text(label) },
                        )
                    }
                }

                val material = selectedMaterial
                val detail = selectedFilament
                when {
                    loadingBrandDetail -> LoadingState(message = "Loading ${brand.name}…")
                    brandDetailError != null -> ErrorState(
                        message = brandDetailError ?: "Could not load brand.",
                        onRetry = { scope.launch { openBrand(brand) } },
                    )
                    material == null -> EmptyState(
                        icon = Icons.Rounded.AutoStories,
                        title = "No materials found",
                        subtitle = "${brand.name} has no catalog materials on this server.",
                    )
                    detail != null -> OfdFilamentDetailView(
                        brand = brand,
                        material = material,
                        detail = detail,
                        loadingVariantSlug = loadingVariantSlug,
                        onBackToFilaments = { selectedFilament = null },
                        onAddBaseFilament = {
                            scope.launch {
                                val merged = mergeFilamentPrefill(
                                    base = detail.spoolPrefill,
                                    brand = brand,
                                    material = material,
                                    detail = detail,
                                    variant = null,
                                )
                                openPrefillSheet(merged)
                            }
                        },
                        onPickVariant = { variant ->
                            scope.launch {
                                loadingVariantSlug = variant.slug
                                try {
                                    val fetched = try {
                                        session.inventory.getOfdVariantPrefill(
                                            brandSlug = brand.slug,
                                            material = material.material,
                                            filamentSlug = detail.slug,
                                            variantSlug = variant.slug,
                                        )
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        null
                                    }
                                    val merged = mergeFilamentPrefill(
                                        base = fetched ?: detail.spoolPrefill,
                                        brand = brand,
                                        material = material,
                                        detail = detail,
                                        variant = variant,
                                    )
                                    openPrefillSheet(merged)
                                } finally {
                                    loadingVariantSlug = null
                                }
                            }
                        },
                    )
                    else -> {
                        SearchField(
                            query = filamentQuery,
                            onQueryChange = { filamentQuery = it },
                            placeholder = "Search ${brand.name} ${material.material}…",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = {
                                scope.launch {
                                    refreshing = true
                                    loadFilaments(brand, material, debouncedFilamentQuery)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            when {
                                loadingFilaments && filaments.isEmpty() -> {
                                    LoadingState(message = "Loading filaments…")
                                }
                                filamentsError != null && filaments.isEmpty() -> {
                                    ErrorState(
                                        message = filamentsError ?: "Could not load filaments.",
                                        onRetry = {
                                            scope.launch {
                                                loadFilaments(brand, material, debouncedFilamentQuery)
                                            }
                                        },
                                    )
                                }
                                filaments.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                    ) {
                                        EmptyState(
                                            icon = Icons.Rounded.SearchOff,
                                            title = "No filaments found",
                                            subtitle = "Try another search or switch material chips above.",
                                            modifier = Modifier.padding(top = 48.dp, bottom = 48.dp),
                                        )
                                    }
                                }
                                else -> {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 4.dp,
                                            bottom = 24.dp,
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(filaments, key = { it.slug.ifEmpty { it.id } }) { fil ->
                                            OfdFilamentRow(
                                                brandName = brand.name,
                                                materialName = material.material,
                                                filament = fil,
                                                loading = loadingFilamentSlug == fil.slug,
                                                onClick = {
                                                    if (loadingFilamentSlug != null) return@OfdFilamentRow
                                                    scope.launch {
                                                        loadingFilamentSlug = fil.slug
                                                        try {
                                                            val loaded = session.inventory.getOfdFilament(
                                                                brandSlug = brand.slug,
                                                                material = material.material,
                                                                filamentSlug = fil.slug,
                                                            )
                                                            if (loaded.variants.isEmpty()) {
                                                                openPrefillSheet(
                                                                    mergeFilamentPrefill(
                                                                        base = loaded.spoolPrefill,
                                                                        brand = brand,
                                                                        material = material,
                                                                        detail = loaded,
                                                                        variant = null,
                                                                    ),
                                                                )
                                                            } else {
                                                                selectedFilament = loaded
                                                            }
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            showSnack(
                                                                ofdErrorText(
                                                                    e,
                                                                    "Could not load filament details.",
                                                                ),
                                                            )
                                                        } finally {
                                                            loadingFilamentSlug = null
                                                        }
                                                    }
                                                },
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
    }

    val prefill = activePrefill
    if (prefill != null) {
        SpoolEditSheet(
            prefill = prefill,
            backend = detectedBackend,
            saving = savingSpool,
            errorMessage = sheetError,
            onDismiss = {
                if (!savingSpool) {
                    activePrefill = null
                    sheetError = null
                }
            },
            onSave = { request ->
                scope.launch {
                    savingSpool = true
                    sheetError = null
                    try {
                        session.inventory.createSpool(request)
                        activePrefill = null
                        showSnack("Spool added to inventory.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        sheetError = formatInventoryError(e, "Could not add spool.")
                    } finally {
                        savingSpool = false
                    }
                }
            },
        )
    }
}

@Composable
private fun OfdBrandRow(
    brand: OfdBrand,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = brand.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    brand.origin?.let { add(it) }
                    if (brand.materialCount > 0) {
                        add(
                            if (brand.materialCount == 1) {
                                "1 material"
                            } else {
                                "${brand.materialCount} materials"
                            },
                        )
                    }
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
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OfdFilamentRow(
    brandName: String,
    materialName: String,
    filament: OfdFilament,
    loading: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !loading, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilamentSwatch(hex = null, size = 32.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = filament.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    add("$brandName · $materialName")
                    if (filament.variantCount > 0) {
                        add(
                            if (filament.variantCount == 1) {
                                "1 color"
                            } else {
                                "${filament.variantCount} colors"
                            },
                        )
                    }
                }.joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OfdFilamentDetailView(
    brand: OfdBrand,
    material: OfdMaterial,
    detail: OfdFilamentDetail,
    loadingVariantSlug: String?,
    onBackToFilaments: () -> Unit,
    onAddBaseFilament: () -> Unit,
    onPickVariant: (OfdVariant) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "detail_header") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = detail.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${brand.name} · ${material.material}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val tempRange = formatTempRange(detail.minPrintTemp, detail.maxPrintTemp)
                    if (tempRange != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Thermostat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Nozzle $tempRange",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onBackToFilaments) {
                            Text("All filaments")
                        }
                        FilledTonalButton(onClick = onAddBaseFilament) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                            Text("Add spool")
                        }
                    }
                }
            }
        }

        item(key = "variants_label") {
            Text(
                text = "Color variants (${detail.variants.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        items(detail.variants, key = { it.slug.ifEmpty { it.id } }) { variant ->
            val loading = loadingVariantSlug == variant.slug
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = loadingVariantSlug == null) { onPickVariant(variant) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilamentSwatch(hex = variant.rgba, size = 32.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = variant.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (variant.sizeCount > 0) {
                            Text(
                                text = if (variant.sizeCount == 1) {
                                    "1 spool size"
                                } else {
                                    "${variant.sizeCount} spool sizes"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add ${variant.name}",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item(key = "variants_bottom_spacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun mergeFilamentPrefill(
    base: OfdSpoolPrefill?,
    brand: OfdBrand,
    material: OfdMaterial,
    detail: OfdFilamentDetail,
    variant: OfdVariant?,
): OfdSpoolPrefill {
    val seed = base ?: OfdSpoolPrefill()
    return seed.copy(
        brand = seed.brand?.takeIf { it.isNotBlank() } ?: brand.name,
        material = seed.material?.takeIf { it.isNotBlank() } ?: material.material,
        subtype = seed.subtype?.takeIf { it.isNotBlank() } ?: detail.name,
        colorName = seed.colorName?.takeIf { it.isNotBlank() } ?: variant?.name,
        rgba = seed.rgba?.takeIf { it.isNotBlank() } ?: variant?.rgba,
        nozzleTempMin = seed.nozzleTempMin ?: detail.minPrintTemp,
        nozzleTempMax = seed.nozzleTempMax ?: detail.maxPrintTemp,
    )
}

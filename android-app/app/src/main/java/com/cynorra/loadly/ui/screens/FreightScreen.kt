package com.cynorra.loadly.ui.screens

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cynorra.loadly.*
import com.cynorra.loadly.R
import com.cynorra.loadly.model.Load
import com.cynorra.loadly.network.SupabaseClient
import com.cynorra.loadly.ui.components.ContactActionBottomSheet
import com.cynorra.loadly.ui.components.CountryPickerBottomSheet
import com.cynorra.loadly.ui.components.DriverProfileBottomSheet
import com.cynorra.loadly.ui.components.OptionPickerBottomSheet
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreightScreen(
    client: SupabaseClient,
    countryVersion: Int,
    reloadVersion: Int,
    openSavedTrigger: Int,
    onRequestLocation: () -> Unit,
    onOpenDetail: (Load) -> Unit,
) {
    val context = LocalContext.current
    var watchOpen by remember { mutableStateOf(false) }
    var nearbyPending by remember { mutableStateOf(false) }
    val watch = remember { RouteJob.settings(context) }
    var watching by remember { mutableStateOf(watch.contains("since")) }
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    var originQuery by remember { mutableStateOf("") }
    var destQuery by remember { mutableStateOf("") }
    var allCountries by remember { mutableStateOf(false) }
    var countryDirection by remember { mutableStateOf("both") } // both | origin | dest
    var truckType by remember { mutableStateOf<String?>(null) }
    var myTruckActive by remember { mutableStateOf(false) }
    var sortBy by remember { mutableStateOf("newest") }
    var savedOnly by remember { mutableStateOf(false) }
    var browseCountry by remember { mutableStateOf(LoadlyApplication.getBrowseCountry(context)) }

    var countryCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loads by remember { mutableStateOf<List<Load>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var offset by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var bookmarkTick by remember { mutableIntStateOf(0) }
    var profileTick by remember { mutableIntStateOf(0) }

    // Active bottom sheets
    var showCountrySheet by remember { mutableStateOf(false) }
    var showTruckSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showDriverSheet by remember { mutableStateOf(false) }
    var contactLoad by remember { mutableStateOf<Load?>(null) }

    val truckLabels = remember { TruckTypes.loadLabels(context) }
    val driverTruck = remember(profileTick) { LoadlyApplication.getDriverTruckType(context) }
    val driverMaxWeight = remember(profileTick) { LoadlyApplication.getDriverMaxWeight(context) }

    fun buildFilter(): SupabaseClient.Filter {
        val direction = countryDirection
        val selectedTruck = truckType
        return SupabaseClient.Filter().apply {
            if (!allCountries) {
                originCountryCode = browseCountry
                countryDirection = direction
            }
            originCity = originQuery.trim()
            destinationCity = destQuery.trim()
            this.truckType = if (myTruckActive && driverTruck != null) driverTruck else selectedTruck
            if (myTruckActive && driverMaxWeight > 0) {
                maxWeightTon = driverMaxWeight
            }
        }
    }

    fun fetchCounts() {
        client.fetchCountryCounts(object : SupabaseClient.CountryCountsCallback {
            override fun onSuccess(totalLoads: Int, countsByIso2: MutableMap<String, Int>) {
                countryCounts = countsByIso2.toMap()
            }
            override fun onError(message: String?) {}
        })
    }

    val generation = remember { java.util.concurrent.atomic.AtomicLong() }
    fun loadFirstPage(showSpinner: Boolean = true) {
        val request = generation.incrementAndGet()
        if (savedOnly) {
            isLoading = false
            isRefreshing = false
            errorMessage = null
            loads = LoadPreferences.getBookmarkedLoads(context)
                .filterNot { LoadPreferences.isTaken(context, it.id) }
            hasMore = false
            return
        }
        if (showSpinner && loads.isEmpty()) isLoading = true
        errorMessage = null
        offset = 0
        hasMore = false
        isLoadingMore = false

        val filter = buildFilter()
        val searching = originQuery.isNotBlank() || destQuery.isNotBlank() || filter.truckType != null || filter.maxWeightTon != null

        client.fetchActiveLoads(50, 0, sortBy, filter, object : SupabaseClient.ListCallback {
            override fun onSuccess(result: MutableList<Load>) {
                if (generation.get() != request) return
                if (result.isEmpty() && !allCountries && !searching) {
                    val cname = Countries.displayName(browseCountry)
                    Toast.makeText(context, context.getString(R.string.country_empty_fallback_toast, cname), Toast.LENGTH_SHORT).show()
                    allCountries = true
                    loadFirstPage(showSpinner = false)
                    return
                }
                isLoading = false
                isRefreshing = false
                hasMore = result.size >= 50
                val clean = result.filterNot { LoadPreferences.isTaken(context, it.id) }
                if (!searching && clean.isNotEmpty()) LoadPreferences.cacheLoads(context, clean)

                val city = LoadlyApplication.getDriverHomeCity(context)
                    ?.takeIf { it.isNotBlank() }
                    ?: LoadlyApplication.getLastCity(context)
                loads = if (!searching && sortBy == "newest" && !city.isNullOrBlank()) {
                    val (near, rest) = clean.partition {
                        it.originCity.equals(city, ignoreCase = true) || it.destinationCity.equals(city, ignoreCase = true)
                    }
                    near + rest
                } else {
                    clean
                }
            }

            override fun onError(message: String?) {
                if (generation.get() != request) return
                isLoading = false
                isRefreshing = false
                val cached = if (searching) emptyList() else LoadPreferences.getCachedLoads(context)
                    .filterNot { LoadPreferences.isTaken(context, it.id) }
                if (cached.isNotEmpty()) {
                    loads = cached
                    hasMore = false
                    Toast.makeText(context, R.string.pro_offline_cache_toast, Toast.LENGTH_SHORT).show()
                } else {
                    loads = emptyList()
                    errorMessage = context.getString(R.string.marketplace_load_error)
                }
            }
        })
    }

    fun loadMore() {
        if (isLoadingMore || !hasMore || savedOnly) return
        isLoadingMore = true
        val request = generation.get()
        val nextOffset = offset + 50
        client.fetchActiveLoads(50, nextOffset, sortBy, buildFilter(), object : SupabaseClient.ListCallback {
            override fun onSuccess(result: MutableList<Load>) {
                if (generation.get() != request) return
                isLoadingMore = false
                offset = nextOffset
                hasMore = result.size >= 50
                val existingIds = loads.map { it.id }.toSet()
                val more = result.filterNot { LoadPreferences.isTaken(context, it.id) || it.id in existingIds }
                if (more.isNotEmpty()) loads = loads + more
            }
            override fun onError(message: String?) {
                if (generation.get() != request) return
                isLoadingMore = false
            }
        })
    }

    LaunchedEffect(Unit) {
        fetchCounts()
        loadFirstPage()
    }

    LaunchedEffect(countryVersion) {
        if (countryVersion > 0) {
            if (nearbyPending) {
                LoadlyApplication.getLastCity(context)?.let { originQuery = it; destQuery = "" }
                nearbyPending = false
            }
            browseCountry = LoadlyApplication.getBrowseCountry(context)
            allCountries = false
            savedOnly = false
            loadFirstPage()
        }
    }

    LaunchedEffect(reloadVersion) {
        if (reloadVersion > 0) {
            fetchCounts()
            loadFirstPage(showSpinner = false)
        }
    }

    LaunchedEffect(openSavedTrigger) {
        if (openSavedTrigger > 0) {
            savedOnly = true
            loadFirstPage(showSpinner = false)
        }
    }

    // Trigger infinite scroll when near bottom
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total >= 20 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) loadMore()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Modern Header: Title + Live Location Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.freight_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            val count = countryCounts[browseCountry]
            val locationLabel = if (allCountries) {
                stringResource(R.string.scope_all_countries)
            } else {
                val flag = Countries.flagEmoji(browseCountry)
                val name = Countries.displayName(browseCountry)
                val suffix = if (count != null && count > 0) " · $count" else ""
                "${if (flag.isNotEmpty()) "$flag " else ""}$name$suffix"
            }
            Surface(
                onClick = { showCountrySheet = true },
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (allCountries) Icons.Rounded.Public else Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = locationLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Elevated Route Search Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = originQuery,
                    onValueChange = { originQuery = it },
                    placeholder = { Text(stringResource(R.string.filter_origin_hint), maxLines = 1) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        savedOnly = false
                        loadFirstPage()
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        val tmp = originQuery
                        originQuery = destQuery
                        destQuery = tmp
                        if (originQuery.isNotBlank() || destQuery.isNotBlank()) {
                            savedOnly = false
                            loadFirstPage()
                        }
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = stringResource(R.string.swap_route),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = destQuery,
                    onValueChange = { destQuery = it },
                    placeholder = { Text(stringResource(R.string.filter_destination_hint), maxLines = 1) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        savedOnly = false
                        loadFirstPage()
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(4.dp))
                FilledIconButton(
                    onClick = {
                        focusManager.clearFocus()
                        savedOnly = false
                        loadFirstPage()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.filter_search))
                }
            }
        }

        if (watchOpen) {
            var from by remember { mutableStateOf(if(watching) watch.getString("origin","").orEmpty() else originQuery) }
            var to by remember { mutableStateOf(if(watching) watch.getString("destination","").orEmpty() else destQuery) }
            var minimum by remember { mutableStateOf(watch.getString("min","").orEmpty()) }
            val selected = buildFilter().truckType
            val permission = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
            ) { if (!it) Toast.makeText(context,R.string.watch_permission,Toast.LENGTH_LONG).show() }
            AlertDialog(onDismissRequest = {watchOpen=false}, title = { Text(stringResource(R.string.watch_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(from,{from=it},singleLine=true,label={Text(stringResource(R.string.filter_origin_hint))})
                        OutlinedTextField(to,{to=it},singleLine=true,label={Text(stringResource(R.string.filter_destination_hint))})
                        OutlinedTextField(minimum,{minimum=it.replace(',','.')},singleLine=true,
                            keyboardOptions=KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Decimal),
                            label={Text(stringResource(R.string.pro_lane_alert_min_pay_hint))})
                        Text(Countries.displayName(browseCountry)+" · "+(truckLabels[selected] ?: stringResource(R.string.filter_truck_type_all)))
                        Text(stringResource(R.string.watch_info),style=MaterialTheme.typography.bodySmall)
                        if(watching) {
                            TextButton(onClick={
                                RouteJob.schedule(context,false)
                                watching=false;watchOpen=false
                            }) {Text(stringResource(R.string.watch_remove))}
                        }
                    }
                },
                confirmButton={TextButton(enabled=(from.isNotBlank() || to.isNotBlank()) &&
                    (minimum.isBlank() || minimum.matches(Regex("[0-9]{1,9}([.][0-9]{1,2})?"))),
                    onClick={
                        if(!LoadlyApplication.isPushEnabled(context)) {
                            Toast.makeText(context,R.string.watch_permission,Toast.LENGTH_LONG).show()
                        } else if(android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else if(RouteJob.schedule(context,true)) {
                            watch.edit().putString("origin",from.trim()).putString("destination",to.trim())
                                .putString("country",browseCountry).putString("truck",selected)
                                .putString("min",minimum).putLong("since",System.currentTimeMillis()).apply()
                            watching=true;watchOpen=false
                            Toast.makeText(context,R.string.pro_lane_alert_saved,Toast.LENGTH_SHORT).show()
                        }
                    }) {Text(stringResource(R.string.pro_lane_alert_save))}},
                dismissButton={TextButton(onClick={watchOpen=false}){Text(stringResource(android.R.string.cancel))}})
        }

        // Horizontal Material 3 Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected=watching,onClick={watchOpen=true},label={Text(stringResource(R.string.watch_title))},
                leadingIcon={Icon(Icons.Rounded.Notifications,null,Modifier.size(18.dp))})
            AssistChip(onClick={
                val town=LoadlyApplication.getLastCity(context)
                if(town.isNullOrBlank()){nearbyPending=true;onRequestLocation()}
                else {originQuery=town;destQuery="";savedOnly=false;loadFirstPage()}
            },label={Text(LoadlyApplication.getLastCity(context)?.takeIf {it.isNotBlank()} ?: stringResource(R.string.watch_near))},
              leadingIcon={Icon(Icons.Rounded.LocationOn,null,Modifier.size(18.dp))})
            if(originQuery.isNotBlank()) {
                AssistChip(onClick={
                    val uri=android.net.Uri.parse("geo:0,0?q="+android.net.Uri.encode(originQuery+", "+Countries.displayName(browseCountry)))
                    runCatching {context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,uri))}
                        .onFailure {Toast.makeText(context,R.string.watch_map_error,Toast.LENGTH_SHORT).show()}
                },label={Text(stringResource(R.string.watch_map))})
            }
            if (!allCountries) {
                val dirLabel = when (countryDirection) {
                    "origin" -> stringResource(R.string.dir_origin)
                    "dest" -> stringResource(R.string.dir_dest)
                    else -> stringResource(R.string.dir_both)
                }
                FilterChip(
                    selected = countryDirection != "both",
                    onClick = {
                        countryDirection = when (countryDirection) {
                            "both" -> "origin"
                            "origin" -> "dest"
                            else -> "both"
                        }
                        savedOnly = false
                        loadFirstPage()
                    },
                    label = { Text(dirLabel) },
                )
            }

            // My Truck quick-match chip
            FilterChip(
                selected = myTruckActive,
                onClick = {
                    if (driverTruck == null && driverMaxWeight <= 0) {
                        showDriverSheet = true
                    } else {
                        myTruckActive = !myTruckActive
                        savedOnly = false
                        loadFirstPage()
                    }
                },
                leadingIcon = {
                    Icon(Icons.Rounded.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = {
                    Text(
                        if (driverTruck != null) (truckLabels[driverTruck] ?: stringResource(R.string.driver_profile_chip))
                        else stringResource(R.string.driver_profile_chip),
                    )
                },
            )

            // Vehicle Type chip
            FilterChip(
                selected = truckType != null,
                onClick = { showTruckSheet = true },
                label = {
                    Text(if (truckType == null) stringResource(R.string.filter_truck_type_all) else (truckLabels[truckType] ?: truckType!!))
                },
            )

            // Sort chip
            val sortLabel = when (sortBy) {
                "price_desc" -> stringResource(R.string.pro_sort_opt_pay)
                "weight_asc" -> stringResource(R.string.pro_sort_opt_weight)
                else -> stringResource(R.string.pro_sort_opt_newest)
            }
            FilterChip(
                selected = sortBy != "newest",
                onClick = { showSortSheet = true },
                leadingIcon = { Icon(Icons.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(sortLabel) },
            )

            // Saved chip
            val savedCount = remember(bookmarkTick) { LoadPreferences.getBookmarkedLoads(context).size }
            FilterChip(
                selected = savedOnly,
                onClick = {
                    savedOnly = !savedOnly
                    loadFirstPage(showSpinner = false)
                },
                leadingIcon = {
                    Icon(
                        if (savedOnly) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        if (savedCount > 0) stringResource(R.string.saved_chip_count, savedCount).replace("★ ", "")
                        else stringResource(R.string.saved_chip).replace("★ ", ""),
                    )
                },
            )
        }

        // Main Feed with Pull-to-Refresh
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                isRefreshing = true
                fetchCounts()
                loadFirstPage(showSpinner = false)
            },
            modifier = Modifier.weight(1f),
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        repeat(4) { LoadCardPlaceholder() }
                    }
                }
                errorMessage != null || loads.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (savedOnly) Icons.Rounded.BookmarkBorder else Icons.Rounded.LocalShipping,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = errorMessage ?: stringResource(
                                    if (savedOnly) R.string.pro_saved_empty
                                    else if (originQuery.isNotBlank() || destQuery.isNotBlank() || truckType != null) R.string.filter_empty_results
                                    else R.string.marketplace_empty,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    if (savedOnly) {
                                        savedOnly = false
                                    } else if (originQuery.isNotBlank() || destQuery.isNotBlank() || truckType != null || myTruckActive) {
                                        originQuery = ""
                                        destQuery = ""
                                        truckType = null
                                        myTruckActive = false
                                        countryDirection = "both"
                                    }
                                    loadFirstPage()
                                },
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text(
                                    stringResource(
                                        if (errorMessage != null) R.string.retry else R.string.filter_clear,
                                    ),
                                )
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(loads, key = { _, item -> item.id }) { _, load ->
                            val isSaved = remember(bookmarkTick, load.id) { LoadPreferences.isBookmarked(context, load.id) }
                            val isCalled = remember(bookmarkTick, load.id) { LoadPreferences.isCalled(context, load.id) }
                            LoadCardItem(
                                load = load,
                                truckLabel = load.requiredTruckType?.let { truckLabels[it] ?: it },
                                isSaved = isSaved,
                                isCalled = isCalled,
                                onToggleSave = {
                                    LoadPreferences.toggleBookmark(context, load)
                                    bookmarkTick++
                                    if (savedOnly) loadFirstPage(showSpinner = false)
                                },
                                onContact = {
                                    LoadPreferences.markCalled(context, load.id)
                                    bookmarkTick++
                                    contactLoad = load
                                },
                                onClick = { onOpenDetail(load) },
                            )
                        }
                        if (isLoadingMore) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheets
    if (showCountrySheet) {
        CountryPickerBottomSheet(
            countryCounts = countryCounts,
            includeAllOption = true,
            onUseMyLocation = onRequestLocation,
            onSelect = { code ->
                if (code == null) {
                    allCountries = true
                } else {
                    LoadlyApplication.setBrowseCountry(context, code)
                    LoadlyApplication.updateCountryTopic(context, code)
                    browseCountry = code
                    allCountries = false
                }
                savedOnly = false
                loadFirstPage()
            },
            onDismiss = { showCountrySheet = false },
        )
    }

    if (showTruckSheet) {
        val options = remember(truckLabels) {
            val seen = mutableSetOf<String>()
            val list = mutableListOf<Pair<String?, String>>(null to context.getString(R.string.filter_truck_type_all))
            for ((k, v) in truckLabels) {
                if (seen.add(v)) list.add(k to v)
            }
            list
        }
        OptionPickerBottomSheet(
            title = stringResource(R.string.post_truck_type_label),
            options = options,
            selectedKey = truckType,
            onSelect = { key ->
                truckType = key
                myTruckActive = false
                savedOnly = false
                loadFirstPage()
            },
            onDismiss = { showTruckSheet = false },
        )
    }

    if (showSortSheet) {
        val sortOptions = listOf(
            "newest" to stringResource(R.string.pro_sort_opt_newest),
            "price_desc" to stringResource(R.string.pro_sort_opt_pay),
            "weight_asc" to stringResource(R.string.pro_sort_opt_weight),
        )
        OptionPickerBottomSheet(
            title = stringResource(R.string.pro_sort_title),
            options = sortOptions,
            selectedKey = sortBy,
            onSelect = { key ->
                sortBy = key ?: "newest"
                savedOnly = false
                loadFirstPage()
            },
            onDismiss = { showSortSheet = false },
        )
    }

    if (showDriverSheet) {
        DriverProfileBottomSheet(
            onSaved = {
                profileTick++
                myTruckActive = LoadlyApplication.getDriverTruckType(context) != null || LoadlyApplication.getDriverMaxWeight(context) > 0
                loadFirstPage()
            },
            onDismiss = { showDriverSheet = false },
        )
    }

    contactLoad?.let { load ->
        val info = remember(load.id) { ContactHelper.extract(load) }
        ContactActionBottomSheet(
            title = "${load.originCity} → ${load.destinationCity}",
            subtitle = info.companyName ?: load.shipperName,
            info = info,
            loadId = load.id,
            countryHint = load.originCountry,
            onDismiss = { contactLoad = null },
        )
    }
}

@Composable
private fun LoadCardItem(
    load: Load,
    truckLabel: String?,
    isSaved: Boolean,
    isCalled: Boolean,
    onToggleSave: () -> Unit,
    onContact: () -> Unit,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val isFresh = remember(load.createdAt) { FreightMetrics.isFresh(load.createdAt) }
    val relTime = remember(load.createdAt) { formatRelativeTime(load.createdAt) }
    val weightText = FreightMetrics.formatWeight(context, load).ifEmpty { "—" }
    val hasPrice = load.price != null && load.price > 0
    val priceText = remember(load.id) {
        if (hasPrice) FreightMetrics.formatPrice(context, load)
        else context.getString(R.string.negotiable)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Top badges + time + bookmark
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!truckLabel.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = truckLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
                if (isFresh) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.badge_fresh),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                }
                if (isCalled) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.badge_called),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (relTime.isNotEmpty()) {
                    Text(
                        text = relTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onToggleSave,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = null,
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Route Rail: Origin -> Destination
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary),
                    )
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(34.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = load.originCity?.ifBlank { "-" } ?: "-",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = load.originCountry?.ifBlank { "-" } ?: "-",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = load.destinationCity?.ifBlank { "-" } ?: "-",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = load.destinationCountry?.ifBlank { "-" } ?: "-",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            // Bottom row: Weight + Price + 1-tap Contact CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = weightText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = priceText,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (hasPrice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Button(
                    onClick = onContact,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.height(38.dp),
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.moving_contact), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun LoadCardPlaceholder() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(20.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

private fun formatRelativeTime(isoDate: String?): String {
    if (isoDate == null) return ""
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        val date = parser.parse(if (isoDate.length >= 19) isoDate.substring(0, 19) else isoDate) ?: return ""
        DateUtils.getRelativeTimeSpanString(date.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    } catch (_: Exception) {
        ""
    }
}

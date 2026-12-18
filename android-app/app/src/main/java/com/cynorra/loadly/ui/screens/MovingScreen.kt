package com.cynorra.loadly.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cynorra.loadly.*
import com.cynorra.loadly.R
import com.cynorra.loadly.model.Mover
import com.cynorra.loadly.model.MovingRequest
import com.cynorra.loadly.network.SupabaseClient
import com.cynorra.loadly.ui.components.ContactActionBottomSheet
import com.cynorra.loadly.ui.components.CountryPickerBottomSheet
import java.util.Locale

private data class MovingRow(
    val id: String,
    val title: String,
    val subtitle: String,
    val detail: String,
    val contact: String,
    val countryCode: String?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovingScreen(
    client: SupabaseClient,
    countryVersion: Int,
    reloadVersion: Int,
    onOpenPost: () -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var showMovers by remember { mutableStateOf(false) }
    var allCountries by remember { mutableStateOf(false) }
    var browseCountry by remember { mutableStateOf(LoadlyApplication.getBrowseCountry(context)) }
    var cityQuery by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<MovingRow>>(emptyList()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf(false) }

    var showCountrySheet by remember { mutableStateOf(false) }
    var activeContact by remember { mutableStateOf<MovingRow?>(null) }

    fun load() {
        isRefreshing = true
        hasError = false
        val country = if (allCountries) null else browseCountry
        val needle = cityQuery.trim().lowercase(Locale.getDefault())

        if (showMovers) {
            client.fetchMovers(country, cityQuery.trim(), 50, object : SupabaseClient.MoversCallback {
                override fun onSuccess(items: MutableList<Mover>) {
                    if (items.isEmpty() && !allCountries) {
                        allCountries = true
                        load()
                        return
                    }
                    isRefreshing = false
                    rows = items.map { m ->
                        MovingRow(
                            id = m.id ?: "${m.name}_${m.city}",
                            title = m.name + if (m.verified) context.getString(R.string.moving_verified) else "",
                            subtitle = context.getString(R.string.moving_place_format, m.city, Countries.displayName(m.country)),
                            detail = if (!m.serviceRegions.isNullOrBlank()) context.getString(R.string.moving_serves_detail, m.serviceRegions) else "",
                            contact = m.contact ?: "",
                            countryCode = m.country,
                        )
                    }
                }
                override fun onError(message: String?) {
                    isRefreshing = false
                    hasError = true
                    rows = emptyList()
                }
            })
        } else {
            client.fetchMovingRequests(country, 50, object : SupabaseClient.MovingCallback {
                override fun onSuccess(items: MutableList<MovingRequest>) {
                    val mapped = items.filter { r ->
                        needle.isEmpty() || "${r.originCity} ${r.destinationCity}".lowercase(Locale.getDefault()).contains(needle)
                    }.map { r ->
                        val cText = if (r.originCountry.equals(r.destinationCountry, ignoreCase = true)) {
                            Countries.displayName(r.originCountry)
                        } else {
                            "${Countries.displayName(r.originCountry)} → ${Countries.displayName(r.destinationCountry)}"
                        }
                        val details = buildList {
                            if (!r.moveDate.isNullOrBlank()) add(context.getString(R.string.moving_date_detail, r.moveDate))
                            if (!r.homeSize.isNullOrBlank()) add(context.getString(R.string.moving_home_size_detail, r.homeSize))
                            if (!r.itemsNote.isNullOrBlank()) add(r.itemsNote)
                        }.joinToString("\n")
                        MovingRow(
                            id = r.id ?: "${r.originCity}_${r.destinationCity}",
                            title = "${r.originCity} → ${r.destinationCity}",
                            subtitle = cText,
                            detail = details,
                            contact = r.contact ?: "",
                            countryCode = r.originCountry,
                        )
                    }
                    if (mapped.isEmpty() && !allCountries) {
                        allCountries = true
                        load()
                        return
                    }
                    isRefreshing = false
                    rows = mapped
                }
                override fun onError(message: String?) {
                    isRefreshing = false
                    hasError = true
                    rows = emptyList()
                }
            })
        }
    }

    LaunchedEffect(Unit) { load() }
    LaunchedEffect(countryVersion) {
        if (countryVersion > 0) {
            browseCountry = LoadlyApplication.getBrowseCountry(context)
            allCountries = false
            load()
        }
    }
    LaunchedEffect(reloadVersion) {
        if (reloadVersion > 0) load()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.moving_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = { showCountrySheet = true },
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                val label = if (allCountries) stringResource(R.string.scope_all_countries)
                else "${Countries.flagEmoji(browseCountry)} ${Countries.displayName(browseCountry)}".trim()
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Modern Segmented Toggle: Moving Requests | Movers
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            SegmentedButton(
                selected = !showMovers,
                onClick = {
                    if (showMovers) {
                        showMovers = false
                        load()
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) {
                Text(stringResource(R.string.moving_tab_requests))
            }
            SegmentedButton(
                selected = showMovers,
                onClick = {
                    if (!showMovers) {
                        showMovers = true
                        load()
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) {
                Text(stringResource(R.string.moving_tab_movers))
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = cityQuery,
            onValueChange = { cityQuery = it },
            placeholder = { Text(stringResource(R.string.moving_city_filter_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (cityQuery.isNotEmpty()) {
                    IconButton(onClick = { cityQuery = ""; load() }) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(); load() }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(10.dp))

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { load() },
            modifier = Modifier.weight(1f),
        ) {
            if (rows.isEmpty() && !isRefreshing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.HomeWork,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(
                                when {
                                    hasError -> R.string.moving_load_error
                                    showMovers -> R.string.moving_empty_movers
                                    else -> R.string.moving_empty_requests
                                },
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                when {
                                    hasError -> load()
                                    showMovers -> ContactHelper.sendEmail(context, "info@loadlyapp.com", context.getString(R.string.list_company_subject))
                                    else -> onOpenPost()
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(
                                stringResource(
                                    when {
                                        hasError -> R.string.retry
                                        showMovers -> R.string.more_list_company
                                        else -> R.string.moving_submit
                                    },
                                ),
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(rows, key = { it.id }) { row ->
                        Surface(
                            onClick = { activeContact = row },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(row.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                if (row.subtitle.isNotBlank()) {
                                    Text(row.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (row.detail.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(row.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = ContactHelper.maskContactPreview(row.contact),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = { activeContact = row },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.height(38.dp),
                                    ) {
                                        Text(stringResource(R.string.moving_contact))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCountrySheet) {
        CountryPickerBottomSheet(
            countryCounts = emptyMap(),
            includeAllOption = true,
            onUseMyLocation = null,
            onSelect = { code ->
                if (code == null) {
                    allCountries = true
                } else {
                    LoadlyApplication.setBrowseCountry(context, code)
                    LoadlyApplication.updateCountryTopic(context, code)
                    browseCountry = code
                    allCountries = false
                }
                load()
            },
            onDismiss = { showCountrySheet = false },
        )
    }

    activeContact?.let { row ->
        val info = remember(row.id) { ContactHelper.extractFromText(row.contact) }
        ContactActionBottomSheet(
            title = row.title,
            subtitle = row.subtitle,
            info = info,
            loadId = null,
            countryHint = row.countryCode,
            onDismiss = { activeContact = null },
        )
    }
}

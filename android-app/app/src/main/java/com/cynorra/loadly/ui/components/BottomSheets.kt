package com.cynorra.loadly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cynorra.loadly.*
import com.cynorra.loadly.R
import com.cynorra.loadly.model.Load
import java.util.Locale

/**
 * Modern Material 3 ModalBottomSheet for searching & picking a country
 * (shows GPS option, All Countries, active countries sorted by live load count, and full list).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryPickerBottomSheet(
    countryCounts: Map<String, Int>,
    includeAllOption: Boolean,
    onUseMyLocation: (() -> Unit)?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    data class CountryRow(val code: String, val flag: String, val name: String, val count: Int?, val searchKey: String)

    val allRows = remember(countryCounts) {
        val list = mutableListOf<CountryRow>()
        for ((code, count) in countryCounts) {
            val name = Countries.displayName(code)
            list.add(CountryRow(code, Countries.flagEmoji(code), name, count, "$name ${Countries.englishName(code)} $code".lowercase(Locale.getDefault())))
        }
        for (code in Countries.allCodes()) {
            if (countryCounts.containsKey(code)) continue
            val name = Countries.displayName(code)
            list.add(CountryRow(code, Countries.flagEmoji(code), name, null, "$name ${Countries.englishName(code)} $code".lowercase(Locale.getDefault())))
        }
        list
    }

    val filtered = remember(query, allRows) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) allRows else allRows.filter { it.searchKey.contains(q) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.scope_pick_country),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.country_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            ) {
                if (query.isBlank()) {
                    if (onUseMyLocation != null) {
                        item {
                            SheetActionRow(
                                icon = Icons.Rounded.MyLocation,
                                title = stringResource(R.string.location_use_mine).replace("📍 ", ""),
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    onDismiss()
                                    onUseMyLocation()
                                },
                            )
                        }
                    }
                    if (includeAllOption) {
                        item {
                            SheetActionRow(
                                icon = Icons.Rounded.Public,
                                title = stringResource(R.string.scope_all_countries),
                                tint = MaterialTheme.colorScheme.onSurface,
                                onClick = {
                                    onDismiss()
                                    onSelect(null)
                                },
                            )
                        }
                    }
                    item {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }

                items(filtered, key = { it.code }) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDismiss()
                                onSelect(row.code)
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (row.flag.isNotEmpty()) "${row.flag}  ${row.name}" else row.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (row.count != null) FontWeight.SemiBold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (row.count != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(
                                    text = row.count.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Modern Material 3 Contact Action Sheet for any Load or Moving listing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactActionBottomSheet(
    title: String,
    subtitle: String?,
    info: ContactHelper.ContactInfo,
    loadId: String?,
    countryHint: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val primaryCopy = info.primaryPhone() ?: info.primaryEmail()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.height(14.dp))

            info.phones.forEach { phone ->
                SheetActionRow(
                    icon = Icons.Rounded.Call,
                    title = stringResource(R.string.contact_action_call, phone),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        onDismiss()
                        ContactHelper.dialPhone(context, phone, phone)
                    },
                )
                SheetActionRow(
                    icon = Icons.Rounded.Chat,
                    title = stringResource(R.string.contact_action_whatsapp, phone),
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = {
                        onDismiss()
                        ContactHelper.openWhatsAppForRaw(context, phone, countryHint, title)
                    },
                )
                SheetActionRow(
                    icon = Icons.Rounded.Sms,
                    title = stringResource(R.string.contact_action_sms, phone),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        onDismiss()
                        ContactHelper.sendSms(context, ContactHelper.sanitizePhoneForDial(phone), title)
                    },
                )
            }

            info.emails.forEach { email ->
                SheetActionRow(
                    icon = Icons.Rounded.Email,
                    title = stringResource(R.string.contact_action_email, email),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        onDismiss()
                        ContactHelper.sendEmail(context, email, title)
                    },
                )
            }

            if (primaryCopy != null) {
                SheetActionRow(
                    icon = Icons.Rounded.ContentCopy,
                    title = stringResource(R.string.contact_action_copy, primaryCopy),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        onDismiss()
                        ContactHelper.copyToClipboard(context, primaryCopy)
                    },
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            SheetActionRow(
                icon = Icons.Rounded.Flag,
                title = stringResource(R.string.kvkk_report_remove_action),
                tint = MaterialTheme.colorScheme.error,
                onClick = {
                    onDismiss()
                    ContactHelper.requestKvkkTakedown(context, title, loadId, primaryCopy)
                },
            )
        }
    }
}

/** Generic single-select Material 3 Bottom Sheet (replaces legacy AlertDialog pickers). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionPickerBottomSheet(
    title: String,
    options: List<Pair<String?, String>>,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                items(options) { (key, label) ->
                    val isSelected = key == selectedKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surface,
                            )
                            .clickable {
                                onDismiss()
                                onSelect(key)
                            }
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Driver Truck Profile ("My Truck") Bottom Sheet so drivers filter matching loads in 1 tap. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriverProfileBottomSheet(
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val truckMap = remember { TruckTypes.loadLabels(context) }
    val uniqueTrucks = remember(truckMap) {
        val seen = mutableSetOf<String>()
        val list = mutableListOf<Pair<String?, String>>(null to context.getString(R.string.filter_truck_type_all))
        for ((k, v) in truckMap) {
            if (seen.add(v)) list.add(k to v)
        }
        list
    }

    var selectedTruck by remember { mutableStateOf(LoadlyApplication.getDriverTruckType(context)) }
    var homeCity by remember { mutableStateOf(LoadlyApplication.getDriverHomeCity(context) ?: "") }
    var maxWeight by remember {
        val w = LoadlyApplication.getDriverMaxWeight(context)
        mutableStateOf(if (w > 0) w.toInt().toString() else "")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(R.string.driver_profile_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.driver_profile_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.post_truck_type_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                uniqueTrucks.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedTruck == key,
                        onClick = { selectedTruck = key },
                        label = { Text(label) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = homeCity,
                    onValueChange = { homeCity = it },
                    label = { Text(stringResource(R.string.driver_home_city_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = maxWeight,
                    onValueChange = { maxWeight = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.filter_max_weight_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        LoadlyApplication.saveDriverProfile(context, null, null, 0.0)
                        onSaved()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text(stringResource(R.string.filter_clear))
                }
                Button(
                    onClick = {
                        val wt = maxWeight.toDoubleOrNull() ?: 0.0
                        LoadlyApplication.saveDriverProfile(context, selectedTruck, homeCity.trim(), wt)
                        onSaved()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text(stringResource(R.string.driver_profile_save))
                }
            }
        }
    }
}

/** Standalone Profit & Fuel Calculator Bottom Sheet (accessible from Menu anytime). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfitCalculatorBottomSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val country = LoadlyApplication.getBrowseCountry(context)
    val imperial = FreightMetrics.isImperial(country)
    val sym = FreightMetrics.currencySymbol(country)
    val unit = if (imperial) "mi" else "km"

    var pay by remember { mutableStateOf("") }
    var dist by remember { mutableStateOf("") }
    var deadhead by remember { mutableStateOf("") }
    var eff by remember { mutableStateOf(if (imperial) "6.5" else "3.5") }
    var fuel by remember { mutableStateOf(if (imperial) "3.85" else "45") }
    var resultText by remember { mutableStateOf<String?>(null) }
    var isProfit by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(if (imperial) R.string.pro_calc_title else R.string.pro_calc_title_metric),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pay,
                    onValueChange = { pay = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("${stringResource(R.string.pro_calc_pay_hint)} ($sym)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = dist,
                    onValueChange = { dist = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(stringResource(if (imperial) R.string.pro_calc_miles_hint else R.string.pro_calc_km_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = deadhead,
                    onValueChange = { deadhead = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(stringResource(R.string.pro_calc_deadhead_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = eff,
                    onValueChange = { eff = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(if (imperial) "MPG" else "km/L") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = fuel,
                    onValueChange = { fuel = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(stringResource(R.string.pro_calc_fuel_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    val p = pay.toDoubleOrNull()
                    val d = dist.toDoubleOrNull()
                    if (p != null && d != null && d > 0) {
                        val dh = deadhead.toDoubleOrNull() ?: 0.0
                        val ef = eff.toDoubleOrNull() ?: if (imperial) 6.5 else 3.5
                        val fp = fuel.toDoubleOrNull() ?: if (imperial) 3.85 else 45.0
                        val r = FreightMetrics.calculateProfit(p, d, dh, ef, fp)
                        isProfit = r.netProfit >= 0
                        resultText = context.getString(
                            R.string.pro_calc_result,
                            sym,
                            String.format(Locale.getDefault(), "%.2f", r.grossPerUnit),
                            unit,
                            String.format(Locale.getDefault(), "%,.0f", r.fuelCost),
                            String.format(Locale.getDefault(), "%,.0f", r.netProfit),
                            String.format(Locale.getDefault(), "%.2f", r.netPerUnit),
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Text(stringResource(R.string.pro_calc_run))
            }

            if (resultText != null) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    color = if (isProfit) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = resultText!!,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isProfit) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun SheetActionRow(
    icon: ImageVector,
    title: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

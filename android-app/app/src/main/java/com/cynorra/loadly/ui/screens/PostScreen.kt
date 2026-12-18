package com.cynorra.loadly.ui.screens

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cynorra.loadly.*
import com.cynorra.loadly.R
import com.cynorra.loadly.model.Load
import com.cynorra.loadly.network.SupabaseClient
import com.cynorra.loadly.ui.components.CountryPickerBottomSheet
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PostScreen(
    client: SupabaseClient,
    onPostedFreight: () -> Unit,
    onPostedMoving: () -> Unit,
) {
    val context = LocalContext.current

    // 0 = Freight Load, 1 = Empty Truck, 2 = Home Moving
    var mode by remember { mutableIntStateOf(0) }
    var originCountry by remember { mutableStateOf(LoadlyApplication.getBrowseCountry(context)) }
    var destCountry by remember { mutableStateOf(LoadlyApplication.getBrowseCountry(context)) }
    var originCity by remember { mutableStateOf(LoadlyApplication.getLastCity(context) ?: "") }
    var destCity by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }

    val truckLabels = remember { TruckTypes.loadLabels(context) }
    val uniqueTrucks = remember(truckLabels) {
        val seen = mutableSetOf<String>()
        val list = mutableListOf<Pair<String, String>>()
        for ((k, v) in truckLabels) {
            if (seen.add(v)) list.add(k to v)
        }
        list
    }
    var selectedTruck by remember { mutableStateOf(uniqueTrucks.firstOrNull()?.first ?: "tir") }

    val moveSizes = remember { context.resources.getStringArray(R.array.move_sizes).toList() }
    var selectedHomeSize by remember { mutableStateOf<String?>(null) }
    var moveDateIso by remember { mutableStateOf<String?>(null) }
    var moveDateDisplay by remember { mutableStateOf("") }

    var pickingOriginCountry by remember { mutableStateOf(false) }
    var pickingDestCountry by remember { mutableStateOf(false) }
    var showMyListingsSheet by remember { mutableStateOf(false) }
    var myListings by remember { mutableStateOf<List<Load>>(emptyList()) }
    var myListingsLoading by remember { mutableStateOf(false) }

    fun loadMyListings() {
        myListingsLoading = true
        val token = LoadlyApplication.getOrCreateDeviceToken(context)
        client.fetchMyPostedLoads(token, object : SupabaseClient.ListCallback {
            override fun onSuccess(result: MutableList<Load>) {
                myListingsLoading = false
                myListings = result
            }
            override fun onError(message: String?) {
                myListingsLoading = false
                myListings = emptyList()
            }
        })
    }

    fun submit() {
        val from = originCity.trim()
        val to = destCity.trim()
        val contact = phone.trim()
        if (from.isEmpty() || to.isEmpty() || contact.isEmpty()) {
            Toast.makeText(context, R.string.moving_required, Toast.LENGTH_LONG).show()
            return
        }
        if (contact.filter { it.isDigit() }.length < 7) {
            Toast.makeText(context, R.string.post_invalid_phone, Toast.LENGTH_LONG).show()
            return
        }
        if (!consent) {
            Toast.makeText(context, R.string.moving_kvkk_consent_required, Toast.LENGTH_LONG).show()
            return
        }

        isSubmitting = true
        if (mode == 2) {
            val body = JSONObject().apply {
                put("origin_country", originCountry)
                put("origin_city", from)
                put("destination_country", destCountry)
                put("destination_city", to)
                put("contact", contact)
                if (moveDateIso != null) put("move_date", moveDateIso)
                if (selectedHomeSize != null) put("home_size", selectedHomeSize)
                if (note.isNotBlank()) put("items_note", note.trim())
            }
            client.postMovingRequest(body, object : SupabaseClient.PostCallback {
                override fun onSuccess() {
                    isSubmitting = false
                    Toast.makeText(context, R.string.moving_posted, Toast.LENGTH_LONG).show()
                    destCity = ""
                    note = ""
                    selectedHomeSize = null
                    moveDateIso = null
                    moveDateDisplay = ""
                    consent = false
                    onPostedMoving()
                }
                override fun onError(message: String?) {
                    isSubmitting = false
                    Toast.makeText(context, R.string.moving_post_error, Toast.LENGTH_LONG).show()
                }
            })
        } else {
            val body = JSONObject().apply {
                put("originCountry", originCountry)
                put("originCity", from)
                put("destinationCountry", destCountry)
                put("destinationCity", to)
                put("truckType", selectedTruck)
                put("weightTon", weight.toDoubleOrNull() ?: 20.0)
                price.toDoubleOrNull()?.takeIf { it > 0 }?.let { put("price", it) }
                if (company.isNotBlank()) put("companyName", company.trim())
                put("contact", contact)
                if (note.isNotBlank()) put("description", note.trim())
                put("listingKind", if (mode == 1) "empty_truck" else "freight_load")
                put("deviceToken", LoadlyApplication.getOrCreateDeviceToken(context))
            }
            client.postFreightLoad(body, object : SupabaseClient.PostCallback {
                override fun onSuccess() {
                    isSubmitting = false
                    Toast.makeText(context, R.string.pro_post_success, Toast.LENGTH_LONG).show()
                    destCity = ""
                    price = ""
                    note = ""
                    consent = false
                    onPostedFreight()
                }
                override fun onError(message: String?) {
                    isSubmitting = false
                    Toast.makeText(context, R.string.pro_post_error, Toast.LENGTH_LONG).show()
                }
            })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header + My Listings button
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.post_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = {
                    showMyListingsSheet = true
                    loadMyListings()
                },
                shape = RoundedCornerShape(999.dp),
            ) {
                Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.post_my_listings))
            }
        }

        Text(
            text = stringResource(R.string.post_subtitle_v4),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // 3-Mode Material 3 Segmented Selector
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val labels = listOf(
                stringResource(R.string.post_mode_freight),
                stringResource(R.string.post_mode_empty_truck),
                stringResource(R.string.post_mode_moving),
            )
            labels.forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = mode == idx,
                    onClick = { mode = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, labels.size),
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        // Route Section Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AssistChip(
                    onClick = { pickingOriginCountry = true },
                    label = {
                        Text(
                            stringResource(
                                R.string.moving_origin_country,
                                "${Countries.flagEmoji(originCountry)} ${Countries.displayName(originCountry)}".trim(),
                            ),
                        )
                    },
                    trailingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                OutlinedTextField(
                    value = originCity,
                    onValueChange = { originCity = it },
                    label = { Text(stringResource(R.string.moving_origin_city)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                AssistChip(
                    onClick = { pickingDestCountry = true },
                    label = {
                        Text(
                            stringResource(
                                R.string.moving_dest_country,
                                "${Countries.flagEmoji(destCountry)} ${Countries.displayName(destCountry)}".trim(),
                            ),
                        )
                    },
                    trailingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                OutlinedTextField(
                    value = destCity,
                    onValueChange = { destCity = it },
                    label = { Text(stringResource(R.string.moving_dest_city)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Freight / Empty Truck fields OR Home Moving fields
        if (mode != 2) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.post_truck_type_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = weight,
                            onValueChange = { weight = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text(stringResource(R.string.pro_post_weight_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = price,
                            onValueChange = { price = it.filter { c -> c.isDigit() } },
                            label = { Text(stringResource(R.string.pro_post_rate_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = company,
                        onValueChange = { company = it },
                        label = { Text(stringResource(R.string.post_company_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val now = Calendar.getInstance()
                            val dlg = DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    moveDateIso = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                    moveDateDisplay = DateFormat.getDateInstance().format(GregorianCalendar(y, m, d).time)
                                },
                                now.get(Calendar.YEAR),
                                now.get(Calendar.MONTH),
                                now.get(Calendar.DAY_OF_MONTH),
                            )
                            dlg.datePicker.minDate = now.timeInMillis - 1000
                            dlg.show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(moveDateDisplay.ifBlank { stringResource(R.string.moving_date) })
                    }
                    Text(
                        text = stringResource(R.string.post_size_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        moveSizes.forEach { sz ->
                            FilterChip(
                                selected = selectedHomeSize == sz,
                                onClick = { selectedHomeSize = if (selectedHomeSize == sz) null else sz },
                                label = { Text(sz) },
                            )
                        }
                    }
                }
            }
        }

        // Contact & Consent Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.post_note_hint)) },
                    minLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(stringResource(R.string.post_phone_label)) },
                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { consent = !consent },
                ) {
                    Checkbox(checked = consent, onCheckedChange = { consent = it })
                    Text(
                        text = stringResource(R.string.moving_kvkk_consent_checkbox),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { ContactHelper.openPrivacyPolicy(context) }) {
                    Text(stringResource(R.string.moving_kvkk_link_label), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Button(
            onClick = { submit() },
            enabled = !isSubmitting,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Text(
                    text = stringResource(
                        when (mode) {
                            1 -> R.string.post_submit_empty_truck
                            2 -> R.string.moving_submit
                            else -> R.string.post_submit_freight
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (pickingOriginCountry) {
        CountryPickerBottomSheet(
            countryCounts = emptyMap(),
            includeAllOption = false,
            onUseMyLocation = null,
            onSelect = { code -> if (code != null) originCountry = code },
            onDismiss = { pickingOriginCountry = false },
        )
    }

    if (pickingDestCountry) {
        CountryPickerBottomSheet(
            countryCounts = emptyMap(),
            includeAllOption = false,
            onUseMyLocation = null,
            onSelect = { code -> if (code != null) destCountry = code },
            onDismiss = { pickingDestCountry = false },
        )
    }

    if (showMyListingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMyListingsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
            ) {
                Text(stringResource(R.string.post_my_listings), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                when {
                    myListingsLoading -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    myListings.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.post_my_listings_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.heightIn(max = 360.dp),
                        ) {
                            items(myListings, key = { it.id }) { item ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${item.originCity} → ${item.destinationCity}", style = MaterialTheme.typography.titleMedium)
                                            Text(item.title ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(
                                            onClick = {
                                                val token = LoadlyApplication.getOrCreateDeviceToken(context)
                                                client.deleteMyPostedLoad(item.id, token, object : SupabaseClient.PostCallback {
                                                    override fun onSuccess() {
                                                        Toast.makeText(context, R.string.post_closed_toast, Toast.LENGTH_SHORT).show()
                                                        myListings = myListings.filterNot { it.id == item.id }
                                                        onPostedFreight()
                                                    }
                                                    override fun onError(message: String?) {
                                                        Toast.makeText(context, R.string.pro_post_error, Toast.LENGTH_SHORT).show()
                                                    }
                                                })
                                            },
                                        ) {
                                            Text(stringResource(R.string.post_close_confirm_btn), color = MaterialTheme.colorScheme.error)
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

package com.cynorra.loadly.ui.screens

import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cynorra.loadly.*
import com.cynorra.loadly.R
import com.cynorra.loadly.model.Load
import com.cynorra.loadly.network.SupabaseClient
import com.cynorra.loadly.LoadDetailActivity
import com.cynorra.loadly.ui.components.ContactActionBottomSheet
import com.cynorra.loadly.ui.theme.AdMobBannerBar
import java.text.SimpleDateFormat
import java.util.Locale

private const val DETAIL_BANNER_AD_UNIT = "ca-app-pub-4674211063760769/5683526302"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadDetailScreen(
    loadId: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val client = remember { SupabaseClient() }

    var load by remember { mutableStateOf<Load?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var isSaved by remember { mutableStateOf(false) }
    var showContactSheet by remember { mutableStateOf(false) }

    var distEtaLabel by remember { mutableStateOf<String?>(null) }
    var calcPay by remember { mutableStateOf("") }
    var calcDist by remember { mutableStateOf("") }
    var calcDeadhead by remember { mutableStateOf("") }
    var calcEff by remember { mutableStateOf("3.5") }
    var calcFuel by remember { mutableStateOf("45") }
    var calcFees by remember { mutableStateOf("") }
    val fuelPrefs = remember {context.getSharedPreferences("fuel_profile",0)}


    fun fetch() {
        if (loadId.isNullOrBlank()) {
            isLoading = false
            errorRes = R.string.load_not_found
            return
        }
        isLoading = true
        errorRes = null
        client.fetchLoad(loadId, object : SupabaseClient.DetailCallback {
            override fun onSuccess(result: Load) {
                isLoading = false
                load = result
                isSaved = LoadPreferences.isBookmarked(context, result.id)
                val imperial = FreightMetrics.isImperial(result.originCountry)
                calcEff = fuelPrefs.getString("eff-$imperial",if (imperial) "6.5" else "3.5").orEmpty()
                calcFuel = fuelPrefs.getString("fuel-"+result.originCountry,"").orEmpty()
                if (result.price != null && result.price > 0) {
                    calcPay = result.price.toString()
                }
                GeoCoordResolver.resolveAsync(
                    context,
                    result.originCity, result.originCountry,
                    result.destinationCity, result.destinationCountry,
                ) { o, d ->
                    val known = GeoCoordResolver.isCityKnown(result.originCity, result.originCountry) &&
                        GeoCoordResolver.isCityKnown(result.destinationCity, result.destinationCountry)
                    if (known) {
                        val eta = GeoCoordResolver.formatDistanceAndEta(o, d, imperial)
                        if (eta.isNotEmpty()) distEtaLabel = eta
                        val est = GeoCoordResolver.estimateRoadDistance(o, d, imperial)
                        if (est > 0 && calcDist.isBlank()) calcDist = est.toString()
                    }
                }
            }

            override fun onError(message: String?) {
                isLoading = false
                errorRes = if (message == "not_found") R.string.load_not_found else R.string.load_detail_load_error
            }
        })
    }

    LaunchedEffect(loadId) { fetch() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.load_detail_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    load?.let { item ->
                        IconButton(onClick = {
                            isSaved = LoadPreferences.toggleBookmark(context, item)
                        }) {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = null,
                                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = {
                            val shareText = context.getString(
                                R.string.share_load_text,
                                item.originCity, item.destinationCity,
                                "https://play.google.com/store/apps/details?id=app.yukbul.android",
                            )
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(send, context.getString(R.string.share_load)))
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share_load))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding()) {
                AdMobBannerBar(adUnitId = DETAIL_BANNER_AD_UNIT)
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            errorRes != null || load == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(errorRes ?: R.string.load_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { fetch() }, shape = RoundedCornerShape(14.dp)) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
            }
            else -> {
                val item = load!!
                val info = remember(item.id) { ContactHelper.extract(item) }
                val imperial = FreightMetrics.isImperial(item.originCountry)
                val sym = FreightMetrics.currencySymbol(item.originCountry)
                val unit = if (imperial) "mi" else "km"
                val truckLabels = remember { TruckTypes.loadLabels(context) }
                val truckLabel = item.requiredTruckType?.let { truckLabels[it] ?: it }
                val weightLabel = FreightMetrics.formatWeight(context, item)
                val dateLabel = remember(item.createdAt) { formatDetailDate(context, item.createdAt) }
                val usLane = FreightMetrics.isUnitedStates(item.originCountry) || FreightMetrics.isUnitedStates(item.destinationCountry)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Clean Route Summary Card (replaces legacy dark RouteMapView)
                    Surface(
                        onClick = { openGoogleMaps(context, item) },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(11.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
                                    Box(Modifier.width(2.dp).height(34.dp).background(MaterialTheme.colorScheme.outlineVariant))
                                    Box(Modifier.size(11.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.originCity ?: "-", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                                    Text(item.originCountry ?: "-", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(10.dp))
                                    Text(item.destinationCity ?: "-", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                                    Text(item.destinationCountry ?: "-", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val priceStr = if (item.price != null && item.price > 0) {
                                        FreightMetrics.formatPrice(context, item)
                                    } else {
                                        stringResource(R.string.negotiable)
                                    }
                                    Text(
                                        text = priceStr,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (!distEtaLabel.isNullOrBlank()) {
                                        Text(
                                            text = distEtaLabel!!,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { openGoogleMaps(context, item) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.route_map_open_maps))
                                }
                            }
                        }
                    }

                    // Direct Contact Hub Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            val shipperDisplay = buildString {
                                append(info.companyName?.takeIf { it.isNotBlank() } ?: item.shipperName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.app_name))
                                info.maskedContactPerson()?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                                if (item.shipperVerified) append(" ✓")
                            }
                            Text(
                                text = stringResource(R.string.shipper_detail, shipperDisplay),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val phone = info.primaryPhone()
                            val email = info.primaryEmail()
                            val maskedPreview = listOfNotNull(
                                phone?.let { ContactHelper.maskContactPreview(it) },
                                email?.let { ContactHelper.maskContactPreview(it) },
                            ).joinToString("  •  ")
                            if (maskedPreview.isNotBlank()) {
                                Text(
                                    text = maskedPreview,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        LoadPreferences.markCalled(context, item.id)
                                        when {
                                            phone != null -> ContactHelper.dialPhone(context, phone, phone)
                                            email != null -> ContactHelper.sendEmail(context, email, item.title)
                                            else -> showContactSheet = true
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(
                                            when {
                                                phone != null -> R.string.call_shipper
                                                email != null -> R.string.email_shipper
                                                else -> R.string.moving_contact
                                            },
                                        ),
                                        maxLines = 1,
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        LoadPreferences.markCalled(context, item.id)
                                        showContactSheet = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.contact_options_btn), maxLines = 1)
                                }
                            }
                        }
                    }

                    // Quick Action Row: FMCSA (US only) + Mark Taken
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (usLane) {
                            OutlinedButton(
                                onClick = {
                                    val bid = FreightMetrics.extractBrokerId(item)
                                    val url = if (bid != null) {
                                        val param = if (bid.type == "MC") "MC_MX" else "USDOT"
                                        "https://safer.fmcsa.dot.gov/query.asp?searchtype=ANY&query_type=queryCarrierSnapshot&query_param=$param&query_string=${Uri.encode(bid.number)}"
                                    } else {
                                        val name = item.shipperName?.takeIf { it.isNotBlank() } ?: item.title ?: ""
                                        "https://safer.fmcsa.dot.gov/query.asp?searchtype=ANY&query_type=queryCarrierSnapshot&query_param=NAME&query_string=${Uri.encode(name)}"
                                    }
                                    ContactHelper.openUrl(context, url)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pro_action_verify_mc))
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                LoadPreferences.markTaken(context, item.id)
                                Toast.makeText(context, R.string.pro_hidden_from_feed, Toast.LENGTH_SHORT).show()
                                onBack()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.pro_action_taken))
                        }
                    }

                    if (!item.originCity.isNullOrBlank() && !item.destinationCity.isNullOrBlank()) {
                        ReturnLoads(item,client)
                    }

                    // Interactive Profit & Rate/km-mi Calculator Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(if (imperial) R.string.pro_calc_title else R.string.pro_calc_title_metric),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = calcPay,
                                    onValueChange = { calcPay = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text("${stringResource(R.string.pro_calc_pay_hint)} ($sym)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = calcDist,
                                    onValueChange = { calcDist = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text(stringResource(if (imperial) R.string.pro_calc_miles_hint else R.string.pro_calc_km_hint)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = calcDeadhead,
                                    onValueChange = { calcDeadhead = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text(stringResource(R.string.pro_calc_deadhead_hint)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = calcEff,
                                    onValueChange = { calcEff = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text(if (imperial) "MPG" else "km/L") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = calcFuel,
                                    onValueChange = { calcFuel = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' } },
                                    label = { Text(stringResource(R.string.pro_calc_fuel_hint)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            OutlinedTextField(calcFees, {calcFees=it.replace(',', '.')},
                                label={Text(stringResource(R.string.watch_fees)+" ("+sym+")")},singleLine=true,
                                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
                            val eff=calcEff.toDoubleOrNull() ?: 0.0
                            val fuelPrice=calcFuel.toDoubleOrNull() ?: 0.0
                            val pay=calcPay.toDoubleOrNull()
                            val loaded=calcDist.toDoubleOrNull() ?: 0.0
                            val emptyKm=calcDeadhead.ifBlank {"0"}.toDoubleOrNull()
                            val fees=calcFees.ifBlank {"0"}.toDoubleOrNull()
                            val validFuel=eff in 0.5..500.0 && fuelPrice in 0.001..1000000.0
                            TextButton(enabled=validFuel,onClick={
                                fuelPrefs.edit().putString("eff-$imperial",calcEff).putString("fuel-"+item.originCountry,calcFuel).apply()
                                Toast.makeText(context,R.string.watch_saved,Toast.LENGTH_SHORT).show()
                            }) {Text(stringResource(R.string.watch_save))}
                            val result=if(validFuel && pay!=null && pay.isFinite() && loaded in 0.01..100000.0 &&
                                emptyKm!=null && emptyKm in 0.0..100000.0 && fees!=null && fees in 0.0..1e12)
                                FreightMetrics.calculateProfit(pay,loaded,emptyKm,eff,fuelPrice) else null
                            val net=(result?.netProfit ?: 0.0)-(fees ?: 0.0)
                            val calcPositive=net>=0
                            val calcResult=result?.let {r ->
                                context.getString(R.string.pro_calc_result,sym,
                                    String.format(Locale.getDefault(),"%.2f",r.grossPerUnit),unit,
                                    String.format(Locale.getDefault(),"%,.0f",r.fuelCost),
                                    String.format(Locale.getDefault(),"%,.0f",net),
                                    String.format(Locale.getDefault(),"%.2f",net/r.totalDistance))
                            }
                            if (calcResult != null) {
                                Surface(
                                    color = if (calcPositive) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = calcResult,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (calcPositive) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Cargo & Listing Details Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = item.title ?: "",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!truckLabel.isNullOrBlank()) {
                                    AssistChip(onClick = {}, label = { Text(truckLabel) })
                                }
                                if (weightLabel.isNotEmpty()) AssistChip(onClick = {}, label = { Text(weightLabel) })
                            }
                            if (!dateLabel.isNullOrBlank()) {
                                Text(
                                    text = stringResource(R.string.listed_date_detail, dateLabel),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!item.description.isNullOrBlank()) {
                                Text(
                                    text = ContactHelper.sanitizeDescriptionForDisplay(item.description),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    // KVKK / GDPR Report & Takedown
                    TextButton(
                        onClick = {
                            ContactHelper.requestKvkkTakedown(context, item.title, item.id, info.primaryPhone() ?: info.primaryEmail())
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.kvkk_report_remove_action), color = MaterialTheme.colorScheme.error)
                    }

                    Spacer(Modifier.height(12.dp))
                }

                if (showContactSheet) {
                    ContactActionBottomSheet(
                        title = "${item.originCity} → ${item.destinationCity}",
                        subtitle = info.companyName ?: item.shipperName,
                        info = info,
                        loadId = item.id,
                        countryHint = item.originCountry,
                        onDismiss = { showContactSheet = false },
                    )
                }
            }
        }
    }
}

private fun openGoogleMaps(context: android.content.Context, load: Load) {
    val orig = load.originCity ?: ""
    val dest = load.destinationCity ?: ""
    val url = "https://www.google.com/maps/dir/?api=1&origin=${Uri.encode(orig)}&destination=${Uri.encode(dest)}&travelmode=driving"
    ContactHelper.openUrl(context, url)
}

private fun formatDetailDate(context: android.content.Context, isoDate: String?): String? {
    if (isoDate == null) return null
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        val d = parser.parse(if (isoDate.length >= 19) isoDate.substring(0, 19) else isoDate) ?: return null
        DateFormat.getDateFormat(context).format(d)
    } catch (_: Exception) {
        null
    }
}


@Composable
private fun ReturnLoads(item: Load, client: SupabaseClient) {
    val context = LocalContext.current
    var showing by remember(item.id) { mutableStateOf(false) }
    OutlinedButton(onClick = { showing = true },modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.watch_return)+" · "+item.destinationCity+" → "+item.originCity)
    }
    if (!showing) return
    var rows by remember {mutableStateOf<List<Load>?>(null)}
    var failed by remember {mutableStateOf(false)}
    LaunchedEffect(item.id) {
        val filter = SupabaseClient.Filter().apply {
            originCity = item.destinationCity
            destinationCity = item.originCity
        }
        client.fetchActiveLoads(50,filter,object:SupabaseClient.ListCallback {
            override fun onSuccess(result:MutableList<Load>) {
                rows = result.filter {it.id != item.id && it.loadType != "empty_truck" && !LoadPreferences.isTaken(context,it.id)}
            }
            override fun onError(message:String?) { failed = true }
        })
    }
    AlertDialog(onDismissRequest = {showing=false},
        title = {Text(item.destinationCity+" → "+item.originCity)},
        text = {
            when {
                failed -> Text(stringResource(R.string.watch_failed))
                rows == null -> CircularProgressIndicator()
                rows.isNullOrEmpty() -> Text(stringResource(R.string.filter_empty_results))
                else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=380.dp)) {
                    items(rows.orEmpty().size) {index ->
                        val row = rows.orEmpty()[index]
                        TextButton(onClick={
                            showing=false
                            context.startActivity(android.content.Intent(context,LoadDetailActivity::class.java)
                                .putExtra(LoadDetailActivity.EXTRA_LOAD_ID,row.id))
                        }) {
                            Text(listOfNotNull(row.title,row.requiredTruckType,row.price?.let {FreightMetrics.currencySymbol(row.originCountry)+it.toString()}).joinToString(" · "))
                        }
                    }
                }
            }
        },confirmButton = {TextButton(onClick={showing=false}){Text(stringResource(android.R.string.ok))}})
}

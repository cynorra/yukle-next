package com.cynorra.loadly.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.LocaleListCompat
import com.cynorra.loadly.*
import com.cynorra.loadly.R
import com.cynorra.loadly.ui.components.CountryPickerBottomSheet
import com.cynorra.loadly.ui.components.DriverProfileBottomSheet
import com.cynorra.loadly.ui.components.OptionPickerBottomSheet
import com.cynorra.loadly.ui.components.ProfitCalculatorBottomSheet
import java.util.Locale

private const val SUPPORT_EMAIL = "info@loadlyapp.com"

@Composable
fun MenuScreen(
    themeMode: String,
    onThemeModeChanged: (String) -> Unit,
    onCountryChanged: () -> Unit,
    onOpenSaved: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var notifEnabled by remember {
        mutableStateOf(
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                LoadlyApplication.isPushEnabled(context),
        )
    }
    var browseCountry by remember { mutableStateOf(LoadlyApplication.getBrowseCountry(context)) }
    var profileTick by remember { mutableIntStateOf(0) }

    var showCountrySheet by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showDriverSheet by remember { mutableStateOf(false) }
    var showCalcSheet by remember { mutableStateOf(false) }

    val adPrivacyRequired = remember(activity) {
        activity != null && AdsHelper.isPrivacyOptionsRequired(activity)
    }

    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "5.0"
        } catch (_: Exception) {
            "5.0"
        }
    }

    val langOptions = listOf(
        "" to stringResource(R.string.more_language_system),
        "tr" to "Türkçe",
        "en" to "English",
        "de" to "Deutsch",
        "ro" to "Română",
        "ru" to "Русский",
        "uk" to "Українська",
        "it" to "Italiano",
        "ar" to "العربية",
    )
    val currentLangTag = remember {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) "" else locales.toLanguageTags().lowercase(Locale.US).substringBefore("-")
    }
    val currentLangLabel = langOptions.firstOrNull { it.first == currentLangTag }?.second
        ?: stringResource(R.string.more_language_system)

    val themeLabel = when (themeMode) {
        "dark" -> stringResource(R.string.more_theme_dark)
        "light" -> stringResource(R.string.more_theme_light)
        else -> stringResource(R.string.more_theme_system)
    }

    val driverSummary = remember(profileTick) {
        val truck = LoadlyApplication.getDriverTruckType(context)
        val city = LoadlyApplication.getDriverHomeCity(context)
        val truckMap = TruckTypes.loadLabels(context)
        listOfNotNull(
            truck?.let { truckMap[it] ?: it },
            city?.takeIf { it.isNotBlank() },
        ).joinToString(" • ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_more),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        // Driver Tools Group
        MenuCardGroup {
            MenuRowItem(
                icon = Icons.Rounded.LocalShipping,
                title = stringResource(R.string.driver_profile_title),
                subtitle = driverSummary.ifBlank { stringResource(R.string.driver_profile_subtitle) },
                onClick = { showDriverSheet = true },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.Calculate,
                title = stringResource(R.string.more_calculator),
                onClick = { showCalcSheet = true },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.Bookmark,
                title = stringResource(R.string.more_saved),
                onClick = onOpenSaved,
            )
        }

        // Preferences Group (Theme, Language, Country, Notifications)
        MenuCardGroup {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.more_notifications),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = notifEnabled,
                    onCheckedChange = { on ->
                        if (on && !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                            notifEnabled = false
                            Toast.makeText(context, R.string.more_notifications_os_blocked, Toast.LENGTH_LONG).show()
                            try {
                                val intent = Intent().apply {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        action = Settings.ACTION_APP_NOTIFICATION_SETTINGS
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    } else {
                                        action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        } else {
                            notifEnabled = on
                            LoadlyApplication.setPushEnabled(context, on)
                            Toast.makeText(
                                context,
                                if (on) R.string.notifications_enabled_toast else R.string.notifications_disabled_toast,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.Public,
                title = stringResource(
                    R.string.more_country,
                    "${Countries.flagEmoji(browseCountry)} ${Countries.displayName(browseCountry)}".trim(),
                ),
                onClick = { showCountrySheet = true },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.Translate,
                title = stringResource(R.string.more_language, currentLangLabel),
                onClick = { showLanguageSheet = true },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.DarkMode,
                title = stringResource(R.string.more_theme, themeLabel),
                onClick = { showThemeSheet = true },
            )
        }

        // Legal, Support & Play Policy Compliance Group
        MenuCardGroup {
            MenuRowItem(
                icon = Icons.Rounded.Business,
                title = stringResource(R.string.more_list_company),
                onClick = { ContactHelper.sendEmail(context, SUPPORT_EMAIL, context.getString(R.string.list_company_subject)) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.SupportAgent,
                title = stringResource(R.string.more_support),
                onClick = { ContactHelper.sendEmail(context, SUPPORT_EMAIL, "") },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.DeleteOutline,
                title = stringResource(R.string.kvkk_report_remove_action),
                onClick = { ContactHelper.requestKvkkTakedown(context, null, null, null) },
            )
            if (adPrivacyRequired && activity != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MenuRowItem(
                    icon = Icons.Rounded.PrivacyTip,
                    title = stringResource(R.string.more_ad_privacy),
                    onClick = { AdsHelper.showPrivacyOptionsForm(activity, null) },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.Policy,
                title = stringResource(R.string.moving_kvkk_link_label),
                onClick = { ContactHelper.openPrivacyPolicy(context) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MenuRowItem(
                icon = Icons.Rounded.Description,
                title = stringResource(R.string.more_terms),
                onClick = { ContactHelper.openTermsOfService(context) },
            )
        }

        Text(
            text = stringResource(R.string.more_version, versionName),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = 8.dp),
        )
    }

    if (showCountrySheet) {
        CountryPickerBottomSheet(
            countryCounts = emptyMap(),
            includeAllOption = false,
            onUseMyLocation = null,
            onSelect = { code ->
                if (code != null) {
                    LoadlyApplication.setBrowseCountry(context, code)
                    LoadlyApplication.updateCountryTopic(context, code)
                    browseCountry = code
                    onCountryChanged()
                }
            },
            onDismiss = { showCountrySheet = false },
        )
    }

    if (showLanguageSheet) {
        OptionPickerBottomSheet(
            title = stringResource(R.string.more_language_pick_title),
            options = langOptions,
            selectedKey = currentLangTag,
            onSelect = { tag ->
                val locales = if (tag.isNullOrEmpty()) LocaleListCompat.getEmptyLocaleList()
                else LocaleListCompat.forLanguageTags(tag)
                AppCompatDelegate.setApplicationLocales(locales)
            },
            onDismiss = { showLanguageSheet = false },
        )
    }

    if (showThemeSheet) {
        val themeOptions = listOf(
            "system" to stringResource(R.string.more_theme_system),
            "dark" to stringResource(R.string.more_theme_dark),
            "light" to stringResource(R.string.more_theme_light),
        )
        OptionPickerBottomSheet(
            title = stringResource(R.string.more_theme_pick_title),
            options = themeOptions,
            selectedKey = themeMode,
            onSelect = { mode ->
                val chosen = mode ?: "system"
                LoadlyApplication.setThemeMode(context, chosen)
                onThemeModeChanged(chosen)
            },
            onDismiss = { showThemeSheet = false },
        )
    }

    if (showDriverSheet) {
        DriverProfileBottomSheet(
            onSaved = { profileTick++ },
            onDismiss = { showDriverSheet = false },
        )
    }

    if (showCalcSheet) {
        ProfitCalculatorBottomSheet(onDismiss = { showCalcSheet = false })
    }
}

@Composable
private fun MenuCardGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}

@Composable
private fun MenuRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

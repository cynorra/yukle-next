package com.cynorra.loadly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cynorra.loadly.R
import com.cynorra.loadly.model.Load
import com.cynorra.loadly.network.SupabaseClient
import com.cynorra.loadly.ui.screens.FreightScreen
import com.cynorra.loadly.ui.screens.MenuScreen
import com.cynorra.loadly.ui.screens.MovingScreen
import com.cynorra.loadly.ui.screens.PostScreen
import com.cynorra.loadly.ui.theme.AdMobBannerBar

private const val MAIN_BANNER_AD_UNIT = "ca-app-pub-4674211063760769/6851449147"

@Composable
fun LoadlyAppShell(
    themeMode: String,
    countryVersion: Int,
    onThemeModeChanged: (String) -> Unit,
    onRequestLocation: () -> Unit,
    onCountryChanged: () -> Unit,
    onOpenDetail: (Load) -> Unit,
) {
    val client = remember { SupabaseClient() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var reloadFreightVersion by remember { mutableIntStateOf(0) }
    var reloadMovingVersion by remember { mutableIntStateOf(0) }
    var openSavedTrigger by remember { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding()) {
                AdMobBannerBar(adUnitId = MAIN_BANNER_AD_UNIT)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.LocalShipping, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_loads)) },
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.HomeWork, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_moving)) },
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.AddCircleOutline, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_post)) },
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Rounded.Menu, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_more)) },
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                0 -> FreightScreen(
                    client = client,
                    countryVersion = countryVersion,
                    reloadVersion = reloadFreightVersion,
                    openSavedTrigger = openSavedTrigger,
                    onRequestLocation = onRequestLocation,
                    onOpenDetail = onOpenDetail,
                )
                1 -> MovingScreen(
                    client = client,
                    countryVersion = countryVersion,
                    reloadVersion = reloadMovingVersion,
                    onOpenPost = { selectedTab = 2 },
                )
                2 -> PostScreen(
                    client = client,
                    onPostedFreight = {
                        reloadFreightVersion++
                        selectedTab = 0
                    },
                    onPostedMoving = {
                        reloadMovingVersion++
                        selectedTab = 1
                    },
                )
                else -> MenuScreen(
                    themeMode = themeMode,
                    onThemeModeChanged = onThemeModeChanged,
                    onCountryChanged = onCountryChanged,
                    onOpenSaved = {
                        openSavedTrigger++
                        selectedTab = 0
                    },
                )
            }
        }
    }
}

package com.cynorra.loadly

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import com.cynorra.loadly.ui.LoadlyAppShell
import com.cynorra.loadly.ui.theme.LoadlyTheme
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Main Jetpack Compose + Material 3 shell for Loadly v5.0.
 * Owns permissions, coarse location country detection, FCM topic sync, and deep links.
 */
class MarketplaceActivity : AppCompatActivity() {

    private var themeModeState by mutableStateOf("system")
    private var countryVersionState by mutableIntStateOf(0)
    private var userRequestedLocationDetect = false
    private val geoExecutor = Executors.newSingleThreadExecutor()

    private val permissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val locGranted = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (locGranted) {
                detectCountryFromLocation(userRequestedLocationDetect)
            } else if (userRequestedLocationDetect) {
                Toast.makeText(this, R.string.location_permission_fallback, Toast.LENGTH_SHORT).show()
            }
            userRequestedLocationDetect = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeModeState = LoadlyApplication.getThemeMode(this)

        setContent {
            LoadlyTheme(themeMode = themeModeState) {
                LoadlyAppShell(
                    themeMode = themeModeState,
                    countryVersion = countryVersionState,
                    onThemeModeChanged = { themeModeState = it },
                    onRequestLocation = { requestLocationDetection() },
                    onCountryChanged = { countryVersionState++ },
                    onOpenDetail = { load ->
                        val intent = Intent(this, LoadDetailActivity::class.java).apply {
                            putExtra(LoadDetailActivity.EXTRA_LOAD_ID, load.id)
                        }
                        startActivity(intent)
                    },
                )
            }
        }

        LoadlyApplication.updateCountryTopic(this, LoadlyApplication.getBrowseCountry(this))
        if (savedInstanceState == null) requestInitialPermissions()
        handleIncomingIntent(intent)
        ReviewPromptHelper.maybePrompt(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun requestLocationDetection() {
        userRequestedLocationDetect = true
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            detectCountryFromLocation(true)
            userRequestedLocationDetect = false
        } else {
            permissionsLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    private fun requestInitialPermissions() {
        val needed = mutableListOf<String>()
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            detectCountryFromLocation(false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun detectCountryFromLocation(forceOverrideBrowse: Boolean) {
        geoExecutor.execute {
            try {
                val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@execute
                var best: Location? = null
                for (provider in lm.getProviders(true)) {
                    val loc = lm.getLastKnownLocation(provider)
                    if (loc != null && (best == null || loc.time > best.time)) {
                        best = loc
                    }
                }
                if (best == null) {
                    if (forceOverrideBrowse) {
                        runOnUiThread { Toast.makeText(this, R.string.location_unavailable, Toast.LENGTH_SHORT).show() }
                    }
                    return@execute
                }
                val geocoder = Geocoder(this, Locale.getDefault())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    geocoder.getFromLocation(best.latitude, best.longitude, 1) { addresses ->
                        if (addresses.isNotEmpty()) applyDetectedAddress(addresses[0], forceOverrideBrowse)
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(best.latitude, best.longitude, 1)
                    if (!addresses.isNullOrEmpty()) applyDetectedAddress(addresses[0], forceOverrideBrowse)
                }
            } catch (_: Exception) {
                if (forceOverrideBrowse) {
                    runOnUiThread { Toast.makeText(this, R.string.location_unavailable, Toast.LENGTH_SHORT).show() }
                }
            }
        }
    }

    private fun applyDetectedAddress(address: Address, forceOverrideBrowse: Boolean) {
        val iso2 = address.countryCode?.uppercase(Locale.US)
        val city = address.locality?.takeIf { it.isNotBlank() } ?: address.adminArea
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            if (!city.isNullOrBlank()) {
                LoadlyApplication.updateLastCity(this, city)
            }
            if (iso2 != null && iso2.length == 2) {
                val before = LoadlyApplication.getBrowseCountry(this)
                LoadlyApplication.updateCountryTopic(this, iso2)
                if (forceOverrideBrowse || !LoadlyApplication.hasExplicitBrowseCountry(this)) {
                    LoadlyApplication.setBrowseCountry(this, iso2)
                    if (forceOverrideBrowse) {
                        val label = "${Countries.flagEmoji(iso2)} ${Countries.displayName(iso2)}".trim()
                        Toast.makeText(this, getString(R.string.location_detected_toast, label), Toast.LENGTH_SHORT).show()
                    }
                    if (forceOverrideBrowse || !iso2.equals(before, ignoreCase = true)) {
                        countryVersionState++
                    }
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val target = intent.getStringExtra("target_url")
        val data = if (target != null && target.startsWith("http")) Uri.parse(target) else intent.data
        if (data == null || data.host == null || !data.host!!.endsWith(APP_HOST)) return
        val segments = data.pathSegments
        for (i in 0 until segments.size - 1) {
            if (segments[i] == "marketplace" && segments[i + 1].isNotEmpty()) {
                val detail = Intent(this, LoadDetailActivity::class.java).apply {
                    putExtra(LoadDetailActivity.EXTRA_LOAD_ID, segments[i + 1])
                }
                startActivity(detail)
                return
            }
        }
    }

    override fun onDestroy() {
        geoExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val APP_HOST = "loadlyapp.com"
    }
}

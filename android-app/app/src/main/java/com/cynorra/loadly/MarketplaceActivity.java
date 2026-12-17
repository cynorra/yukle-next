package com.cynorra.loadly;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.gms.ads.AdView;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Main shell: freight loads, home moving, posting a load/move, and menu.
 * Automatically detects the user's country via coarse location (with Locale fallback)
 * so freight and moving boards open directly on local listings.
 */
public class MarketplaceActivity extends AppCompatActivity {

    private static final String APP_HOST = "loadlyapp.com";

    private BottomNavigationView bottomNav;
    private AdView adView;
    private boolean userRequestedLocationDetect = false;
    private final ExecutorService geoExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String[]> permissionsLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), results -> {
                boolean locGranted = Boolean.TRUE.equals(results.get(Manifest.permission.ACCESS_COARSE_LOCATION));
                if (locGranted) {
                    detectCountryFromLocation(userRequestedLocationDetect);
                } else if (userRequestedLocationDetect) {
                    Toast.makeText(this, R.string.location_permission_fallback, Toast.LENGTH_SHORT).show();
                }
                userRequestedLocationDetect = false;
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_marketplace);
        Ui.applySystemInsets(findViewById(R.id.root));

        bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setOnItemSelectedListener(item -> {
            show(item.getItemId());
            return true;
        });
        if (savedInstanceState == null) show(R.id.nav_loads);

        adView = findViewById(R.id.adView);
        AdsHelper.requestConsentThenLoadBanner(this, adView, null);

        LoadlyApplication.updateCountryTopic(this, LoadlyApplication.getBrowseCountry(this));
        if (savedInstanceState == null) requestInitialPermissions();
        handleIncomingIntent(getIntent());
        ReviewPromptHelper.maybePrompt(this);
    }

    void openTab(int itemId) {
        bottomNav.setSelectedItemId(itemId);
    }

    /** Opens the loads tab on the bookmarked listings. */
    void openSavedLoads() {
        openTab(R.id.nav_loads);
        Fragment f = getSupportFragmentManager().findFragmentByTag(tagFor(R.id.nav_loads));
        if (f instanceof FreightFragment) ((FreightFragment) f).showSaved();
    }

    /** Triggers a fresh location-based country detection (called when user taps "Use My Location"). */
    void requestLocationDetection() {
        userRequestedLocationDetect = true;
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            detectCountryFromLocation(true);
            userRequestedLocationDetect = false;
        } else {
            permissionsLauncher.launch(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION});
        }
    }

    /** Notifies visible/loaded board fragments that the active country or listings changed. */
    void notifyCountryChanged() {
        Fragment f1 = getSupportFragmentManager().findFragmentByTag(tagFor(R.id.nav_loads));
        if (f1 instanceof FreightFragment) ((FreightFragment) f1).onExternalCountryChanged();
        Fragment f2 = getSupportFragmentManager().findFragmentByTag(tagFor(R.id.nav_moving));
        if (f2 instanceof MovingFragment) ((MovingFragment) f2).onExternalCountryChanged();
    }

    void notifyLoadsChanged() {
        Fragment f1 = getSupportFragmentManager().findFragmentByTag(tagFor(R.id.nav_loads));
        if (f1 instanceof FreightFragment) ((FreightFragment) f1).reloadFromOutside();
    }

    private static String tagFor(int itemId) {
        return "tab" + itemId;
    }

    private void show(int itemId) {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();
        for (Fragment f : fm.getFragments()) {
            if (f.getTag() != null && f.getTag().startsWith("tab")) tx.hide(f);
        }
        Fragment target = fm.findFragmentByTag(tagFor(itemId));
        if (target == null) {
            if (itemId == R.id.nav_moving) target = new MovingFragment();
            else if (itemId == R.id.nav_post) target = new PostFragment();
            else if (itemId == R.id.nav_more) target = new MoreFragment();
            else target = new FreightFragment();
            tx.add(R.id.fragmentContainer, target, tagFor(itemId));
        } else {
            tx.show(target);
        }
        tx.commitNow();
    }

    private void requestInitialPermissions() {
        List<String> needed = new ArrayList<>();
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        } else {
            detectCountryFromLocation(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            permissionsLauncher.launch(needed.toArray(new String[0]));
        }
    }

    @SuppressLint("MissingPermission")
    private void detectCountryFromLocation(boolean forceOverrideBrowse) {
        geoExecutor.execute(() -> {
            try {
                LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
                if (lm == null) return;
                Location best = null;
                for (String provider : lm.getProviders(true)) {
                    Location loc = lm.getLastKnownLocation(provider);
                    if (loc != null && (best == null || loc.getTime() > best.getTime())) {
                        best = loc;
                    }
                }
                if (best == null) {
                    if (forceOverrideBrowse) {
                        runOnUiThread(() -> Toast.makeText(this, R.string.location_unavailable, Toast.LENGTH_SHORT).show());
                    }
                    return;
                }
                Geocoder geocoder = new Geocoder(this, Locale.getDefault());
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    geocoder.getFromLocation(best.getLatitude(), best.getLongitude(), 1, addresses -> {
                        if (!addresses.isEmpty()) applyDetectedAddress(addresses.get(0), forceOverrideBrowse);
                    });
                } else {
                    List<Address> addresses = geocoder.getFromLocation(best.getLatitude(), best.getLongitude(), 1);
                    if (addresses != null && !addresses.isEmpty()) applyDetectedAddress(addresses.get(0), forceOverrideBrowse);
                }
            } catch (Exception ignored) {
                if (forceOverrideBrowse) {
                    runOnUiThread(() -> Toast.makeText(this, R.string.location_unavailable, Toast.LENGTH_SHORT).show());
                }
            }
        });
    }

    private void applyDetectedAddress(Address address, boolean forceOverrideBrowse) {
        String iso2 = address.getCountryCode();
        String city = address.getLocality();
        if (city == null || city.isEmpty()) city = address.getAdminArea();
        final String finalCity = city;
        final String finalIso2 = iso2 != null ? iso2.toUpperCase(Locale.US) : null;

        runOnUiThread(() -> {
            if (isFinishing()) return;
            if (finalCity != null && !finalCity.isEmpty()) {
                LoadlyApplication.updateLastCity(this, finalCity);
            }
            if (finalIso2 != null && finalIso2.length() == 2) {
                String before = LoadlyApplication.getBrowseCountry(this);
                LoadlyApplication.updateCountryTopic(this, finalIso2);
                if (forceOverrideBrowse || !LoadlyApplication.hasExplicitBrowseCountry(this)) {
                    LoadlyApplication.setBrowseCountry(this, finalIso2);
                    if (forceOverrideBrowse) {
                        String label = Countries.flagEmoji(finalIso2) + " " + Countries.displayName(finalIso2);
                        Toast.makeText(this, getString(R.string.location_detected_toast, label), Toast.LENGTH_SHORT).show();
                    }
                    if (forceOverrideBrowse || !finalIso2.equalsIgnoreCase(before)) {
                        notifyCountryChanged();
                    }
                }
            }
        });
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    /** Notification taps carry target_url, App Links carry the URI; /marketplace/<id> opens a listing. */
    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        String target = intent.getStringExtra("target_url");
        Uri data = target != null && target.startsWith("http") ? Uri.parse(target) : intent.getData();
        if (data == null || data.getHost() == null || !data.getHost().endsWith(APP_HOST)) return;
        List<String> segments = data.getPathSegments();
        for (int i = 0; i + 1 < segments.size(); i++) {
            if ("marketplace".equals(segments.get(i)) && !segments.get(i + 1).isEmpty()) {
                Intent detail = new Intent(this, LoadDetailActivity.class);
                detail.putExtra(LoadDetailActivity.EXTRA_LOAD_ID, segments.get(i + 1));
                startActivity(detail);
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
                return;
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adView != null) adView.resume();
    }

    @Override
    protected void onPause() {
        if (adView != null) adView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (adView != null) adView.destroy();
        geoExecutor.shutdownNow();
        super.onDestroy();
    }
}

package com.cynorra.loadly;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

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

import java.util.List;

/**
 * Main shell: freight loads, home moving, posting a request, and the menu.
 * Tabs are shown/hidden rather than replaced so filters and scroll position survive.
 */
public class MarketplaceActivity extends AppCompatActivity {

    private static final String APP_HOST = "loadlyapp.com";

    private BottomNavigationView bottomNav;
    private AdView adView;

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {});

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
        if (savedInstanceState == null) requestNotificationPermission();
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

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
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
        super.onDestroy();
    }
}

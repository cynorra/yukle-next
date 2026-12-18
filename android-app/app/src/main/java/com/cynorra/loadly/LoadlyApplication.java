package com.cynorra.loadly;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import com.google.android.gms.ads.MobileAds;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.Locale;

/**
 * Creates the notification channel here, not in MainActivity - Application.onCreate()
 * runs before any component, including FcmService when a push arrives while the app
 * has never been opened yet. Notification channels are otherwise silently dropped on
 * API 26+ if the channel doesn't exist when the notification is posted.
 *
 * Also owns "new load" push topic subscription state. Pushes are targeted per-country
 * (topic "new_loads_{ISO2}") rather than one global broadcast - MainActivity's existing
 * GPS location tracking calls updateCountryTopic() whenever the detected country changes
 * (see the website's /api/webhooks/fcm-batch route for the sender side, which groups
 * newly-scraped loads by country the same way). A user-facing toggle (MarketplaceActivity)
 * calls setPushEnabled() to opt out without needing to touch system notification settings.
 */
public class LoadlyApplication extends Application {

    private static final String TAG = "LoadlyApplication";
    public static final String NOTIFICATION_CHANNEL_ID = "loadly_notifications";

    private static final String PREFS_NAME = "loadly_prefs";
    private static final String KEY_PUSH_ENABLED = "push_enabled";
    private static final String KEY_SUBSCRIBED_COUNTRY = "subscribed_country_iso2";
    private static final String KEY_BROWSE_COUNTRY = "browse_country_iso2";
    private static final String KEY_LAST_CITY = "last_detected_city";
    private static final String KEY_DEVICE_TOKEN = "device_owner_token";
    private static final String KEY_THEME_MODE = "theme_mode"; // system | dark | light
    private static final String KEY_DRIVER_TRUCK = "driver_truck_type";
    private static final String KEY_DRIVER_CITY = "driver_home_city";
    private static final String KEY_DRIVER_MAX_WEIGHT = "driver_max_weight";
    private static final String TOPIC_PREFIX = "new_loads_";

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        try {
            MobileAds.initialize(this, status -> {});
        } catch (Exception ignored) {}

    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription(getString(R.string.notification_channel_desc));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    public static boolean isPushEnabled(Context context) {
        return prefs(context).getBoolean(KEY_PUSH_ENABLED, true);
    }

    /** Called by the MarketplaceActivity notification-bell toggle. */
    public static void setPushEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_PUSH_ENABLED, enabled).apply();
        String country = prefs(context).getString(KEY_SUBSCRIBED_COUNTRY, null);
        if (country == null) return;
        if (enabled) {
            subscribeToTopic(context, country);
        } else {
            unsubscribeFromTopic(context, country);
        }
    }

    /**
     * Called by MainActivity whenever GPS+Geocoder detects the device is in a new
     * country. No-ops if it's the same country as last time (cheap to call on every
     * location update) or if push is currently disabled (still records the country so
     * re-enabling later resubscribes to the right one, just skips the network calls).
     */
    public static void updateCountryTopic(Context context, String iso2CountryCode) {
        if (iso2CountryCode == null || iso2CountryCode.isEmpty()) return;
        String normalized = iso2CountryCode.toUpperCase(Locale.US);
        String previous = prefs(context).getString(KEY_SUBSCRIBED_COUNTRY, null);
        if (normalized.equals(previous)) return;

        if (isPushEnabled(context)) {
            if (previous != null) unsubscribeFromTopic(context, previous);
            subscribeToTopic(context, normalized);
        }
        prefs(context).edit().putString(KEY_SUBSCRIBED_COUNTRY, normalized).apply();
    }

    /**
     * Persists the device's last geocoded city (MainActivity's GPS+Geocoder flow) so
     * MarketplaceActivity can prioritize loads originating from it without needing its
     * own location fix - the city name is the only signal available for this, since
     * loads only carry origin_city/origin_country text, not coordinates.
     */
    public static void updateLastCity(Context context, String city) {
        if (city == null || city.isEmpty()) return;
        prefs(context).edit().putString(KEY_LAST_CITY, city).apply();
    }

    /** Country (ISO2) the user browses: explicit pick, else last detected, else device locale. */
    public static String getBrowseCountry(Context context) {
        String picked = prefs(context).getString(KEY_BROWSE_COUNTRY, null);
        if (picked != null && !picked.isEmpty()) return picked;
        String detected = prefs(context).getString(KEY_SUBSCRIBED_COUNTRY, null);
        if (detected != null && !detected.isEmpty()) return detected;
        return Locale.getDefault().getCountry().toUpperCase(Locale.US);
    }

    public static void setBrowseCountry(Context context, String iso2) {
        if (iso2 == null || iso2.isEmpty()) {
            prefs(context).edit().remove(KEY_BROWSE_COUNTRY).apply();
        } else {
            prefs(context).edit().putString(KEY_BROWSE_COUNTRY, iso2.toUpperCase(Locale.US)).apply();
        }
    }

    public static boolean hasExplicitBrowseCountry(Context context) {
        String picked = prefs(context).getString(KEY_BROWSE_COUNTRY, null);
        return picked != null && !picked.isEmpty();
    }

    public static String getDetectedCountry(Context context) {
        return prefs(context).getString(KEY_SUBSCRIBED_COUNTRY, null);
    }

    public static String getOrCreateDeviceToken(Context context) {
        SharedPreferences p = prefs(context);
        String token = p.getString(KEY_DEVICE_TOKEN, null);
        if (token == null || token.length() < 8) {
            token = java.util.UUID.randomUUID().toString();
            p.edit().putString(KEY_DEVICE_TOKEN, token).apply();
        }
        return token;
    }

    public static String getThemeMode(Context context) {
        return prefs(context).getString(KEY_THEME_MODE, "system");
    }

    public static void setThemeMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode != null ? mode : "system").apply();
    }

    public static String getDriverTruckType(Context context) {
        return prefs(context).getString(KEY_DRIVER_TRUCK, null);
    }

    public static String getDriverHomeCity(Context context) {
        return prefs(context).getString(KEY_DRIVER_CITY, null);
    }

    public static double getDriverMaxWeight(Context context) {
        return Double.longBitsToDouble(prefs(context).getLong(KEY_DRIVER_MAX_WEIGHT, Double.doubleToRawLongBits(0.0)));
    }

    public static void saveDriverProfile(Context context, String truckType, String homeCity, double maxWeight) {
        SharedPreferences.Editor ed = prefs(context).edit();
        if (truckType == null || truckType.trim().isEmpty()) ed.remove(KEY_DRIVER_TRUCK);
        else ed.putString(KEY_DRIVER_TRUCK, truckType.trim());
        if (homeCity == null || homeCity.trim().isEmpty()) ed.remove(KEY_DRIVER_CITY);
        else ed.putString(KEY_DRIVER_CITY, homeCity.trim());
        ed.putLong(KEY_DRIVER_MAX_WEIGHT, Double.doubleToRawLongBits(Math.max(0.0, maxWeight)));
        ed.apply();
    }

    public static String getLastCity(Context context) {
        return prefs(context).getString(KEY_LAST_CITY, null);
    }

    /**
     * FCM topic subscriptions belong to the current registration token - they do NOT
     * carry over when the token rotates (rare, but FcmService.onNewToken calls this to
     * be safe rather than silently losing the subscription until the country changes).
     */
    public static void resubscribeCurrentTopicIfNeeded(Context context) {
        String country = prefs(context).getString(KEY_SUBSCRIBED_COUNTRY, null);
        if (country != null && isPushEnabled(context)) {
            subscribeToTopic(context, country);
        }
    }

    private static void subscribeToTopic(Context context, String iso2) {
        String topic = TOPIC_PREFIX + iso2;
        FirebaseMessaging.getInstance().subscribeToTopic(topic)
                .addOnCompleteListener(task -> Log.d(TAG,
                        task.isSuccessful() ? "Subscribed to " + topic : "Failed to subscribe to " + topic));
    }

    private static void unsubscribeFromTopic(Context context, String iso2) {
        String topic = TOPIC_PREFIX + iso2;
        FirebaseMessaging.getInstance().unsubscribeFromTopic(topic)
                .addOnCompleteListener(task -> Log.d(TAG,
                        task.isSuccessful() ? "Unsubscribed from " + topic : "Failed to unsubscribe from " + topic));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}

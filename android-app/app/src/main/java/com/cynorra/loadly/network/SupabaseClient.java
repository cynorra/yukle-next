package com.cynorra.loadly.network;

import android.os.Handler;
import android.os.Looper;

import com.cynorra.loadly.Countries;
import com.cynorra.loadly.SupabaseConfig;
import com.cynorra.loadly.model.Load;
import com.cynorra.loadly.model.Mover;
import com.cynorra.loadly.model.MovingRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight PostgREST + Loadly Mobile API client (HttpURLConnection + org.json).
 */
public class SupabaseClient {

    private static final String MOBILE_API_BASE = "https://loadlyapp.com/api/mobile";

    public interface ListCallback {
        void onSuccess(List<Load> loads);
        void onError(String message);
    }

    public interface DetailCallback {
        void onSuccess(Load load);
        void onError(String message);
    }

    public interface CountryCountsCallback {
        void onSuccess(int totalLoads, Map<String, Integer> countsByIso2);
        void onError(String message);
    }

    public static final class Filter {
        public String originCity;
        public String destinationCity;
        public String truckType;
        public Double maxWeightTon;
        // ISO2 code; null = global (no country restriction).
        public String originCountryCode;
        // "both" = origin OR destination in country (default), "origin" = departing only, "dest" = arriving only
        public String countryDirection = "both";
    }

    public interface MovingCallback {
        void onSuccess(List<MovingRequest> items);
        void onError(String message);
    }

    public interface MoversCallback {
        void onSuccess(List<Mover> items);
        void onError(String message);
    }

    public interface PostCallback {
        void onSuccess();
        void onError(String message);
    }

    private static final String SHIPPER_SELECT =
            "shipper:public_profiles!loads_shipper_id_fkey(full_name,company_name,is_verified,rating)";

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Match spelling used by the feed. Postgres ILIKE does not fold dotted capital I.
    static String cityQuery(String input) {
        String city = input.trim().replace('İ', 'I').toLowerCase(java.util.Locale.ROOT);
        switch (city) {
            case "balikesir": return "Balıkesir";
            case "sanliurfa": return "Şanlıurfa";
            case "eskisehir": return "Eskişehir";
            case "canakkale": return "Çanakkale";
            case "mugla": return "Muğla";
            case "tekirdag": return "Tekirdağ";
            case "diyarbakir": return "Diyarbakır";
            case "corum": return "Çorum";
            default: return city;
        }
    }

    public void fetchActiveLoads(int limit, Filter filter, ListCallback callback) {
        fetchActiveLoads(limit, 0, "newest", filter, callback);
    }

    public void fetchActiveLoads(int limit, int offset, String sortBy, Filter filter, ListCallback callback) {
        executor.execute(() -> {
            try {
                String orderParam = "created_at.desc,id.desc";
                if ("price_desc".equals(sortBy)) {
                    orderParam = "price.desc.nullslast,created_at.desc,id.desc";
                } else if ("weight_asc".equals(sortBy)) {
                    orderParam = "weight_ton.asc.nullslast,created_at.desc,id.desc";
                }
                String select = URLEncoder.encode("id,title,description,origin_city,origin_country,destination_city,destination_country,weight_ton,price,required_truck_type,load_type,created_at,tags," + SHIPPER_SELECT, "UTF-8");
                StringBuilder url = new StringBuilder(SupabaseConfig.URL + "/rest/v1/loads?select=" + select
                        + "&status=eq.active&order=" + orderParam + "&limit=" + limit + "&offset=" + Math.max(0, offset));
                if (filter != null) {
                    if (filter.originCity != null && !filter.originCity.trim().isEmpty()) {
                        url.append("&origin_city=ilike.").append(URLEncoder.encode("*" + cityQuery(filter.originCity) + "*", "UTF-8"));
                    }
                    if (filter.destinationCity != null && !filter.destinationCity.trim().isEmpty()) {
                        url.append("&destination_city=ilike.").append(URLEncoder.encode("*" + cityQuery(filter.destinationCity) + "*", "UTF-8"));
                    }
                    if (filter.truckType != null && !filter.truckType.isEmpty()) {
                        if ("dorser".equalsIgnoreCase(filter.truckType) || "flatbed".equalsIgnoreCase(filter.truckType)) {
                            url.append("&required_truck_type=in.(dorser,flatbed)");
                        } else if ("frigorifik".equalsIgnoreCase(filter.truckType) || "frigo".equalsIgnoreCase(filter.truckType)) {
                            url.append("&required_truck_type=in.(frigorifik,frigo)");
                        } else {
                            url.append("&required_truck_type=eq.").append(URLEncoder.encode(filter.truckType, "UTF-8"));
                        }
                    }
                    if (filter.originCountryCode != null && !filter.originCountryCode.isEmpty()) {
                        List<String> aliases = Countries.queryAliases(filter.originCountryCode);
                        if (!aliases.isEmpty()) {
                            String dir = filter.countryDirection != null ? filter.countryDirection : "both";
                            boolean matchOrigin = !"dest".equals(dir);
                            boolean matchDest = !"origin".equals(dir);
                            StringBuilder orClause = new StringBuilder("(");
                            boolean first = true;
                            for (String alias : aliases) {
                                if (matchOrigin) {
                                    if (!first) orClause.append(',');
                                    orClause.append("origin_country.ilike.").append(alias);
                                    first = false;
                                }
                                if (matchDest) {
                                    if (!first) orClause.append(',');
                                    orClause.append("destination_country.ilike.").append(alias);
                                    first = false;
                                }
                            }
                            orClause.append(')');
                            url.append("&or=").append(URLEncoder.encode(orClause.toString(), "UTF-8"));
                        }
                    }
                    if (filter.maxWeightTon != null) {
                        url.append("&weight_ton=lte.").append(filter.maxWeightTon);
                    }
                }
                String body = get(url.toString(), true);
                JSONArray arr = new JSONArray(body);
                List<Load> loads = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    loads.add(Load.fromJson(arr.getJSONObject(i)));
                }
                mainHandler.post(() -> callback.onSuccess(loads));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    /** Fetches active load counts grouped by ISO2 country code from Loadly Mobile API. */
    public void fetchCountryCounts(CountryCountsCallback callback) {
        executor.execute(() -> {
            try {
                String body = get(MOBILE_API_BASE + "/country-counts", false);
                JSONObject obj = new JSONObject(body);
                int total = obj.optInt("total", 0);
                JSONArray arr = obj.optJSONArray("countries");
                Map<String, Integer> map = new LinkedHashMap<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject item = arr.getJSONObject(i);
                        String code = item.optString("code", "");
                        int count = item.optInt("count", 0);
                        if (code.length() == 2 && count > 0) {
                            map.put(code, count);
                        }
                    }
                }
                mainHandler.post(() -> callback.onSuccess(total, map));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    /** Publishes a commercial freight load or empty-truck listing via Loadly Mobile API (service-role backed). */
    public void postFreightLoad(JSONObject body, PostCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(MOBILE_API_BASE + "/loads").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);
                conn.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    String err = readStream(conn.getErrorStream());
                    throw new IOException("HTTP " + code + ": " + err);
                }
                mainHandler.post(callback::onSuccess);
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    /** Fetches active freight loads posted by this device. */
    public void fetchMyPostedLoads(String deviceToken, ListCallback callback) {
        executor.execute(() -> {
            try {
                String url = MOBILE_API_BASE + "/loads?deviceToken=" + URLEncoder.encode(deviceToken, "UTF-8");
                String body = get(url, false);
                JSONObject obj = new JSONObject(body);
                JSONArray arr = obj.optJSONArray("loads");
                List<Load> loads = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        loads.add(Load.fromJson(arr.getJSONObject(i)));
                    }
                }
                mainHandler.post(() -> callback.onSuccess(loads));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    /** Closes/removes a listing posted by this device. */
    public void deleteMyPostedLoad(String loadId, String deviceToken, PostCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String url = MOBILE_API_BASE + "/loads?id=" + URLEncoder.encode(loadId, "UTF-8")
                        + "&deviceToken=" + URLEncoder.encode(deviceToken, "UTF-8");
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("DELETE");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code + ": " + readStream(conn.getErrorStream()));
                }
                mainHandler.post(callback::onSuccess);
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    /** countryCode null = global. */
    public void fetchMovingRequests(String countryCode, int limit, MovingCallback callback) {
        executor.execute(() -> {
            try {
                String url = SupabaseConfig.URL + "/rest/v1/moving_requests?select=*&status=eq.active&order=created_at.desc&limit=" + limit
                        + (countryCode != null ? "&origin_country=eq." + URLEncoder.encode(countryCode, "UTF-8") : "");
                JSONArray arr = new JSONArray(get(url, true));
                List<MovingRequest> items = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) items.add(new MovingRequest(arr.getJSONObject(i)));
                mainHandler.post(() -> callback.onSuccess(items));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    /** Movers in a country (null = global), optionally narrowed to a city (ilike). Verified first. */
    public void fetchMovers(String countryCode, String city, int limit, MoversCallback callback) {
        executor.execute(() -> {
            try {
                StringBuilder url = new StringBuilder(SupabaseConfig.URL
                        + "/rest/v1/movers?select=*&status=eq.active&order=is_verified.desc,created_at.desc&limit=" + limit);
                if (countryCode != null) url.append("&country=eq.").append(URLEncoder.encode(countryCode, "UTF-8"));
                if (city != null && !city.trim().isEmpty()) {
                    url.append("&city=ilike.").append(URLEncoder.encode("*" + city.trim() + "*", "UTF-8"));
                }
                JSONArray arr = new JSONArray(get(url.toString(), true));
                List<Mover> items = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) items.add(new Mover(arr.getJSONObject(i)));
                mainHandler.post(() -> callback.onSuccess(items));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    public void postMovingRequest(JSONObject body, PostCallback callback) {
        postJson("/rest/v1/moving_requests", body, callback);
    }

    public void postMover(JSONObject body, PostCallback callback) {
        postJson("/rest/v1/movers", body, callback);
    }

    private void postJson(String endpointPath, JSONObject body, PostCallback callback) {
        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(SupabaseConfig.URL + endpointPath).openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("apikey", SupabaseConfig.ANON_KEY);
                conn.setRequestProperty("Authorization", "Bearer " + SupabaseConfig.ANON_KEY);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Prefer", "return=minimal");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);
                conn.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code + ": " + readStream(conn.getErrorStream()));
                }
                mainHandler.post(callback::onSuccess);
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public void fetchLoad(String id, DetailCallback callback) {
        executor.execute(() -> {
            try {
                String select = URLEncoder.encode("*," + SHIPPER_SELECT, "UTF-8");
                String url = SupabaseConfig.URL + "/rest/v1/loads?select=" + select
                        + "&id=eq." + URLEncoder.encode(id, "UTF-8") + "&limit=1";
                String body = get(url, true);
                JSONArray arr = new JSONArray(body);
                if (arr.length() == 0) {
                    mainHandler.post(() -> callback.onError("not_found"));
                    return;
                }
                Load load = Load.fromJson(arr.getJSONObject(0));
                mainHandler.post(() -> callback.onSuccess(load));
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e.getMessage()));
            }
        });
    }

    private String get(String urlString, boolean supabaseHeaders) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        try {
            conn.setRequestMethod("GET");
            if (supabaseHeaders) {
                conn.setRequestProperty("apikey", SupabaseConfig.ANON_KEY);
                conn.setRequestProperty("Authorization", "Bearer " + SupabaseConfig.ANON_KEY);
            }
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);

            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readStream(stream);
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code + ": " + body);
            }
            return body;
        } finally {
            conn.disconnect();
        }
    }

    private String readStream(InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }
}

package com.cynorra.loadly;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.cynorra.loadly.model.Load;
import com.cynorra.loadly.network.SupabaseClient;
import com.facebook.shimmer.ShimmerFrameLayout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Location-aware freight listings board with searchable country picker, live country counts,
 * route swap, origin/destination direction filter, truck type filter, saved loads, and lane alerts.
 */
public class FreightFragment extends Fragment {

    private static final int PAGE_SIZE = 50;

    private final SupabaseClient client = new SupabaseClient();
    private LoadAdapter adapter;

    private SwipeRefreshLayout swipe;
    private ShimmerFrameLayout shimmer;
    private View emptyBox;
    private TextView emptyText, locationBadge, countryChip, directionChip, truckChip, sortChip, savedChip, alertsChip;
    private Button emptyButton;
    private EditText originInput, destInput;

    private boolean savedOnly = false;
    private boolean allCountries = false;
    private String countryDirection = "both"; // "both" | "origin" | "dest"
    private String truckType = null;
    private String sort = "newest";
    private int offset = 0;
    private boolean loadingMore = false;
    private boolean hasMore = true;
    private int generation = 0;

    private final Map<String, Integer> countryCounts = new LinkedHashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_freight, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        swipe = v.findViewById(R.id.swipe);
        shimmer = v.findViewById(R.id.shimmer);
        emptyBox = v.findViewById(R.id.emptyBox);
        emptyText = v.findViewById(R.id.emptyText);
        emptyButton = v.findViewById(R.id.emptyButton);
        originInput = v.findViewById(R.id.originInput);
        destInput = v.findViewById(R.id.destInput);
        locationBadge = v.findViewById(R.id.locationBadge);
        countryChip = v.findViewById(R.id.countryChip);
        directionChip = v.findViewById(R.id.directionChip);
        truckChip = v.findViewById(R.id.truckChip);
        sortChip = v.findViewById(R.id.sortChip);
        savedChip = v.findViewById(R.id.savedChip);
        alertsChip = v.findViewById(R.id.alertsChip);

        adapter = new LoadAdapter(this::openDetail);
        RecyclerView list = v.findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0 || savedOnly || loadingMore || !hasMore) return;
                LinearLayoutManager lm = (LinearLayoutManager) rv.getLayoutManager();
                if (lm != null && lm.findLastVisibleItemPosition() >= lm.getItemCount() - 6) loadMore();
            }
        });

        swipe.setColorSchemeResources(R.color.accent);
        swipe.setOnRefreshListener(() -> {
            fetchCounts();
            reload();
        });

        TextView.OnEditorActionListener search = (tv, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            runSearch();
            return true;
        };
        originInput.setOnEditorActionListener(search);
        destInput.setOnEditorActionListener(search);

        v.findViewById(R.id.searchButton).setOnClickListener(x -> runSearch());
        v.findViewById(R.id.swapButton).setOnClickListener(x -> {
            String a = originInput.getText().toString();
            String b = destInput.getText().toString();
            originInput.setText(b);
            destInput.setText(a);
            if (!a.trim().isEmpty() || !b.trim().isEmpty()) runSearch();
        });

        View.OnClickListener openCountryPicker = x -> chooseCountry();
        locationBadge.setOnClickListener(openCountryPicker);
        countryChip.setOnClickListener(openCountryPicker);
        directionChip.setOnClickListener(x -> cycleDirection());
        truckChip.setOnClickListener(x -> chooseTruckType());
        sortChip.setOnClickListener(x -> chooseSort());
        savedChip.setOnClickListener(x -> {
            savedOnly = !savedOnly;
            reload();
        });
        alertsChip.setOnClickListener(x -> showLaneAlerts());

        AdsHelper.loadNativeFeedAd(requireActivity(), ad -> {
            if (getView() == null) ad.destroy();
            else adapter.setNativeAd(ad);
        });

        fetchCounts();
        reload();
    }

    private void runSearch() {
        View focus = requireActivity().getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = requireContext().getSystemService(InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
        savedOnly = false;
        reload();
    }

    void showSaved() {
        savedOnly = true;
        if (getView() != null) reload();
    }

    void onExternalCountryChanged() {
        if (getView() == null) return;
        allCountries = false;
        savedOnly = false;
        reload();
    }

    void reloadFromOutside() {
        if (getView() == null) return;
        fetchCounts();
        reload();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshMarks();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) refreshMarks();
    }

    private void refreshMarks() {
        if (adapter == null || getContext() == null) return;
        if (savedOnly) reload();
        else {
            adapter.notifyDataSetChanged();
            refreshChips();
        }
    }

    @Override
    public void onDestroyView() {
        generation++;
        if (adapter != null) adapter.destroyNativeAd();
        super.onDestroyView();
    }

    private void fetchCounts() {
        client.fetchCountryCounts(new SupabaseClient.CountryCountsCallback() {
            @Override
            public void onSuccess(int totalLoads, Map<String, Integer> countsByIso2) {
                if (getContext() == null) return;
                countryCounts.clear();
                countryCounts.putAll(countsByIso2);
                refreshChips();
            }

            @Override
            public void onError(String message) {
                // Non-fatal: picker still works without counts.
            }
        });
    }

    private void refreshChips() {
        if (getContext() == null) return;
        String code = LoadlyApplication.getBrowseCountry(requireContext());
        if (allCountries) {
            String label = "🌍 " + getString(R.string.scope_all_countries);
            countryChip.setText(label);
            locationBadge.setText(label + " ▾");
            directionChip.setVisibility(View.GONE);
        } else {
            String flag = Countries.flagEmoji(code);
            String name = Countries.displayName(code);
            Integer count = countryCounts.get(code);
            String countSuffix = (count != null && count > 0) ? (" (" + count + ")") : "";
            String chipLabel = (flag.isEmpty() ? "" : flag + " ") + name + countSuffix;
            countryChip.setText(chipLabel);
            locationBadge.setText("📍 " + chipLabel + " ▾");
            directionChip.setVisibility(View.VISIBLE);
        }
        Ui.styleChip(countryChip, !allCountries);
        Ui.styleChip(locationBadge, !allCountries);

        if ("origin".equals(countryDirection)) {
            directionChip.setText(R.string.dir_origin);
        } else if ("dest".equals(countryDirection)) {
            directionChip.setText(R.string.dir_dest);
        } else {
            directionChip.setText(R.string.dir_both);
        }
        Ui.styleChip(directionChip, !"both".equals(countryDirection));

        Map<String, String> labels = TruckTypes.loadLabels(requireContext());
        truckChip.setText(truckType == null ? getString(R.string.filter_truck_type_all) : labels.get(truckType));
        Ui.styleChip(truckChip, truckType != null);

        int saved = LoadPreferences.getBookmarkedLoads(requireContext()).size();
        savedChip.setText(saved > 0 ? getString(R.string.saved_chip_count, saved) : getString(R.string.saved_chip));
        Ui.styleChip(savedChip, savedOnly);

        int alerts = LoadPreferences.getLaneAlerts(requireContext()).size();
        alertsChip.setText(alerts > 0 ? getString(R.string.pro_lane_alerts_count, alerts) : getString(R.string.pro_lane_alerts));
    }

    private void cycleDirection() {
        if ("both".equals(countryDirection)) countryDirection = "origin";
        else if ("origin".equals(countryDirection)) countryDirection = "dest";
        else countryDirection = "both";
        savedOnly = false;
        reload();
    }

    private SupabaseClient.Filter filter() {
        SupabaseClient.Filter f = new SupabaseClient.Filter();
        if (!allCountries) {
            f.originCountryCode = LoadlyApplication.getBrowseCountry(requireContext());
            f.countryDirection = countryDirection;
        }
        f.originCity = originInput.getText().toString().trim();
        f.destinationCity = destInput.getText().toString().trim();
        f.truckType = truckType;
        return f;
    }

    private boolean hasSearch() {
        return truckType != null || originInput.length() > 0 || destInput.length() > 0;
    }

    private void reload() {
        if (getContext() == null) return;
        final int gen = ++generation;
        refreshChips();
        offset = 0;
        hasMore = true;
        loadingMore = false;
        emptyBox.setVisibility(View.GONE);

        if (savedOnly) {
            stopLoading();
            adapter.submitList(LoadPreferences.getBookmarkedLoads(requireContext()));
            if (adapter.isEmpty()) {
                showEmpty(R.string.pro_saved_empty, R.string.filter_clear, () -> {
                    savedOnly = false;
                    reload();
                });
            }
            return;
        }

        if (adapter.isEmpty()) {
            shimmer.setVisibility(View.VISIBLE);
            shimmer.startShimmer();
        }
        final boolean searching = hasSearch();
        client.fetchActiveLoads(PAGE_SIZE, 0, sort, filter(), new SupabaseClient.ListCallback() {
            @Override
            public void onSuccess(List<Load> result) {
                if (gen != generation || getContext() == null) return;
                // Nothing in the user's country: show worldwide feed instead of a blank screen,
                // and let the user know why.
                if (result.isEmpty() && !allCountries && !searching) {
                    String countryName = Countries.displayName(LoadlyApplication.getBrowseCountry(requireContext()));
                    Toast.makeText(requireContext(),
                            getString(R.string.country_empty_fallback_toast, countryName),
                            Toast.LENGTH_SHORT).show();
                    allCountries = true;
                    reload();
                    return;
                }
                stopLoading();
                hasMore = result.size() >= PAGE_SIZE;
                List<Load> visible = withoutTaken(result);
                if (!searching && !visible.isEmpty()) LoadPreferences.cacheLoads(requireContext(), visible);
                List<Load> matches = LoadPreferences.findNewAlertMatches(requireContext(), visible);
                if (!matches.isEmpty()) {
                    Toast.makeText(requireContext(), getString(R.string.pro_lane_alert_match_toast,
                            matches.get(0).originCity, matches.get(0).destinationCity), Toast.LENGTH_LONG).show();
                }
                List<Load> ordered = (!searching && "newest".equals(sort))
                        ? prioritizeByDetectedCity(visible)
                        : visible;
                adapter.submitList(ordered);
                if (adapter.isEmpty()) {
                    if (searching) showEmpty(R.string.filter_empty_results, R.string.filter_clear, FreightFragment.this::clearSearch);
                    else showEmpty(R.string.marketplace_empty, R.string.retry, FreightFragment.this::reload);
                }
            }

            @Override
            public void onError(String message) {
                if (gen != generation || getContext() == null) return;
                stopLoading();
                List<Load> cached = searching ? new ArrayList<>() : withoutTaken(LoadPreferences.getCachedLoads(requireContext()));
                if (!cached.isEmpty()) {
                    adapter.submitList(cached);
                    hasMore = false;
                    Toast.makeText(requireContext(), R.string.pro_offline_cache_toast, Toast.LENGTH_SHORT).show();
                    return;
                }
                adapter.submitList(new ArrayList<>());
                showEmpty(R.string.marketplace_load_error, R.string.retry, FreightFragment.this::reload);
            }
        });
    }

    private List<Load> prioritizeByDetectedCity(List<Load> loads) {
        if (getContext() == null) return loads;
        String city = LoadlyApplication.getLastCity(requireContext());
        if (city == null || city.isEmpty()) return loads;
        List<Load> nearby = new ArrayList<>();
        List<Load> rest = new ArrayList<>();
        for (Load l : loads) {
            if ((l.originCity != null && l.originCity.equalsIgnoreCase(city))
                    || (l.destinationCity != null && l.destinationCity.equalsIgnoreCase(city))) {
                nearby.add(l);
            } else {
                rest.add(l);
            }
        }
        if (nearby.isEmpty()) return loads;
        nearby.addAll(rest);
        return nearby;
    }

    private void loadMore() {
        loadingMore = true;
        final int gen = generation;
        client.fetchActiveLoads(PAGE_SIZE, offset + PAGE_SIZE, sort, filter(), new SupabaseClient.ListCallback() {
            @Override
            public void onSuccess(List<Load> result) {
                if (gen != generation || getContext() == null) return;
                loadingMore = false;
                offset += PAGE_SIZE;
                hasMore = result.size() >= PAGE_SIZE;
                List<Load> visible = withoutTaken(result);
                if (!visible.isEmpty()) adapter.appendList(visible);
            }

            @Override
            public void onError(String message) {
                if (gen == generation) loadingMore = false;
            }
        });
    }

    private List<Load> withoutTaken(List<Load> source) {
        List<Load> out = new ArrayList<>();
        for (Load l : source) {
            if (!LoadPreferences.isTaken(requireContext(), l.id)) out.add(l);
        }
        return out;
    }

    private void stopLoading() {
        shimmer.stopShimmer();
        shimmer.setVisibility(View.GONE);
        swipe.setRefreshing(false);
    }

    private void showEmpty(int text, int action, Runnable onAction) {
        emptyText.setText(text);
        emptyButton.setText(action);
        emptyButton.setOnClickListener(v -> onAction.run());
        emptyBox.setVisibility(View.VISIBLE);
    }

    private void clearSearch() {
        originInput.setText("");
        destInput.setText("");
        truckType = null;
        countryDirection = "both";
        reload();
    }

    private void openDetail(Load load) {
        Intent intent = new Intent(requireContext(), LoadDetailActivity.class);
        intent.putExtra(LoadDetailActivity.EXTRA_LOAD_ID, load.id);
        startActivity(intent);
        requireActivity().overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
    }

    private void chooseCountry() {
        Runnable onGps = () -> {
            if (getActivity() instanceof MarketplaceActivity) {
                ((MarketplaceActivity) getActivity()).requestLocationDetection();
            }
        };
        Ui.pickCountry(requireContext(), countryCounts, true, onGps, code -> {
            if (code == null) {
                allCountries = true;
            } else {
                Ui.setCountry(requireContext(), code);
                allCountries = false;
            }
            savedOnly = false;
            reload();
        });
    }

    private void chooseTruckType() {
        List<String> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        keys.add(null);
        labels.add(getString(R.string.filter_truck_type_all));
        for (Map.Entry<String, String> e : TruckTypes.loadLabels(requireContext()).entrySet()) {
            if (!labels.contains(e.getValue())) {
                keys.add(e.getKey());
                labels.add(e.getValue());
            }
        }
        new AlertDialog.Builder(requireContext())
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    truckType = keys.get(which);
                    savedOnly = false;
                    reload();
                })
                .show();
    }

    private void chooseSort() {
        String[] labels = {
                getString(R.string.pro_sort_opt_newest),
                getString(R.string.pro_sort_opt_pay),
                getString(R.string.pro_sort_opt_weight)};
        String[] keys = {"newest", "price_desc", "weight_asc"};
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.pro_sort_title)
                .setItems(labels, (d, which) -> {
                    sort = keys[which];
                    sortChip.setText("⇅ " + labels[which]);
                    savedOnly = false;
                    reload();
                })
                .show();
    }

    private void showLaneAlerts() {
        List<LoadPreferences.LaneAlert> alerts = LoadPreferences.getLaneAlerts(requireContext());
        String[] items = new String[alerts.size() + 1];
        for (int i = 0; i < alerts.size(); i++) items[i] = "✕  " + alerts.get(i).label();
        items[alerts.size()] = getString(R.string.pro_lane_alert_add);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.pro_lane_alerts_title)
                .setItems(items, (d, which) -> {
                    if (which == alerts.size()) {
                        showCreateAlert();
                        return;
                    }
                    LoadPreferences.removeLaneAlert(requireContext(), which);
                    refreshChips();
                    Toast.makeText(requireContext(), R.string.pro_lane_alert_removed, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showCreateAlert() {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText orig = new EditText(requireContext());
        orig.setHint(R.string.pro_lane_alert_origin_hint);
        orig.setText(originInput.getText().toString().trim());
        box.addView(orig);

        EditText dest = new EditText(requireContext());
        dest.setHint(R.string.pro_lane_alert_dest_hint);
        dest.setText(destInput.getText().toString().trim());
        box.addView(dest);

        EditText minPay = new EditText(requireContext());
        minPay.setHint(R.string.pro_lane_alert_min_pay_hint);
        minPay.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(minPay);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.pro_lane_alert_new_title)
                .setView(box)
                .setPositiveButton(R.string.pro_lane_alert_save, (d, w) -> {
                    String o = orig.getText().toString().trim();
                    String dst = dest.getText().toString().trim();
                    if (o.isEmpty() && dst.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.pro_lane_alert_empty_err, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double min = 0;
                    try {
                        String raw = minPay.getText().toString().trim();
                        if (!raw.isEmpty()) min = Double.parseDouble(raw);
                    } catch (NumberFormatException ignored) {
                    }
                    LoadPreferences.addLaneAlert(requireContext(), new LoadPreferences.LaneAlert(o, dst, min));
                    refreshChips();
                    Toast.makeText(requireContext(), R.string.pro_lane_alert_saved, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}

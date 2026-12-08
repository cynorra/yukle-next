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
import java.util.List;
import java.util.Map;

/** Live freight listings with route search, filters, saved loads and lane alerts. */
public class FreightFragment extends Fragment {

    private static final int PAGE_SIZE = 50;

    private final SupabaseClient client = new SupabaseClient();
    private LoadAdapter adapter;

    private SwipeRefreshLayout swipe;
    private ShimmerFrameLayout shimmer;
    private View emptyBox;
    private TextView emptyText, countryChip, truckChip, sortChip, savedChip, alertsChip;
    private Button emptyButton;
    private EditText originInput, destInput;

    private boolean savedOnly = false;
    private boolean allCountries = false;
    private String truckType = null;
    private String sort = "newest";
    private int offset = 0;
    private boolean loadingMore = false;
    private boolean hasMore = true;
    /** Bumped on every new query so a slow, outdated response is ignored. */
    private int generation = 0;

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
        countryChip = v.findViewById(R.id.countryChip);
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
        swipe.setOnRefreshListener(this::reload);

        TextView.OnEditorActionListener search = (tv, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            InputMethodManager imm = requireContext().getSystemService(InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(tv.getWindowToken(), 0);
            savedOnly = false;
            reload();
            return true;
        };
        originInput.setOnEditorActionListener(search);
        destInput.setOnEditorActionListener(search);

        countryChip.setOnClickListener(x -> chooseCountry());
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

        reload();
    }

    void showSaved() {
        savedOnly = true;
        if (getView() != null) reload();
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

    /** Bookmarks and "called" badges may have changed on another screen. */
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

    private void refreshChips() {
        countryChip.setText(allCountries
                ? getString(R.string.scope_all_countries)
                : Countries.displayName(LoadlyApplication.getBrowseCountry(requireContext())));
        Ui.styleChip(countryChip, !allCountries);
        Map<String, String> labels = TruckTypes.loadLabels(requireContext());
        truckChip.setText(truckType == null ? getString(R.string.filter_truck_type_all) : labels.get(truckType));
        Ui.styleChip(truckChip, truckType != null);
        int saved = LoadPreferences.getBookmarkedLoads(requireContext()).size();
        savedChip.setText(saved > 0 ? getString(R.string.saved_chip_count, saved) : getString(R.string.saved_chip));
        Ui.styleChip(savedChip, savedOnly);
        int alerts = LoadPreferences.getLaneAlerts(requireContext()).size();
        alertsChip.setText(alerts > 0 ? getString(R.string.pro_lane_alerts_count, alerts) : getString(R.string.pro_lane_alerts));
    }

    private SupabaseClient.Filter filter() {
        SupabaseClient.Filter f = new SupabaseClient.Filter();
        if (!allCountries) f.originCountryCode = LoadlyApplication.getBrowseCountry(requireContext());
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
                // Nothing in the user's country: show the worldwide feed instead of a blank screen.
                if (result.isEmpty() && !allCountries && !searching) {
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
                adapter.submitList(visible);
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

    private void loadMore() {
        loadingMore = true;
        final int gen = generation;
        client.fetchActiveLoads(PAGE_SIZE, offset + PAGE_SIZE, sort, filter(), new SupabaseClient.ListCallback() {
            @Override
            public void onSuccess(List<Load> result) {
                if (gen != generation || getContext() == null) return;
                offset += PAGE_SIZE;
                loadingMore = false;
                hasMore = result.size() >= PAGE_SIZE;
                adapter.appendList(withoutTaken(result));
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
        swipe.setRefreshing(false);
        shimmer.stopShimmer();
        shimmer.setVisibility(View.GONE);
    }

    private void showEmpty(int message, int action, Runnable onAction) {
        emptyText.setText(message);
        emptyButton.setText(action);
        emptyButton.setOnClickListener(v -> onAction.run());
        emptyBox.setVisibility(View.VISIBLE);
    }

    private void clearSearch() {
        originInput.setText("");
        destInput.setText("");
        truckType = null;
        reload();
    }

    private void openDetail(Load load) {
        Intent intent = new Intent(requireContext(), LoadDetailActivity.class);
        intent.putExtra(LoadDetailActivity.EXTRA_LOAD_ID, load.id);
        startActivity(intent);
        requireActivity().overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
    }

    private void chooseCountry() {
        String[] options = {
                getString(R.string.scope_all_countries),
                Countries.displayName(LoadlyApplication.getBrowseCountry(requireContext())),
                getString(R.string.scope_pick_country)};
        new AlertDialog.Builder(requireContext())
                .setItems(options, (d, which) -> {
                    if (which == 2) {
                        Ui.pickCountry(requireContext(), code -> {
                            Ui.setCountry(requireContext(), code);
                            allCountries = false;
                            savedOnly = false;
                            reload();
                        });
                        return;
                    }
                    allCountries = which == 0;
                    savedOnly = false;
                    reload();
                })
                .show();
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
                        createLaneAlert();
                    } else {
                        LoadPreferences.removeLaneAlert(requireContext(), which);
                        refreshChips();
                        Toast.makeText(requireContext(), R.string.pro_lane_alert_removed, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void createLaneAlert() {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText origin = new EditText(requireContext());
        origin.setHint(R.string.pro_lane_alert_origin_hint);
        origin.setText(originInput.getText().toString().trim());
        box.addView(origin);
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
                    String o = origin.getText().toString().trim();
                    String dst = dest.getText().toString().trim();
                    if (o.isEmpty() && dst.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.pro_lane_alert_empty_err, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double min = 0;
                    try {
                        min = Double.parseDouble(minPay.getText().toString().trim());
                    } catch (NumberFormatException ignored) {
                        // optional field
                    }
                    LoadPreferences.addLaneAlert(requireContext(), new LoadPreferences.LaneAlert(o, dst, min));
                    refreshChips();
                    Toast.makeText(requireContext(), R.string.pro_lane_alert_saved, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}

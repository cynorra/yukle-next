package com.cynorra.loadly;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.cynorra.loadly.model.Mover;
import com.cynorra.loadly.model.MovingRequest;
import com.cynorra.loadly.network.SupabaseClient;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Home and office moving: carriers browse customers' requests and call them,
 * customers browse moving companies or post their own request.
 */
public class MovingFragment extends Fragment {

    private static final int LIMIT = 50;

    private final SupabaseClient client = new SupabaseClient();
    private final RowAdapter adapter = new RowAdapter();

    private SwipeRefreshLayout swipe;
    private View emptyBox;
    private TextView emptyText, countryChip;
    private Button emptyButton;
    private EditText cityInput;

    private boolean movers = false;
    private boolean allCountries = false;
    private int generation = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_moving, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        swipe = v.findViewById(R.id.swipe);
        emptyBox = v.findViewById(R.id.emptyBox);
        emptyText = v.findViewById(R.id.emptyText);
        emptyButton = v.findViewById(R.id.emptyButton);
        countryChip = v.findViewById(R.id.countryChip);
        cityInput = v.findViewById(R.id.cityInput);

        RecyclerView list = v.findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        swipe.setColorSchemeResources(R.color.accent);
        swipe.setOnRefreshListener(this::reload);

        MaterialButtonToggleGroup mode = v.findViewById(R.id.modeGroup);
        mode.check(movers ? R.id.modeMovers : R.id.modeRequests);
        mode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            movers = checkedId == R.id.modeMovers;
            adapter.submit(new ArrayList<>());
            reload();
        });

        countryChip.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            Ui.setCountry(requireContext(), code);
            allCountries = false;
            reload();
        }));
        cityInput.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            reload();
            return true;
        });
        v.findViewById(R.id.postCta).setOnClickListener(x ->
                ((MarketplaceActivity) requireActivity()).openTab(R.id.nav_post));

        reload();
    }

    void onExternalCountryChanged() {
        if (getView() == null) return;
        allCountries = false;
        reload();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // Coming back (e.g. right after posting a request) shows fresh data.
        if (!hidden && getView() != null) {
            allCountries = false;
            reload();
        }
    }

    @Override
    public void onDestroyView() {
        generation++;
        super.onDestroyView();
    }

    private String country() {
        return allCountries ? null : LoadlyApplication.getBrowseCountry(requireContext());
    }

    private void reload() {
        if (getContext() == null) return;
        final int gen = ++generation;
        String code = LoadlyApplication.getBrowseCountry(requireContext());
        countryChip.setText(allCountries
                ? "🌍 " + getString(R.string.scope_all_countries)
                : (Countries.flagEmoji(code) + " " + Countries.displayName(code)).trim());
        emptyBox.setVisibility(View.GONE);
        swipe.setRefreshing(true);
        final String city = cityInput.getText().toString().trim();

        if (movers) {
            client.fetchMovers(country(), city, LIMIT, new SupabaseClient.MoversCallback() {
                @Override
                public void onSuccess(List<Mover> items) {
                    if (gen != generation || getContext() == null) return;
                    List<Row> rows = new ArrayList<>();
                    for (Mover m : items) rows.add(toRow(m));
                    show(rows, R.string.moving_empty_movers);
                }

                @Override
                public void onError(String message) {
                    if (gen == generation && getContext() != null) showError();
                }
            });
        } else {
            client.fetchMovingRequests(country(), LIMIT, new SupabaseClient.MovingCallback() {
                @Override
                public void onSuccess(List<MovingRequest> items) {
                    if (gen != generation || getContext() == null) return;
                    List<Row> rows = new ArrayList<>();
                    String needle = city.toLowerCase(Locale.getDefault());
                    for (MovingRequest r : items) {
                        String route = (r.originCity + " " + r.destinationCity).toLowerCase(Locale.getDefault());
                        if (route.contains(needle)) rows.add(toRow(r));
                    }
                    show(rows, R.string.moving_empty_requests);
                }

                @Override
                public void onError(String message) {
                    if (gen == generation && getContext() != null) showError();
                }
            });
        }
    }

    private void show(List<Row> rows, int emptyMessage) {
        if (rows.isEmpty() && !allCountries) {
            allCountries = true;
            reload();
            return;
        }
        swipe.setRefreshing(false);
        adapter.submit(rows);
        if (!rows.isEmpty()) return;
        emptyText.setText(emptyMessage);
        if (movers) {
            emptyButton.setText(R.string.more_list_company);
            emptyButton.setOnClickListener(v -> ContactHelper.sendEmail(requireContext(),
                    MoreFragment.SUPPORT_EMAIL, getString(R.string.list_company_subject)));
        } else {
            emptyButton.setText(R.string.moving_submit);
            emptyButton.setOnClickListener(v -> ((MarketplaceActivity) requireActivity()).openTab(R.id.nav_post));
        }
        emptyBox.setVisibility(View.VISIBLE);
    }

    private void showError() {
        swipe.setRefreshing(false);
        adapter.submit(new ArrayList<>());
        emptyText.setText(R.string.moving_load_error);
        emptyButton.setText(R.string.retry);
        emptyButton.setOnClickListener(v -> reload());
        emptyBox.setVisibility(View.VISIBLE);
    }

    private Row toRow(MovingRequest r) {
        Row row = new Row();
        row.title = getString(R.string.route_format, r.originCity, r.destinationCity);
        String countries = Countries.displayName(r.originCountry);
        if (!r.originCountry.equalsIgnoreCase(r.destinationCountry)) {
            countries = getString(R.string.route_format, countries, Countries.displayName(r.destinationCountry));
        }
        row.subtitle = countries;
        StringBuilder detail = new StringBuilder();
        if (r.moveDate != null && !r.moveDate.isEmpty()) detail.append(getString(R.string.moving_date_detail, r.moveDate));
        if (r.homeSize != null && !r.homeSize.isEmpty()) {
            if (detail.length() > 0) detail.append('\n');
            detail.append(getString(R.string.moving_home_size_detail, r.homeSize));
        }
        if (r.itemsNote != null && !r.itemsNote.isEmpty()) {
            if (detail.length() > 0) detail.append('\n');
            detail.append(r.itemsNote);
        }
        row.detail = detail.toString();
        row.contact = r.contact;
        row.countryCode = r.originCountry;
        return row;
    }

    private Row toRow(Mover m) {
        Row row = new Row();
        row.title = m.name + (m.verified ? getString(R.string.moving_verified) : "");
        row.subtitle = getString(R.string.moving_place_format, m.city, Countries.displayName(m.country));
        row.detail = m.serviceRegions != null && !m.serviceRegions.isEmpty()
                ? getString(R.string.moving_serves_detail, m.serviceRegions) : "";
        row.contact = m.contact;
        row.countryCode = m.country;
        return row;
    }

    private static final class Row {
        String title;
        String subtitle;
        String detail;
        String contact;
        String countryCode;
    }

    private static final class RowAdapter extends RecyclerView.Adapter<RowAdapter.VH> {
        private final List<Row> rows = new ArrayList<>();

        void submit(List<Row> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_moving, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Row row = rows.get(position);
            h.title.setText(row.title);
            setOrHide(h.subtitle, row.subtitle);
            setOrHide(h.detail, row.detail);
            setOrHide(h.contactValue, ContactHelper.maskContactPreview(row.contact));
            View.OnClickListener open = v -> ContactHelper.showContactSheetForRaw(
                    v.getContext(), row.title, row.contact, row.countryCode);
            h.contactButton.setOnClickListener(open);
            h.itemView.setOnClickListener(open);
        }

        private static void setOrHide(TextView v, String text) {
            boolean has = text != null && !text.isEmpty();
            v.setVisibility(has ? View.VISIBLE : View.GONE);
            if (has) v.setText(text);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        static final class VH extends RecyclerView.ViewHolder {
            final TextView title, subtitle, detail, contactValue;
            final Button contactButton;

            VH(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.titleText);
                subtitle = itemView.findViewById(R.id.subtitleText);
                detail = itemView.findViewById(R.id.detailText);
                contactValue = itemView.findViewById(R.id.contactValueText);
                contactButton = itemView.findViewById(R.id.contactButton);
            }
        }
    }
}

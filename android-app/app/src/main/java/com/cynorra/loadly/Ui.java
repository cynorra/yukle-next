package com.cynorra.loadly;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shared UI helpers, including a searchable country picker with live load counts and GPS option. */
final class Ui {

    private Ui() {}

    interface CountryListener {
        /** iso2 country code, or null when "All countries" is chosen. */
        void onPicked(String iso2);
    }

    /** Android 15+ draws edge to edge: keep content clear of the system bars and the keyboard. */
    static void applySystemInsets(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    static void styleChip(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_segment_selected : R.drawable.bg_segment_idle);
        chip.setTextColor(chip.getContext().getColor(selected ? R.color.white : R.color.ink_soft));
    }

    static void pickCountry(Context context, CountryListener listener) {
        pickCountry(context, null, false, null, listener);
    }

    /**
     * Searchable country picker dialog.
     * Shows "Use My Location" (optional), "All Countries" (optional), countries with active loads
     * sorted by highest count first, and all remaining countries alphabetically.
     */
    static void pickCountry(Context context,
                            Map<String, Integer> countsByIso2,
                            boolean includeAllOption,
                            Runnable onUseMyLocation,
                            CountryListener listener) {
        final List<Entry> allEntries = new ArrayList<>();
        if (onUseMyLocation != null) {
            allEntries.add(new Entry(ENTRY_GPS, context.getString(R.string.location_use_mine), "gps location konum"));
        }
        if (includeAllOption) {
            int total = 0;
            if (countsByIso2 != null) {
                for (int c : countsByIso2.values()) total += c;
            }
            String label = total > 0
                    ? "🌍 " + context.getString(R.string.scope_all_countries)
                    : "🌍 " + context.getString(R.string.scope_all_countries);
            allEntries.add(new Entry(ENTRY_ALL, label, "all global tum ulkeler"));
        }

        // Countries with active listings first (sorted descending by count)
        if (countsByIso2 != null && !countsByIso2.isEmpty()) {
            for (Map.Entry<String, Integer> e : countsByIso2.entrySet()) {
                String code = e.getKey();
                int count = e.getValue();
                String display = Countries.displayName(code);
                String flag = Countries.flagEmoji(code);
                String label = (flag.isEmpty() ? "" : flag + " ") + display + " (" + count + ")";
                String search = (display + " " + Countries.englishName(code) + " " + code).toLowerCase(Locale.getDefault());
                allEntries.add(new Entry(code, label, search));
            }
        }

        // Remaining countries alphabetically
        for (String code : Countries.allCodes()) {
            if (countsByIso2 != null && countsByIso2.containsKey(code)) continue;
            String display = Countries.displayName(code);
            String flag = Countries.flagEmoji(code);
            String label = (flag.isEmpty() ? "" : flag + " ") + display;
            String search = (display + " " + Countries.englishName(code) + " " + code).toLowerCase(Locale.getDefault());
            allEntries.add(new Entry(code, label, search));
        }

        float d = context.getResources().getDisplayMetrics().density;
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (8 * d));

        EditText searchInput = new EditText(context);
        searchInput.setHint(R.string.country_search_hint);
        searchInput.setSingleLine(true);
        searchInput.setPadding((int) (12 * d), (int) (10 * d), (int) (12 * d), (int) (10 * d));
        container.addView(searchInput);

        List<Entry> filtered = new ArrayList<>(allEntries);
        List<String> labels = new ArrayList<>();
        for (Entry e : filtered) labels.add(e.label);

        ListView listView = new ListView(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (360 * d));
        lp.topMargin = (int) (8 * d);
        listView.setLayoutParams(lp);
        ArrayAdapter<String> listAdapter = new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, labels);
        listView.setAdapter(listAdapter);
        container.addView(listView);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.scope_pick_country)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s.toString().trim().toLowerCase(Locale.getDefault());
                filtered.clear();
                labels.clear();
                for (Entry e : allEntries) {
                    if (q.isEmpty() || e.searchText.contains(q)) {
                        filtered.add(e);
                        labels.add(e.label);
                    }
                }
                listAdapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= filtered.size()) return;
            Entry picked = filtered.get(position);
            dialog.dismiss();
            if (ENTRY_GPS.equals(picked.code)) {
                if (onUseMyLocation != null) onUseMyLocation.run();
            } else if (ENTRY_ALL.equals(picked.code)) {
                listener.onPicked(null);
            } else {
                listener.onPicked(picked.code);
            }
        });

        dialog.show();
    }

    /** Remembers the browsed country and moves the new-listing push topic along with it. */
    static void setCountry(Context context, String iso2) {
        LoadlyApplication.setBrowseCountry(context, iso2);
        LoadlyApplication.updateCountryTopic(context, iso2);
    }

    private static final String ENTRY_GPS = "__GPS__";
    private static final String ENTRY_ALL = "__ALL__";

    private static final class Entry {
        final String code;
        final String label;
        final String searchText;

        Entry(String code, String label, String searchText) {
            this.code = code;
            this.label = label;
            this.searchText = searchText;
        }
    }
}

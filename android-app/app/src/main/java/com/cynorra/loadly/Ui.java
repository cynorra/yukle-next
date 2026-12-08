package com.cynorra.loadly;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;

/** Small UI helpers shared by the screens. */
final class Ui {

    private Ui() {}

    interface CountryListener {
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
        List<String> codes = Countries.allCodes();
        String[] names = new String[codes.size()];
        for (int i = 0; i < names.length; i++) names[i] = Countries.displayName(codes.get(i));
        new AlertDialog.Builder(context)
                .setTitle(R.string.scope_pick_country)
                .setItems(names, (d, which) -> listener.onPicked(codes.get(which)))
                .show();
    }

    /** Remembers the browsed country and moves the new-listing push topic along with it. */
    static void setCountry(Context context, String iso2) {
        LoadlyApplication.setBrowseCountry(context, iso2);
        LoadlyApplication.updateCountryTopic(context, iso2);
    }
}

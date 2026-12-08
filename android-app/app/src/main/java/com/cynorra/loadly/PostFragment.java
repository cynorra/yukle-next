package com.cynorra.loadly;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.cynorra.loadly.network.SupabaseClient;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

/**
 * A customer posts a moving request; carriers see the phone number and call.
 * Commercial freight needs an account, so it is posted on the website.
 */
public class PostFragment extends Fragment {

    private final SupabaseClient client = new SupabaseClient();

    private TextView originCountryView, destCountryView, dateView;
    private EditText originCity, destCity, note, phone;
    private ChipGroup sizeChips;
    private CheckBox consent;
    private Button submit;

    private String originCountry, destCountry, moveDate;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_post, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        originCountryView = v.findViewById(R.id.originCountry);
        destCountryView = v.findViewById(R.id.destCountry);
        dateView = v.findViewById(R.id.moveDate);
        originCity = v.findViewById(R.id.originCity);
        destCity = v.findViewById(R.id.destCity);
        note = v.findViewById(R.id.note);
        phone = v.findViewById(R.id.phone);
        sizeChips = v.findViewById(R.id.sizeChips);
        consent = v.findViewById(R.id.consent);
        submit = v.findViewById(R.id.submit);

        for (String size : getResources().getStringArray(R.array.move_sizes)) {
            Chip chip = new Chip(requireContext());
            chip.setText(size);
            chip.setCheckable(true);
            chip.setId(View.generateViewId());
            sizeChips.addView(chip);
        }

        originCountry = LoadlyApplication.getBrowseCountry(requireContext());
        destCountry = originCountry;
        refreshCountries();

        originCountryView.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            originCountry = code;
            refreshCountries();
        }));
        destCountryView.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            destCountry = code;
            refreshCountries();
        }));
        dateView.setOnClickListener(x -> pickDate());
        v.findViewById(R.id.privacyLink).setOnClickListener(x -> ContactHelper.openPrivacyPolicy(requireContext()));
        v.findViewById(R.id.freightCard).setOnClickListener(x -> {
            String lang = "tr".equals(Locale.getDefault().getLanguage()) ? "tr" : "en";
            ContactHelper.openUrl(requireContext(), "https://loadlyapp.com/" + lang + "/create-load");
        });
        submit.setOnClickListener(x -> submit());
    }

    private void refreshCountries() {
        originCountryView.setText(getString(R.string.moving_origin_country, Countries.displayName(originCountry)) + "  ▾");
        destCountryView.setText(getString(R.string.moving_dest_country, Countries.displayName(destCountry)) + "  ▾");
    }

    private void pickDate() {
        Calendar now = Calendar.getInstance();
        DatePickerDialog dialog = new DatePickerDialog(requireContext(), (picker, y, m, d) -> {
            moveDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            dateView.setText(DateFormat.getDateInstance().format(new GregorianCalendar(y, m, d).getTime()));
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
        dialog.getDatePicker().setMinDate(now.getTimeInMillis() - 1000);
        dialog.show();
    }

    private void submit() {
        String from = originCity.getText().toString().trim();
        String to = destCity.getText().toString().trim();
        String number = phone.getText().toString().trim();
        if (from.isEmpty() || to.isEmpty() || number.isEmpty()) {
            toast(R.string.moving_required);
            return;
        }
        if (number.replaceAll("\\D", "").length() < 7) {
            toast(R.string.post_invalid_phone);
            return;
        }
        // The table only accepts ISO2 codes; a device locale without a region yields none.
        if (originCountry.length() != 2 || destCountry.length() != 2) {
            toast(R.string.scope_pick_country);
            return;
        }
        if (!consent.isChecked()) {
            toast(R.string.moving_kvkk_consent_required);
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("origin_country", originCountry);
            body.put("origin_city", from);
            body.put("destination_country", destCountry);
            body.put("destination_city", to);
            body.put("contact", number);
            if (moveDate != null) body.put("move_date", moveDate);
            Chip size = sizeChips.findViewById(sizeChips.getCheckedChipId());
            if (size != null) body.put("home_size", size.getText().toString());
            String text = note.getText().toString().trim();
            if (!text.isEmpty()) body.put("items_note", text);
        } catch (JSONException e) {
            toast(R.string.moving_post_error);
            return;
        }

        submit.setEnabled(false);
        client.postMovingRequest(body, new SupabaseClient.PostCallback() {
            @Override
            public void onSuccess() {
                if (getView() == null) return;
                submit.setEnabled(true);
                toast(R.string.moving_posted);
                destCity.setText("");
                note.setText("");
                sizeChips.clearCheck();
                consent.setChecked(false);
                moveDate = null;
                dateView.setText("");
                ((MarketplaceActivity) requireActivity()).openTab(R.id.nav_moving);
            }

            @Override
            public void onError(String message) {
                if (getView() == null) return;
                // Keep everything the user typed so they can retry.
                submit.setEnabled(true);
                toast(R.string.moving_post_error);
            }
        });
    }

    private void toast(int message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
    }
}

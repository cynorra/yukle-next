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
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.cynorra.loadly.model.Load;
import com.cynorra.loadly.network.SupabaseClient;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Unified native posting tab:
 * 1) Commercial Freight Load (via /api/mobile/loads)
 * 2) Empty Truck / Available Vehicle (via /api/mobile/loads)
 * 3) Home / Office Moving Request (via Supabase moving_requests)
 * Plus a "My Listings" manager so users can view and close their own active listings.
 */
public class PostFragment extends Fragment {

    private static final int MODE_FREIGHT = 0;
    private static final int MODE_EMPTY_TRUCK = 1;
    private static final int MODE_MOVING = 2;

    private final SupabaseClient client = new SupabaseClient();

    private int mode = MODE_FREIGHT;
    private View freightFieldsContainer, movingFieldsContainer;
    private TextView originCountryView, destCountryView, dateView;
    private EditText originCity, destCity, weightInput, priceInput, companyInput, note, phone;
    private ChipGroup truckTypeChips, sizeChips;
    private CheckBox consent;
    private Button submit;

    private String originCountry, destCountry, moveDate;
    private final Map<Integer, String> chipIdToTruckKey = new LinkedHashMap<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_post, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        freightFieldsContainer = v.findViewById(R.id.freightFieldsContainer);
        movingFieldsContainer = v.findViewById(R.id.movingFieldsContainer);
        originCountryView = v.findViewById(R.id.originCountry);
        destCountryView = v.findViewById(R.id.destCountry);
        dateView = v.findViewById(R.id.moveDate);
        originCity = v.findViewById(R.id.originCity);
        destCity = v.findViewById(R.id.destCity);
        weightInput = v.findViewById(R.id.weightInput);
        priceInput = v.findViewById(R.id.priceInput);
        companyInput = v.findViewById(R.id.companyInput);
        note = v.findViewById(R.id.note);
        phone = v.findViewById(R.id.phone);
        truckTypeChips = v.findViewById(R.id.truckTypeChips);
        sizeChips = v.findViewById(R.id.sizeChips);
        consent = v.findViewById(R.id.consent);
        submit = v.findViewById(R.id.submit);

        // Populate truck type chips
        Map<String, String> truckLabels = TruckTypes.loadLabels(requireContext());
        List<String> addedLabels = new ArrayList<>();
        int firstChipId = View.NO_ID;
        for (Map.Entry<String, String> entry : truckLabels.entrySet()) {
            if (addedLabels.contains(entry.getValue())) continue;
            addedLabels.add(entry.getValue());
            Chip chip = new Chip(requireContext());
            chip.setText(entry.getValue());
            chip.setCheckable(true);
            int id = View.generateViewId();
            chip.setId(id);
            chipIdToTruckKey.put(id, entry.getKey());
            truckTypeChips.addView(chip);
            if (firstChipId == View.NO_ID) firstChipId = id;
        }
        if (firstChipId != View.NO_ID) truckTypeChips.check(firstChipId);

        // Populate home moving size chips
        for (String size : getResources().getStringArray(R.array.move_sizes)) {
            Chip chip = new Chip(requireContext());
            chip.setText(size);
            chip.setCheckable(true);
            chip.setId(View.generateViewId());
            sizeChips.addView(chip);
        }

        // Mode toggle
        MaterialButtonToggleGroup modeGroup = v.findViewById(R.id.postModeGroup);
        modeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.modeEmptyTruck) mode = MODE_EMPTY_TRUCK;
            else if (checkedId == R.id.modeMoving) mode = MODE_MOVING;
            else mode = MODE_FREIGHT;
            updateModeUi();
        });
        updateModeUi();

        originCountry = LoadlyApplication.getBrowseCountry(requireContext());
        destCountry = originCountry;
        String lastCity = LoadlyApplication.getLastCity(requireContext());
        if (lastCity != null && !lastCity.isEmpty()) originCity.setText(lastCity);
        refreshCountries();

        originCountryView.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            if (code != null) {
                originCountry = code;
                refreshCountries();
            }
        }));
        destCountryView.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            if (code != null) {
                destCountry = code;
                refreshCountries();
            }
        }));
        dateView.setOnClickListener(x -> pickDate());
        v.findViewById(R.id.privacyLink).setOnClickListener(x -> ContactHelper.openPrivacyPolicy(requireContext()));
        v.findViewById(R.id.myListingsButton).setOnClickListener(x -> openMyListingsDialog());
        submit.setOnClickListener(x -> submit());
    }

    private void updateModeUi() {
        boolean isMoving = mode == MODE_MOVING;
        freightFieldsContainer.setVisibility(isMoving ? View.GONE : View.VISIBLE);
        movingFieldsContainer.setVisibility(isMoving ? View.VISIBLE : View.GONE);
        if (mode == MODE_EMPTY_TRUCK) {
            submit.setText(R.string.post_submit_empty_truck);
        } else if (mode == MODE_MOVING) {
            submit.setText(R.string.moving_submit);
        } else {
            submit.setText(R.string.post_submit_freight);
        }
    }

    private void refreshCountries() {
        String origFlag = Countries.flagEmoji(originCountry);
        String destFlag = Countries.flagEmoji(destCountry);
        originCountryView.setText(getString(R.string.moving_origin_country,
                (origFlag.isEmpty() ? "" : origFlag + " ") + Countries.displayName(originCountry)) + "  ▾");
        destCountryView.setText(getString(R.string.moving_dest_country,
                (destFlag.isEmpty() ? "" : destFlag + " ") + Countries.displayName(destCountry)) + "  ▾");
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
        if (originCountry.length() != 2 || destCountry.length() != 2) {
            toast(R.string.scope_pick_country);
            return;
        }
        if (!consent.isChecked()) {
            toast(R.string.moving_kvkk_consent_required);
            return;
        }

        if (mode == MODE_MOVING) {
            submitMoving(from, to, number);
        } else {
            submitFreight(from, to, number);
        }
    }

    private void submitFreight(String from, String to, String number) {
        String truckKey = chipIdToTruckKey.get(truckTypeChips.getCheckedChipId());
        if (truckKey == null) truckKey = "tir";

        double weightTon = 20.0;
        String rawWeight = weightInput.getText().toString().trim();
        if (!rawWeight.isEmpty()) {
            try {
                weightTon = Double.parseDouble(rawWeight);
            } catch (NumberFormatException ignored) {}
        }

        Double price = null;
        String rawPrice = priceInput.getText().toString().trim();
        if (!rawPrice.isEmpty()) {
            try {
                price = Double.parseDouble(rawPrice);
            } catch (NumberFormatException ignored) {}
        }

        JSONObject body = new JSONObject();
        try {
            body.put("originCountry", originCountry);
            body.put("originCity", from);
            body.put("destinationCountry", destCountry);
            body.put("destinationCity", to);
            body.put("truckType", truckKey);
            body.put("weightTon", weightTon);
            if (price != null && price > 0) body.put("price", price);
            String company = companyInput.getText().toString().trim();
            if (!company.isEmpty()) body.put("companyName", company);
            body.put("contact", number);
            String text = note.getText().toString().trim();
            if (!text.isEmpty()) body.put("description", text);
            body.put("listingKind", mode == MODE_EMPTY_TRUCK ? "empty_truck" : "freight_load");
            body.put("deviceToken", LoadlyApplication.getOrCreateDeviceToken(requireContext()));
        } catch (JSONException e) {
            toast(R.string.pro_post_error);
            return;
        }

        submit.setEnabled(false);
        client.postFreightLoad(body, new SupabaseClient.PostCallback() {
            @Override
            public void onSuccess() {
                if (getView() == null) return;
                submit.setEnabled(true);
                toast(R.string.pro_post_success);
                destCity.setText("");
                priceInput.setText("");
                note.setText("");
                consent.setChecked(false);
                if (getActivity() instanceof MarketplaceActivity) {
                    MarketplaceActivity act = (MarketplaceActivity) getActivity();
                    act.notifyLoadsChanged();
                    act.openTab(R.id.nav_loads);
                }
            }

            @Override
            public void onError(String message) {
                if (getView() == null) return;
                submit.setEnabled(true);
                toast(R.string.pro_post_error);
            }
        });
    }

    private void submitMoving(String from, String to, String number) {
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
                submit.setEnabled(true);
                toast(R.string.moving_post_error);
            }
        });
    }

    private void openMyListingsDialog() {
        String token = LoadlyApplication.getOrCreateDeviceToken(requireContext());
        Toast.makeText(requireContext(), R.string.post_my_listings_loading, Toast.LENGTH_SHORT).show();
        client.fetchMyPostedLoads(token, new SupabaseClient.ListCallback() {
            @Override
            public void onSuccess(List<Load> loads) {
                if (getContext() == null) return;
                if (loads.isEmpty()) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.post_my_listings)
                            .setMessage(R.string.post_my_listings_empty)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                    return;
                }
                String[] items = new String[loads.size()];
                for (int i = 0; i < loads.size(); i++) {
                    Load l = loads.get(i);
                    items[i] = "✕  " + l.originCity + " → " + l.destinationCity;
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.post_my_listings_tap_close)
                        .setItems(items, (d, which) -> confirmCloseListing(loads.get(which), token))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            }

            @Override
            public void onError(String message) {
                if (getContext() != null) toast(R.string.marketplace_load_error);
            }
        });
    }

    private void confirmCloseListing(Load load, String token) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.post_close_confirm_title)
                .setMessage(load.originCity + " → " + load.destinationCity)
                .setPositiveButton(R.string.post_close_confirm_btn, (d, w) ->
                        client.deleteMyPostedLoad(load.id, token, new SupabaseClient.PostCallback() {
                            @Override
                            public void onSuccess() {
                                if (getContext() == null) return;
                                toast(R.string.post_closed_toast);
                                if (getActivity() instanceof MarketplaceActivity) {
                                    ((MarketplaceActivity) getActivity()).notifyLoadsChanged();
                                }
                            }

                            @Override
                            public void onError(String message) {
                                if (getContext() != null) toast(R.string.pro_post_error);
                            }
                        }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void toast(int message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
    }
}

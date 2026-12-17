package com.cynorra.loadly;

import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

/** Saved loads, notifications, country, support and privacy. The app has no accounts. */
public class MoreFragment extends Fragment {

    static final String SUPPORT_EMAIL = "info@loadlyapp.com";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_more, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        v.findViewById(R.id.rowSaved).setOnClickListener(x ->
                ((MarketplaceActivity) requireActivity()).openSavedLoads());

        CompoundButton notifications = v.findViewById(R.id.notifSwitch);
        notifications.setChecked(LoadlyApplication.isPushEnabled(requireContext()));
        notifications.setOnCheckedChangeListener((button, on) ->
                LoadlyApplication.setPushEnabled(requireContext(), on));

        TextView country = v.findViewById(R.id.rowCountry);
        showCountry(country);
        country.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            if (code != null) {
                Ui.setCountry(requireContext(), code);
                showCountry(country);
                if (getActivity() instanceof MarketplaceActivity) {
                    ((MarketplaceActivity) getActivity()).notifyCountryChanged();
                }
            }
        }));

        v.findViewById(R.id.rowListCompany).setOnClickListener(x -> ContactHelper.sendEmail(
                requireContext(), SUPPORT_EMAIL, getString(R.string.list_company_subject)));
        v.findViewById(R.id.rowSupport).setOnClickListener(x -> ContactHelper.sendEmail(
                requireContext(), SUPPORT_EMAIL, ""));
        v.findViewById(R.id.rowRemove).setOnClickListener(x ->
                ContactHelper.requestKvkkTakedown(requireContext(), null, null, null));
        v.findViewById(R.id.rowPrivacy).setOnClickListener(x -> ContactHelper.openPrivacyPolicy(requireContext()));

        try {
            String version = requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
            ((TextView) v.findViewById(R.id.versionText)).setText(getString(R.string.more_version, version));
        } catch (PackageManager.NameNotFoundException ignored) {
            // our own package always exists
        }
    }

    private void showCountry(TextView row) {
        row.setText(getString(R.string.more_country,
                Countries.displayName(LoadlyApplication.getBrowseCountry(requireContext()))));
    }
}

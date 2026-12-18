package com.cynorra.loadly;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.os.LocaleListCompat;
import androidx.fragment.app.Fragment;

/**
 * Menu & Settings: saved loads, notifications (OS + FCM synced), country, per-app language,
 * support, KVKK/GDPR data removal, UMP ad privacy preferences, privacy policy, and terms.
 */
public class MoreFragment extends Fragment {

    static final String SUPPORT_EMAIL = "info@loadlyapp.com";

    private static final String[] LANG_TAGS = {"", "tr", "en", "de", "ro", "ru", "uk", "it", "ar"};
    private static final String[] LANG_NAMES = {
            null, // resolved via string resource (System default)
            "Türkçe",
            "English",
            "Deutsch",
            "Română",
            "Русский",
            "Українська",
            "Italiano",
            "العربية"
    };

    private CompoundButton notifSwitch;
    private TextView rowCountry;
    private TextView rowLanguage;
    private View rowAdPrivacy;
    private boolean updatingSwitch = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_more, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        v.findViewById(R.id.rowSaved).setOnClickListener(x ->
                ((MarketplaceActivity) requireActivity()).openSavedLoads());

        notifSwitch = v.findViewById(R.id.notifSwitch);
        syncNotificationSwitch();
        notifSwitch.setOnCheckedChangeListener((button, on) -> {
            if (updatingSwitch) return;
            if (on && !NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()) {
                // OS-level notification permission is blocked: guide user to system settings
                updatingSwitch = true;
                button.setChecked(false);
                updatingSwitch = false;
                Toast.makeText(requireContext(), R.string.more_notifications_os_blocked, Toast.LENGTH_LONG).show();
                openSystemNotificationSettings();
                return;
            }
            LoadlyApplication.setPushEnabled(requireContext(), on);
            Toast.makeText(requireContext(),
                    on ? R.string.notifications_enabled_toast : R.string.notifications_disabled_toast,
                    Toast.LENGTH_SHORT).show();
        });

        rowCountry = v.findViewById(R.id.rowCountry);
        showCountry();
        rowCountry.setOnClickListener(x -> Ui.pickCountry(requireContext(), code -> {
            if (code != null) {
                Ui.setCountry(requireContext(), code);
                showCountry();
                if (getActivity() instanceof MarketplaceActivity) {
                    ((MarketplaceActivity) getActivity()).notifyCountryChanged();
                }
            }
        }));

        rowLanguage = v.findViewById(R.id.rowLanguage);
        showLanguage();
        rowLanguage.setOnClickListener(x -> pickLanguage());

        v.findViewById(R.id.rowListCompany).setOnClickListener(x -> ContactHelper.sendEmail(
                requireContext(), SUPPORT_EMAIL, getString(R.string.list_company_subject)));
        v.findViewById(R.id.rowSupport).setOnClickListener(x -> ContactHelper.sendEmail(
                requireContext(), SUPPORT_EMAIL, ""));
        v.findViewById(R.id.rowRemove).setOnClickListener(x ->
                ContactHelper.requestKvkkTakedown(requireContext(), null, null, null));

        rowAdPrivacy = v.findViewById(R.id.rowAdPrivacy);
        refreshAdPrivacyVisibility();
        rowAdPrivacy.setOnClickListener(x -> AdsHelper.showPrivacyOptionsForm(requireActivity(), null));

        v.findViewById(R.id.rowPrivacy).setOnClickListener(x -> ContactHelper.openPrivacyPolicy(requireContext()));
        v.findViewById(R.id.rowTerms).setOnClickListener(x -> ContactHelper.openTermsOfService(requireContext()));

        try {
            String version = requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
            ((TextView) v.findViewById(R.id.versionText)).setText(getString(R.string.more_version, version));
        } catch (PackageManager.NameNotFoundException ignored) {
            // our own package always exists
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getView() != null) {
            syncNotificationSwitch();
            showCountry();
            showLanguage();
            refreshAdPrivacyVisibility();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && getView() != null) {
            syncNotificationSwitch();
            showCountry();
            refreshAdPrivacyVisibility();
        }
    }

    private void syncNotificationSwitch() {
        if (notifSwitch == null || getContext() == null) return;
        boolean osEnabled = NotificationManagerCompat.from(requireContext()).areNotificationsEnabled();
        boolean appEnabled = LoadlyApplication.isPushEnabled(requireContext());
        updatingSwitch = true;
        notifSwitch.setChecked(osEnabled && appEnabled);
        updatingSwitch = false;
    }

    private void openSystemNotificationSettings() {
        try {
            Intent intent = new Intent();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName());
            } else {
                intent.setAction(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(android.net.Uri.parse("package:" + requireContext().getPackageName()));
            }
            startActivity(intent);
        } catch (Exception ignored) {}
    }

    private void refreshAdPrivacyVisibility() {
        if (rowAdPrivacy == null || getActivity() == null) return;
        rowAdPrivacy.setVisibility(AdsHelper.isPrivacyOptionsRequired(requireActivity()) ? View.VISIBLE : View.GONE);
    }

    private void showCountry() {
        if (rowCountry == null || getContext() == null) return;
        String code = LoadlyApplication.getBrowseCountry(requireContext());
        String flag = Countries.flagEmoji(code);
        String label = (flag.isEmpty() ? "" : flag + " ") + Countries.displayName(code);
        rowCountry.setText(getString(R.string.more_country, label));
    }

    private void showLanguage() {
        if (rowLanguage == null || getContext() == null) return;
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        String currentLabel = getString(R.string.more_language_system);
        if (!locales.isEmpty()) {
            String tag = locales.toLanguageTags();
            for (int i = 1; i < LANG_TAGS.length; i++) {
                if (tag.toLowerCase(java.util.Locale.US).startsWith(LANG_TAGS[i])) {
                    currentLabel = LANG_NAMES[i];
                    break;
                }
            }
        }
        rowLanguage.setText(getString(R.string.more_language, currentLabel));
    }

    private void pickLanguage() {
        String[] labels = new String[LANG_NAMES.length];
        labels[0] = getString(R.string.more_language_system);
        System.arraycopy(LANG_NAMES, 1, labels, 1, LANG_NAMES.length - 1);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.more_language_pick_title)
                .setItems(labels, (d, which) -> {
                    String tag = LANG_TAGS[which];
                    LocaleListCompat next = tag.isEmpty()
                            ? LocaleListCompat.getEmptyLocaleList()
                            : LocaleListCompat.forLanguageTags(tag);
                    AppCompatDelegate.setApplicationLocales(next);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}

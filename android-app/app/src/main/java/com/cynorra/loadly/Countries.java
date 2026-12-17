package com.cynorra.loadly;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * ISO 3166 country helpers.
 * Handles CLDR/ICU naming differences across Android versions (e.g. Android 13+ returns
 * "Türkiye" and "Czechia" while scraped DB rows store "Turkey" and "Czech Republic").
 */
public final class Countries {

    private Countries() {}

    public static List<String> allCodes() {
        List<String> codes = new ArrayList<>();
        for (String c : Locale.getISOCountries()) codes.add(c);
        Collections.sort(codes, (a, b) -> displayName(a).compareToIgnoreCase(displayName(b)));
        return codes;
    }

    public static String displayName(String iso2) {
        if (iso2 == null || iso2.isEmpty()) return "";
        String name = new Locale("", iso2.toUpperCase(Locale.US)).getDisplayCountry(Locale.getDefault());
        return name.isEmpty() ? iso2 : name;
    }

    /** Canonical English name matching Supabase loads.origin_country / destination_country. */
    public static String englishName(String iso2) {
        if (iso2 == null || iso2.isEmpty()) return "";
        String code = iso2.toUpperCase(Locale.US);
        switch (code) {
            case "TR": return "Turkey";
            case "CZ": return "Czech Republic";
            case "US": return "United States";
            case "GB": return "United Kingdom";
            case "AE": return "United Arab Emirates";
            case "KR": return "South Korea";
            case "MK": return "North Macedonia";
            case "RU": return "Russia";
            default:
                return new Locale("", code).getDisplayCountry(Locale.ENGLISH);
        }
    }

    /**
     * All possible values stored in Supabase for this ISO2 code (handles ICU 72+ "Türkiye",
     * "Czechia", abbreviations like "USA"/"UK"/"UAE", and raw ISO2 codes).
     */
    public static List<String> queryAliases(String iso2) {
        Set<String> out = new LinkedHashSet<>();
        if (iso2 == null || iso2.trim().isEmpty()) return new ArrayList<>();
        String code = iso2.trim().toUpperCase(Locale.US);

        String canonical = sanitizeForPostgrest(englishName(code));
        if (!canonical.isEmpty()) out.add(canonical);

        String icuEnglish = sanitizeForPostgrest(new Locale("", code).getDisplayCountry(Locale.ENGLISH));
        if (!icuEnglish.isEmpty()) out.add(icuEnglish);

        switch (code) {
            case "TR":
                out.add("Turkey");
                out.add("Türkiye");
                out.add("Turkiye");
                break;
            case "CZ":
                out.add("Czech Republic");
                out.add("Czechia");
                break;
            case "US":
                out.add("United States");
                out.add("USA");
                break;
            case "GB":
                out.add("United Kingdom");
                out.add("UK");
                break;
            case "AE":
                out.add("United Arab Emirates");
                out.add("UAE");
                break;
            case "RU":
                out.add("Russia");
                out.add("Russian Federation");
                break;
            case "MK":
                out.add("North Macedonia");
                out.add("Macedonia");
                break;
            default:
                break;
        }
        out.add(code);
        return new ArrayList<>(out);
    }

    /** Regional-indicator flag emoji for an ISO2 code (e.g. "TR" -> "🇹🇷"). */
    public static String flagEmoji(String iso2) {
        if (iso2 == null || iso2.length() != 2) return "";
        String upper = iso2.toUpperCase(Locale.US);
        char c1 = upper.charAt(0);
        char c2 = upper.charAt(1);
        if (c1 < 'A' || c1 > 'Z' || c2 < 'A' || c2 > 'Z') return "";
        int first = 0x1F1E6 + (c1 - 'A');
        int second = 0x1F1E6 + (c2 - 'A');
        return new String(Character.toChars(first)) + new String(Character.toChars(second));
    }

    private static String sanitizeForPostgrest(String s) {
        if (s == null) return "";
        return s.replace(",", " ").replace("(", "").replace(")", "").trim();
    }
}

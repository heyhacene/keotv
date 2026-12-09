package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

/**
 * Gère la langue de l'application ("auto", "fr", "en") ainsi que
 * l'échelle de police d'accessibilité sur toutes les activités.
 */
public final class AppLocale {

    public static final String PREFS_NAME = "keotv_prefs";
    public static final String PREF_APP_LANG = "pref_app_lang";
    public static final String PREF_FONT_SCALE = "pref_font_scale";

    private AppLocale() {}

    public static String normalizeLang(String lang) {
        if (lang == null) return "auto";
        String lower = lang.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("fr") || lower.startsWith("fr-") || lower.startsWith("fr_")) {
            return "fr";
        }
        if (lower.equals("en") || lower.startsWith("en-") || lower.startsWith("en_")) {
            return "en";
        }
        return "auto";
    }

    public static String getSavedLanguage(Context context) {
        if (context == null) return "auto";
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            return normalizeLang(prefs.getString(PREF_APP_LANG, "auto"));
        } catch (Exception e) {
            return "auto";
        }
    }

    public static Context wrapContext(Context newBase) {
        if (newBase == null) return null;
        try {
            SharedPreferences prefs = newBase.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String lang = normalizeLang(prefs.getString(PREF_APP_LANG, "auto"));
            float scale = prefs.getFloat(PREF_FONT_SCALE, 1.0f);
            boolean hasCustomScale = (scale >= 0.7f && scale <= 1.6f && Math.abs(scale - 1.0f) > 0.01f);
            boolean hasCustomLang = !"auto".equals(lang);

            if (!hasCustomScale && !hasCustomLang) {
                return newBase;
            }
            Configuration config = new Configuration(newBase.getResources().getConfiguration());
            if (hasCustomScale) {
                config.fontScale = scale;
            }
            if ("fr".equals(lang)) {
                Locale fr = Locale.FRENCH;
                Locale.setDefault(fr);
                config.setLocale(fr);
            } else if ("en".equals(lang)) {
                Locale en = Locale.ENGLISH;
                Locale.setDefault(en);
                config.setLocale(en);
            }
            return newBase.createConfigurationContext(config);
        } catch (Exception e) {
            return newBase;
        }
    }
}

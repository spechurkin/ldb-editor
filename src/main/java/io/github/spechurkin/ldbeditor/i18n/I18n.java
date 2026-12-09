package io.github.spechurkin.ldbeditor.i18n;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.prefs.Preferences;

/**
 * ResourceBundle-backed localization supporting English (canonical fallback) and Russian.
 */
public final class I18n {
    public static final String BUNDLE_BASE = "io.github.spechurkin.ldbeditor.i18n.messages";
    public static final Locale EN = Locale.ENGLISH;
    public static final Locale RU = Locale.of("ru");
    public static final List<Locale> SUPPORTED = List.of(EN, RU);

    private static final String PREF_LANG = "ui.language";
    private static final Preferences PREFS = Preferences.userNodeForPackage(I18n.class);

    private static volatile Locale currentLocale = resolveInitialLocale();
    private static volatile ResourceBundle currentBundle = loadBundle(currentLocale);

    private I18n() {
    }

    public static Locale resolveLocale(Locale requested) {
        if (requested != null && "ru".equalsIgnoreCase(requested.getLanguage())) {
            return RU;
        }
        return EN;
    }

    public static Locale getLocale() {
        return currentLocale;
    }

    public static void setLocale(Locale locale) {
        Locale resolved = resolveLocale(locale);
        currentLocale = resolved;
        currentBundle = loadBundle(resolved);
        PREFS.put(PREF_LANG, resolved.getLanguage());
    }

    public static String t(String key) {
        try {
            return currentBundle.getString(key);
        } catch (MissingResourceException e) {
            return "!" + key + "!";
        }
    }

    public static String t(String key, Object... args) {
        String pattern = t(key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        try {
            return new MessageFormat(pattern, currentLocale).format(args);
        } catch (IllegalArgumentException e) {
            return pattern;
        }
    }

    private static Locale resolveInitialLocale() {
        String saved = PREFS.get(PREF_LANG, null);
        if (saved != null && !saved.isBlank()) {
            return resolveLocale(Locale.forLanguageTag(saved));
        }
        return resolveLocale(Locale.getDefault());
    }

    private static ResourceBundle loadBundle(Locale locale) {
        return ResourceBundle.getBundle(BUNDLE_BASE, locale, new NoDefaultFallbackControl());
    }

    /**
     * Prevents Java's ResourceBundle from falling back to the JVM default locale when requesting English.
     */
    private static final class NoDefaultFallbackControl extends ResourceBundle.Control {
        @Override
        public Locale getFallbackLocale(String baseName, Locale locale) {
            return EN.equals(locale) ? null : EN;
        }
    }
}

package io.github.spechurkin.ldbeditor.i18n;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class I18nParityTest {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)}");

    @Test
    void englishAndRussianBundlesHaveIdenticalKeysAndPlaceholders() {
        ResourceBundle en = ResourceBundle.getBundle(I18n.BUNDLE_BASE, Locale.ENGLISH);
        ResourceBundle ru = ResourceBundle.getBundle(I18n.BUNDLE_BASE, Locale.of("ru"));

        Set<String> enKeys = en.keySet();
        Set<String> ruKeys = ru.keySet();
        assertFalse(enKeys.isEmpty());
        assertEquals(enKeys, ruKeys, "en and ru translation keys must match exactly");

        for (String key : enKeys) {
            String enVal = en.getString(key);
            String ruVal = ru.getString(key);
            assertFalse(enVal.isBlank(), "Blank English translation for " + key);
            assertFalse(ruVal.isBlank(), "Blank Russian translation for " + key);
            assertEquals(
                    extractPlaceholders(enVal),
                    extractPlaceholders(ruVal),
                    "Placeholder mismatch for key: " + key
            );
        }
    }

    @Test
    void resolvesLocalesWithEnglishFallback() {
        assertEquals(I18n.RU, I18n.resolveLocale(Locale.forLanguageTag("ru-RU")));
        assertEquals(I18n.EN, I18n.resolveLocale(Locale.forLanguageTag("en-US")));
        assertEquals(I18n.EN, I18n.resolveLocale(Locale.GERMAN));
        assertEquals(I18n.EN, I18n.resolveLocale(null));
    }

    private static Set<String> extractPlaceholders(String text) {
        Set<String> ids = new HashSet<>();
        Matcher m = PLACEHOLDER.matcher(text);
        while (m.find()) {
            ids.add(m.group(1));
        }
        return ids;
    }
}

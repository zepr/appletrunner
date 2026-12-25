/*
 * Copyright 2026 Glenn Sanson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package fr.b0x.appletRunner.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Internationalization helper supporting French and English based on the system locale
 * (overridable via CLI {@code --lang fr|en}).
 */
public final class I18n {

    private static final String BUNDLE_BASE = "i18n.messages";
    private static volatile Locale currentLocale = resolveDefaultLocale(Locale.getDefault());
    private static volatile ResourceBundle bundle = loadBundle(currentLocale);

    private I18n() {
    }

    private static Locale resolveDefaultLocale(Locale locale) {
        if (locale != null && "fr".equalsIgnoreCase(locale.getLanguage())) {
            return Locale.FRENCH;
        }
        return Locale.ENGLISH;
    }

    private static ResourceBundle loadBundle(Locale locale) {
        return ResourceBundle.getBundle(BUNDLE_BASE, locale, ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    public static synchronized void setLocale(Locale locale) {
        currentLocale = resolveDefaultLocale(locale);
        bundle = loadBundle(currentLocale);
    }

    public static synchronized void setLanguage(String lang) {
        if ("fr".equalsIgnoreCase(lang)) {
            setLocale(Locale.FRENCH);
        } else if ("en".equalsIgnoreCase(lang)) {
            setLocale(Locale.ENGLISH);
        } else {
            throw new IllegalArgumentException("Unsupported language: " + lang);
        }
    }

    public static Locale getLocale() {
        return currentLocale;
    }

    public static String get(String key) {
        try {
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            return "!" + key + "!";
        }
    }

    public static String format(String key, Object... args) {
        String pattern = get(key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        return new MessageFormat(pattern, currentLocale).format(args);
    }
}

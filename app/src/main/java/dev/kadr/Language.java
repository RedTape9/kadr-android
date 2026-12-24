package dev.kadr;

import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.*;

import java.util.Locale;

/**
 * The language the app is shown in. Android 13 and later keep the choice themselves and offer it in
 * the system settings too; for older versions it is a setting applied by {@link LocalizedContext}
 * and {@link Screen}.
 */
final class Language {
    private Language() {}

    private static boolean kept() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU;
    }

    /** One of the options of {@link Preferences#LANGUAGE}. */
    static String chosen(Context context) {
        if (kept()) return settings(context).get(Preferences.LANGUAGE);
        LocaleList locales =
                context.getSystemService(LocaleManager.class).getApplicationLocales();
        String language = locales.isEmpty() ? "" : locales.get(0).getLanguage();
        return Preferences.LANGUAGE.options().contains(language) ? language : "";
    }

    static void choose(Screen screen, String tag) {
        if (tag.equals(chosen(screen))) return;
        if (kept()) {
            screen.app().settings.set(Preferences.LANGUAGE, tag);
            screen.recreate();
        } else apply(screen, tag);
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.TIRAMISU)
    private static void apply(Context context, String tag) {
        context.getSystemService(LocaleManager.class)
                .setApplicationLocales(LocaleList.forLanguageTags(tag));
    }

    /** Hands a choice made before the update to Android 13 over to the system. */
    static void migrate(Context context, Settings settings) {
        String tag = settings.get(Preferences.LANGUAGE);
        if (kept() || tag.isEmpty()) return;
        settings.reset(Preferences.LANGUAGE);
        if (chosen(context).isEmpty()) apply(context, tag);
    }

    static String name(Context context, String tag) {
        if (tag.isEmpty()) return context.getString(R.string.language_system);
        Locale locale = Locale.forLanguageTag(tag);
        String name = locale.getDisplayName(locale);
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }

    static Settings settings(Context context) {
        return ((Kadr) context.getApplicationContext()).settings;
    }

    /** What to change about the configuration of the base context, or null. */
    static Configuration override(Context base, Settings settings) {
        Locale given = base.getResources().getConfiguration().getLocales().get(0);
        String tag = kept() ? settings.get(Preferences.LANGUAGE) : "";
        Locale wanted = readable(tag.isEmpty() ? given : Locale.forLanguageTag(tag));
        if (wanted.equals(given)) return null;
        Configuration result = new Configuration();
        result.fontScale = 0;
        result.setLocale(wanted);
        return result;
    }

    /** Time codes use Western digits, so Arabic texts around them do the same. */
    private static Locale readable(Locale locale) {
        return locale.getLanguage().equals("ar")
                ? new Locale.Builder()
                        .setLocale(locale)
                        .setUnicodeLocaleKeyword("nu", "latn")
                        .build()
                : locale;
    }
}

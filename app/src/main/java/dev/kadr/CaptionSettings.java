package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.app.AlertDialog;
import android.content.Context;

import java.util.*;
import java.util.function.Consumer;

/** Languages of sound and subtitles. */
final class CaptionSettings {
    /** What is offered; others can still be typed. */
    private static final List<String> COMMON =
            Arrays.asList(
                    "en", "de", "es", "fr", "it", "pl", "tr", "ru", "uk", "ar", "pt", "nl", "sv",
                    "da", "no", "fi", "cs", "sk", "hu", "ro", "bg", "el", "hr", "sr", "he", "fa",
                    "hi", "id", "vi", "th", "ja", "ko", "zh");

    private CaptionSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(
                R.string.subtitles,
                languages(
                        R.string.captions_audio_language,
                        R.string.captions_audio_language_summary,
                        CaptionPreferences.AUDIO_LANGUAGES,
                        R.string.captions_language_file),
                languages(
                        R.string.captions_language,
                        R.string.captions_language_summary,
                        CaptionPreferences.LANGUAGES,
                        R.string.captions_language_app),
                choice(R.string.captions_mode, 0, CaptionPreferences.MODE, CaptionSettings::mode),
                range(
                        R.string.captions_size,
                        R.string.captions_style_summary,
                        CaptionStyle.SIZE,
                        CaptionStyles::percent),
                toggle(
                        R.string.captions_original,
                        R.string.captions_original_summary,
                        CaptionPreferences.ORIGINAL),
                choice(
                        R.string.captions_encoding,
                        R.string.captions_encoding_summary,
                        CaptionPreferences.ENCODING,
                        CaptionStyles::encoding));
    }

    private static String mode(Context context, TrackRule.Mode mode) {
        return context.getString(
                switch (mode) {
                    case FOREIGN -> R.string.captions_mode_foreign;
                    case ALWAYS -> R.string.captions_mode_always;
                    case FORCED -> R.string.captions_mode_forced;
                    case NEVER -> R.string.captions_mode_never;
                });
    }

    static String name(Context context, String tag) {
        Locale shown = context.getResources().getConfiguration().getLocales().get(0);
        return Locale.forLanguageTag(tag).getDisplayLanguage(shown);
    }

    private static String names(Context context, List<String> tags) {
        StringJoiner result = new StringJoiner(", ");
        for (String tag : tags) result.add(name(context, tag));
        return result.toString();
    }

    private static SettingsEntry languages(
            int title, int summary, Setting<String> setting, int none) {
        return action(
                title,
                summary,
                screen -> {
                    List<String> chosen = TrackRule.languages(screen.app().settings.get(setting));
                    return chosen.isEmpty() ? screen.getString(none) : names(screen, chosen);
                },
                screen -> pick(screen, title, setting));
    }

    private static void pick(SettingsActivity screen, int title, Setting<String> setting) {
        pick(
                screen,
                title,
                TrackRule.languages(screen.app().settings.get(setting)),
                chosen -> {
                    screen.app().settings.set(setting, String.join(",", chosen));
                    screen.refresh();
                });
    }

    /** The order of ticking is the order of preference. */
    static void pick(
            Screen screen, int title, List<String> current, Consumer<List<String>> done) {
        List<String> chosen = new ArrayList<>(current);
        List<String> options = new ArrayList<>(chosen);
        List<String> others = new ArrayList<>(COMMON);
        others.removeAll(chosen);
        others.sort(
                Comparator.comparing(tag -> name(screen, tag), java.text.Collator.getInstance()));
        options.addAll(others);
        boolean[] ticked = new boolean[options.size()];
        Arrays.fill(ticked, 0, chosen.size(), true);
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setMultiChoiceItems(
                        options.stream().map(tag -> name(screen, tag)).toArray(String[]::new),
                        ticked,
                        (dialog, index, on) -> {
                            chosen.remove(options.get(index));
                            if (on) chosen.add(options.get(index));
                        })
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.done, (dialog, button) -> done.accept(chosen))
                .show();
    }
}

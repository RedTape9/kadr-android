package dev.kadr;

import java.util.*;
import java.util.regex.Pattern;

/** Picks tracks by language when nothing was chosen for a video. */
public final class TrackRule {
    /** When subtitles appear by themselves. */
    public enum Mode {
        /** Only if the sound is in a foreign language. Forced ones otherwise. */
        FOREIGN,
        ALWAYS,
        /** Only those that translate signs and foreign passages. */
        FORCED,
        NEVER
    }

    /**
     * @param id only has to be unique within its kind
     * @param language a tag, or empty if unknown
     * @param own whether it is a file beside the video, which somebody has put there on purpose
     */
    public record Option(String id, String language, String name, boolean own) {
        private static final Pattern FORCED =
                Pattern.compile(
                        "(?<!\\p{L})(forced|forcé|forces|erzwungen|forzados?|forzati|signs|foreign|wymuszone|zorunlu|\u0444\u043e\u0440\u0441\\w*)(?!\\p{L})",
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        private static final Pattern EXTRA =
                Pattern.compile(
                        "(?<!\\p{L})(commentary|kommentar|comment\\w*|sdh|cc|hearing|h[oö]rgesch\\w*|descri\\w*|audiodeskription|\u043a\u043e\u043c\u043c\u0435\u043d\u0442\\w*)(?!\\p{L})",
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

        public boolean forced() {
            return FORCED.matcher(name).find();
        }

        /** For the hard of hearing, or a commentary. */
        boolean extra() {
            return EXTRA.matcher(name).find();
        }
    }

    /**
     * @param audio null leaves the choice to the engine
     * @param subtitle null for none
     */
    public record Choice(Option audio, Option subtitle) {}

    private TrackRule() {}

    /**
     * @param playing the sound the engine has picked, or null
     * @param heard languages for the sound, the most wanted first
     * @param read languages the user understands, the most wanted first; decides what is foreign
     */
    public static Choice choose(
            List<Option> audio,
            Option playing,
            List<Option> subtitles,
            List<String> heard,
            List<String> read,
            Mode mode) {
        Option sound = best(audio, heard, false);
        Option result = sound != null ? sound : playing;
        String language = result == null ? "" : result.language();
        return new Choice(sound, subtitle(subtitles, language, read, mode));
    }

    private static Option subtitle(
            List<Option> subtitles, String sound, List<String> read, Mode mode) {
        if (mode == Mode.NEVER) return null;
        List<Option> full = new ArrayList<>(), forced = new ArrayList<>();
        for (Option option : subtitles) (option.forced() ? forced : full).add(option);
        boolean foreign = !sound.isEmpty() && rank(sound, read) < 0;
        boolean unclear = sound.isEmpty();
        if (mode == Mode.ALWAYS || mode == Mode.FOREIGN && (foreign || unclear)) {
            Option found = best(full, read, true);
            // Without knowing the sound, only a file put there on purpose is worth showing.
            if (found != null && (mode == Mode.ALWAYS || foreign || found.own())) return found;
        }
        // Forced ones belong to the sound: they translate what is foreign to its listeners.
        Option best = best(forced, sound.isEmpty() ? read : List.of(sound), true);
        return best != null ? best : foreign ? best(forced, read, false) : null;
    }

    private static int rank(String language, List<String> wanted) {
        for (int i = 0; i < wanted.size(); i++) if (same(language, wanted.get(i))) return i;
        return -1;
    }

    private static boolean same(String a, String b) {
        return a.split("-")[0].equalsIgnoreCase(b.split("-")[0]);
    }

    /**
     * @param unknown whether a file without a language is better than nothing
     */
    private static Option best(List<Option> options, List<String> wanted, boolean unknown) {
        Option best = null;
        int least = Integer.MAX_VALUE;
        for (Option option : options) {
            int rank = rank(option.language(), wanted);
            if (rank < 0 && !(unknown && option.own() && option.language().isEmpty())) continue;
            int cost = (rank < 0 ? wanted.size() : rank) * 4 + (option.extra() ? 2 : 0) + (option.own() ? 0 : 1);
            if (cost < least) {
                least = cost;
                best = option;
            }
        }
        return best;
    }

    /** Languages as the user has typed or picked them. */
    public static List<String> languages(String text) {
        List<String> result = new ArrayList<>();
        for (String part : text.split("[,;\\s]+")) {
            String tag = Languages.tag(part);
            if (!tag.isEmpty() && !result.contains(tag)) result.add(tag);
        }
        return result;
    }

    /** What the name of a file says about its language, such as "Film.de.forced.srt". */
    public static String languageOf(String file, String video) {
        String name = SideFile.stem(file), stem = SideFile.stem(video);
        String rest = name.startsWith(stem) ? name.substring(stem.length()) : name;
        for (String part : rest.split("[^\\p{L}]+")) {
            String tag = part.length() == 2 || part.length() == 3 ? Languages.tag(part) : NAMES.get(part);
            if (tag != null && !tag.isEmpty() && (tag.length() == 2 && KNOWN.contains(tag))) return tag;
        }
        return "";
    }

    private static final Set<String> KNOWN = new HashSet<>(Arrays.asList(Locale.getISOLanguages()));
    private static final Map<String, String> NAMES = new HashMap<>();

    static {
        for (String language : KNOWN)
            for (Locale shown : new Locale[] {Locale.ENGLISH, new Locale(language)})
                NAMES.put(
                        new Locale(language).getDisplayLanguage(shown).toLowerCase(Locale.ROOT),
                        language);
    }
}

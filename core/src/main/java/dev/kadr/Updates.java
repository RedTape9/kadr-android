package dev.kadr;

import java.util.regex.*;

/**
 * Knows whether a newer version was published. It asks at most once a day and names each version
 * only once by itself. Confined to one thread.
 */
public final class Updates {
    public static final Setting<Boolean> CHECK = Setting.toggle("update_check", true);

    /** Answers with the latest published version, without any account. */
    public static final String FEED =
            "https://api.github.com/repos/RedTape9/kadr-android/releases/latest";

    /** All versions with their changes. */
    public static final String RELEASES = "https://github.com/RedTape9/kadr-android/releases";

    private static final Pattern VERSION = Pattern.compile("v?(\\d{1,6}(?:\\.\\d{1,6}){0,3})");
    private static final long DAY = 86_400_000;
    private static final String LAST = "last", LATEST = "latest", NAMED = "named";
    private final Settings settings;
    private final Settings.Store state;
    private final String installed;

    /**
     * @param state only for this class, because it belongs neither to the settings nor in backups
     */
    public Updates(Settings settings, Settings.Store state, String installed) {
        this.settings = settings;
        this.state = state;
        this.installed = installed;
    }

    /** Whether to ask now. Counts as asked, so that a failure is not repeated all day. */
    public boolean due(long now) {
        if (!settings.get(CHECK)) return false;
        String last = state.read(LAST);
        // Nobody needs an update right after installing.
        boolean first = last == null;
        long passed = first ? 0 : now - time(last);
        if (!first && passed >= 0 && passed < DAY) return false;
        state.write(LAST, Long.toString(now));
        return !first;
    }

    private static long time(String saved) {
        try {
            return Long.parseLong(saved);
        } catch (NumberFormatException damaged) {
            return 0;
        }
    }

    /** Takes the answer from {@link #FEED}. Anything unexpected is ignored. */
    public void answer(String json) {
        try {
            var release = Json.map(Json.read(json));
            if (Json.flag(release.get("draft")) || Json.flag(release.get("prerelease"))) return;
            Matcher version = VERSION.matcher(Json.string(release.get("tag_name")));
            if (version.matches()) state.write(LATEST, version.group(1));
        } catch (IllegalArgumentException damaged) {
            // Then the next answer may be better.
        }
    }

    /** The newer version, or null. */
    public String available() {
        String latest = state.read(LATEST);
        boolean known = settings.get(CHECK) && latest != null && VERSION.matcher(latest).matches();
        return known && compare(latest, installed) > 0 ? latest : null;
    }

    /** The newer version if it was not returned here before, otherwise null. */
    public String news() {
        String version = available();
        if (version == null || version.equals(state.read(NAMED))) return null;
        state.write(NAMED, version);
        return version;
    }

    /** Where to download a version. */
    public static String page(String version) {
        return RELEASES + "/tag/v" + version;
    }

    static int compare(String a, String b) {
        String[] left = a.split("\\."), right = b.split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int order = Integer.compare(number(left, i), number(right, i));
            if (order != 0) return order;
        }
        return 0;
    }

    private static int number(String[] parts, int index) {
        String digits = index < parts.length ? parts[index].replaceAll("\\D.*", "") : "";
        return digits.isEmpty() || digits.length() > 9 ? 0 : Integer.parseInt(digits);
    }
}

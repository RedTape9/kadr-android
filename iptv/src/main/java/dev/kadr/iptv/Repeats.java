package dev.kadr.iptv;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recognizes that two broadcasts are the same episode. */
public final class Repeats {
    private static final Pattern EPISODE =
            Pattern.compile("(?i)\\bs\\s*(\\d{1,4})\\s*[.x ]*e\\s*(\\d{1,5})\\b");
    private static final int COMPARED = 200;

    private Repeats() {}

    /**
     * The same for every broadcast of an episode.
     *
     * @return empty if the guide tells too little to be sure
     */
    public static String key(Programme programme) {
        String title = Names.search(programme.title());
        Matcher episode = EPISODE.matcher(programme.episode());
        if (episode.find())
            return title
                    + "|s"
                    + Integer.parseInt(episode.group(1))
                    + "e"
                    + Integer.parseInt(episode.group(2));
        String subtitle = Names.search(programme.subtitle());
        String description = Names.search(programme.description());
        if (subtitle.isEmpty() && description.isEmpty()) return "";
        return title + "|" + subtitle + "|" + Names.limit(description, COMPARED);
    }
}

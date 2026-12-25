package dev.kadr.iptv;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Description of a film or series. Texts are empty and numbers 0 if unknown.
 *
 * @param cast names, usually separated by commas
 * @param rating as the provider writes it
 * @param duration in milliseconds
 * @param trailer web address at YouTube
 * @param poster web address of a picture, usually upright
 * @param backdrop web address of a wide picture
 */
public record Details(
        String plot,
        String cast,
        String director,
        String genre,
        String country,
        String rating,
        int year,
        long duration,
        String trailer,
        String poster,
        String backdrop) {
    private static final Pattern VIDEO =
            Pattern.compile(
                    "(?:https?://(?:www\\.|m\\.)?(?:youtube(?:-nocookie)?\\.com/(?:watch\\?(?:.*&)?v=|embed/|v/)|youtu\\.be/))?"
                            + "([A-Za-z0-9_-]{11})(?:[?&#].*)?");

    /**
     * Providers give an address or just the identifier of a video. Other addresses are refused,
     * because tapping them would open any page.
     */
    static String trailer(String text) {
        Matcher video = VIDEO.matcher(text.trim());
        return video.matches() ? "https://www.youtube.com/watch?v=" + video.group(1) : "";
    }
}

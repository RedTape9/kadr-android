package dev.kadr;

import java.util.*;
import java.util.regex.*;

/**
 * What the name of a file says about the film or episode in it.
 *
 * @param year 0 if unknown
 * @param season -1 if it is no episode; 0 for specials
 * @param episode 0 if it is no episode
 * @param last the last of several episodes in one file, otherwise the same as episode
 * @param detail title of the episode, or empty
 */
public record MediaName(
        Kind kind, String title, int year, int season, int episode, int last, String detail) {
    public enum Kind {
        MOVIE,
        SERIES,
        /** Recordings of a camera and the like, which no catalogue knows. */
        PRIVATE
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String START = "(?<![\\p{L}\\p{N}])", END = "(?![\\p{L}\\p{N}])";
    private static final String SEASON =
            "(?:season|series|staffel|saison|temporada|stagione|sezon|sezona|\u0441\u0435\u0437\u043e\u043d)";
    private static final String EPISODE =
            "(?:episode|episodio|folge|teil|\u00e9pisode|odcinek|b\u00f6l\u00fcm"
                    + "|\u0441\u0435\u0440\u0438\u044f|\u0435\u043f\u0456\u0437\u043e\u0434)";
    private static final Pattern CODE =
            pattern(START + "s(\\d{1,2})[ ._-]*(?:e|ep|x)[ ._]?(\\d{1,4})((?:[ ._]?-?[ ._]?ep?\\d{1,4}|-\\d{1,4}(?!\\d|p" + END + "))*)" + END);
    private static final Pattern CROSS =
            pattern(START + "(\\d{1,2})x(\\d{2,3})((?:-(?:\\d{1,2}x)?\\d{2,3})*)" + END);
    private static final Pattern WORDS =
            pattern(START + SEASON + "[ ._-]*(\\d{1,2})[ .,_-]*(?:" + EPISODE + "|ep?|f)[ ._-]*(\\d{1,4})()" + END);
    private static final Pattern WORDS_AFTER =
            pattern(START + "(\\d{1,2})[ ._-]*(?:\\p{L}{1,2}[ ._-]+)?" + SEASON + "[ .,_-]*(\\d{1,4})[ ._-]*(?:\\p{L}{1,2}[ ._-]+)?" + EPISODE + "()" + END);
    private static final Pattern ALONE =
            pattern(START + "(?:" + EPISODE + "[ ._-]*|ep[ ._]*|e)(\\d{1,4})" + END);
    private static final Pattern DASHED =
            pattern(" - (\\d{2,4})(?:v\\d)?(?= *(?:$|[\\[(]))");
    private static final Pattern NUMBERED = pattern("^(\\d{1,3})(?:[ ._-]+|$)");
    private static final Pattern SEASON_FOLDER =
            pattern("^(?:.*[ ._-])?(?:" + SEASON + "[ ._-]*(\\d{1,2})|s(\\d{1,2})|(\\d{1,2})[ ._-]*" + SEASON + ")(?:[ ._-].*)?$");
    private static final Pattern SPECIALS = pattern("^(?:specials?|extras?)$");
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)((?:19|20)\\d{2})(?![\\dp])");
    private static final Pattern ENCLOSED_YEAR =
            Pattern.compile("[(\\[]((?:19|20)\\d{2})(?:[-–](?:(?:19|20)\\d{2})?)?[)\\]]");
    private static final Pattern TAG =
            pattern(
                    START
                            + "(?:(?:2160|1440|1080|720|576|540|480|360)[pi]|4k|8k|uhd|fhd|qhd|blu-?ray"
                            + "|bd-?rip|br-?rip|bdremux|bd|dvd(?:-?rip|scr|r|\\d)?|web-?dl|web-?rip|web(?=[ .]*(?:h[ .]?26|x26|\\d{3,4}p))|hdtv(?:rip)?|hd-?rip|pdtv|satrip|dsr"
                            + "|tvrip|remux|(?:x|h[ .]?)26[45]|hevc|xvid|divx|avc|av1|vp9|vc-?1|mpeg-?[24]|aac(?:2)?|e?ac3|dts(?:-?hd|-?x)?|truehd"
                            + "|flac|ddp?\\+?[ .]?[257]|dd\\+|atmos|hdr(?:10)?\\+?|dolby|hlg|10-?bit|8-?bit|hi10p?|60fps|50fps"
                            + "|amzn|dsnp|hmax|hulu|3d(?=[ .]*(?:h|sbs|ou|blu))|hsbs|telesync|hdcam|camrip|screener|cd[1-9]|disc ?[1-9])"
                            + END);
    /** Only what stands at the end, because each of them could also be part of a title. */
    private static final Pattern ADDITION =
            pattern(
                    "[ ,_.-]+(?:german|deutsch|english|french|truefrench|vostfr|italian|spanish|castellano|latino"
                            + "|russian|rus|ukr|polish|turkish|arabic|multi\\d?|dual(?: audio)?|dl|ml|dubbed|subbed|"
                            + "ger|eng|ita|esp|fra|nf|internal|proper|repack|real|rerip|limited|extended(?: (?:cut|edition))?|unrated|uncut|uncensored|remastered|theatrical(?: cut)?"
                            + "|director'?s cut|final cut|special edition|collector'?s edition|imax|open matte|complete|criterion|ws|fs|hd|sd|cd ?[1-9]|part\\d{2})$");
    private static final Pattern PRIVATE =
            pattern(
                    "^(?:(?:img|vid|mvi|dsc[fn]?|pxl|mov|wp|gopr|gh\\d\\d|gx\\d\\d|dji|p\\d{4,}|trim|signal|rec)[ ._-]*\\d.*"
                            + "|(?:whatsapp[ ._-]video|screen[ ._-]?record|screenrecorder|camera|video)[ ._-]*(?:\\d.*|ing.*|)"
                            + "|[\\d ._()-]+)$");
    private static final Pattern MEANINGLESS =
            pattern("^(?:movie|film|video|vts.*|\\d{1,5}|title ?\\d*|index|main|feature|)$");
    private static final Pattern SITE =
            pattern("^(?:\\[ *)?(?:www[ .])[\\p{L}\\p{N}-]+[ .][a-z]{2,5}(?: *\\])?[ _-]+");
    private static final Pattern COUNTRY = Pattern.compile("^\\|?\\s*[A-Z]{2,3}\\s*[|:]\\s*(?=\\S)");
    private static final Pattern GROUP = Pattern.compile("^\\[[^\\]]{1,40}\\]\\s*(?=\\S)");

    private static Pattern pattern(String text) {
        return Pattern.compile(text, FLAGS);
    }

    public static MediaName parse(String name) {
        return parse(name, "");
    }

    /**
     * @param path folders above the file, separated by "/"
     */
    public static MediaName parse(String name, String path) {
        String text = Library.isVideo(name, null) ? name.substring(0, name.lastIndexOf('.')) : name;
        if (text.length() > 300) text = text.substring(0, 300);
        text = SITE.matcher(text.replace('\u00a0', ' ').trim()).replaceFirst("");
        boolean spaced = text.indexOf(' ') >= 0;
        text = text.replace('_', ' ');
        if (!spaced) text = text.replace('.', ' ');
        text = COUNTRY.matcher(text).replaceFirst("");
        boolean grouped = GROUP.matcher(text).find();
        text = GROUP.matcher(text).replaceFirst("");
        MediaName episode = episode(text, path, grouped);
        if (episode != null) return episode;
        if (PRIVATE.matcher(text).matches() && year(text, true) == 0) {
            MediaName folder = MEANINGLESS.matcher(text).matches() ? folder(path) : null;
            return folder != null ? folder : film(Kind.PRIVATE, tidy(text), 0);
        }
        MediaName film = film(text);
        if (MEANINGLESS.matcher(film.title()).matches()) {
            MediaName folder = folder(path);
            if (folder != null) return folder;
        }
        return film;
    }

    /** Films often lie in a folder that has the better name; it only counts with a year. */
    private static MediaName folder(String path) {
        String folder = Companions.last(path);
        if (folder.isEmpty()) return null;
        MediaName film = film(folder.indexOf(' ') < 0 ? folder.replace('.', ' ') : folder);
        return film.year() > 0 && !film.title().isEmpty() ? film : null;
    }

    private static MediaName film(Kind kind, String title, int year) {
        return new MediaName(kind, title, year, -1, 0, 0, "");
    }

    private static MediaName film(String text) {
        Matcher tag = TAG.matcher(text);
        int end = text.length();
        while (tag.find())
            if (tag.start() > 0) {
                end = tag.start();
                break;
            }
        boolean cut = end < text.length();
        String head = text.substring(0, end);
        int[] year = findYear(head);
        // Some names mention the year behind the tags.
        if (year == null && cut) {
            int behind = year(text.substring(end), true);
            return film(Kind.MOVIE, title(head, true), behind);
        }
        if (year != null) return film(Kind.MOVIE, title(head.substring(0, year[1]), true), year[0]);
        return film(Kind.MOVIE, title(head, cut), 0);
    }

    /** The year and where it starts, or null. */
    private static int[] findYear(String text) {
        Matcher enclosed = ENCLOSED_YEAR.matcher(text);
        while (enclosed.find())
            if (possible(enclosed.group(1)) && enclosed.start() > 0)
                return new int[] {Integer.parseInt(enclosed.group(1)), enclosed.start()};
        int[] found = null;
        Matcher plain = YEAR.matcher(text);
        while (plain.find()) {
            boolean title = tidy(text.substring(0, plain.start())).isEmpty();
            boolean word =
                    plain.end() == text.length()
                            || !Character.isLetterOrDigit(text.charAt(plain.end()));
            boolean start =
                    plain.start() > 0
                            && !Character.isLetterOrDigit(text.charAt(plain.start() - 1));
            if (!title && word && start && possible(plain.group(1)))
                found = new int[] {Integer.parseInt(plain.group(1)), plain.start()};
        }
        return found;
    }

    private static int year(String text, boolean enclosed) {
        Matcher found = (enclosed ? ENCLOSED_YEAR : YEAR).matcher(text);
        while (found.find()) if (possible(found.group(1))) return Integer.parseInt(found.group(1));
        return 0;
    }

    private static boolean possible(String year) {
        return Integer.parseInt(year) <= Calendar.getInstance().get(Calendar.YEAR) + 1;
    }

    private static MediaName episode(String text, String path, boolean grouped) {
        for (Pattern pattern : new Pattern[] {CODE, WORDS, WORDS_AFTER, CROSS}) {
            Matcher found = pattern.matcher(text);
            if (found.find())
                return episode(
                        text,
                        path,
                        found,
                        Integer.parseInt(found.group(1)),
                        Integer.parseInt(found.group(2)),
                        found.group(3));
        }
        int season = seasonOf(path);
        Matcher alone = ALONE.matcher(text);
        if (alone.find() && (season >= 0 || alone.start() > 0 && !film(text).hasYear()))
            return episode(text, path, alone, season < 0 ? 1 : season, alone.group(1));
        Matcher dashed = DASHED.matcher(text);
        if (dashed.find() && (grouped || season >= 0))
            return episode(text, path, dashed, season < 0 ? 1 : season, dashed.group(1));
        Matcher numbered = NUMBERED.matcher(text);
        if (season >= 0 && numbered.find())
            return episode(text, path, numbered, season, numbered.group(1));
        return null;
    }

    private boolean hasYear() {
        return year > 0;
    }

    private static MediaName episode(
            String text, String path, Matcher found, int season, String number) {
        return episode(text, path, found, season, Integer.parseInt(number), "");
    }

    private static MediaName episode(
            String text, String path, Matcher found, int season, int number, String more) {
        int last = number;
        Matcher further = Pattern.compile("\\d+(?!\\d*x)").matcher(more);
        while (further.find()) last = Math.max(last, Integer.parseInt(further.group()));
        if (last - number > 50) last = number;
        String head = text.substring(0, found.start()), tail = text.substring(found.end());
        Matcher tag = TAG.matcher(tail);
        boolean cut = tag.find();
        if (cut) tail = tail.substring(0, tag.start());
        String series = title(head, true);
        int year = 0;
        if (series.isEmpty()) {
            for (String place = path; !place.isEmpty(); place = Companions.parent(place)) {
                String folder = Companions.last(place);
                if (season(folder) >= 0 && !named(folder)) continue;
                head = beforeSeason(folder.indexOf(' ') < 0 ? folder.replace('.', ' ') : folder);
                break;
            }
        }
        int[] when = findYear(head);
        if (when != null) {
            year = when[0];
            head = head.substring(0, when[1]);
        }
        series = title(head, true);
        return new MediaName(
                Kind.SERIES, series, year, season, number, last, title(tail, cut));
    }

    /** Whether a folder such as "Dark Season 1" names the series as well. */
    private static boolean named(String folder) {
        return !SPECIALS.matcher(folder).matches()
                && !title(beforeSeason(folder), true).isEmpty();
    }

    private static String beforeSeason(String folder) {
        Matcher word =
                pattern(START + "(?:" + SEASON + "[ ._-]*\\d{1,2}|s\\d{1,2}|\\d{1,2}[ ._-]*" + SEASON + ")" + END + ".*$")
                        .matcher(folder);
        return word.replaceFirst("");
    }

    private static int seasonOf(String path) {
        return path.isEmpty() ? -1 : season(Companions.last(path));
    }

    /** The season a folder is named after, 0 for specials, or -1. */
    static int season(String folder) {
        if (SPECIALS.matcher(folder).matches()) return 0;
        Matcher found = SEASON_FOLDER.matcher(folder);
        if (!found.matches()) return -1;
        for (int i = 1; i <= 3; i++)
            if (found.group(i) != null) return Integer.parseInt(found.group(i));
        return -1;
    }

    private static String title(String text, boolean additions) {
        String title = text.replaceAll("\\[[^\\]]*\\]|\\{[^}]*\\}", " ");
        title = tidy(title);
        while (additions) {
            Matcher found = ADDITION.matcher(title);
            if (!found.find() || found.start() == 0) break;
            title = tidy(title.substring(0, found.start()));
        }
        return title;
    }

    private static String tidy(String text) {
        return text.replaceAll("\\s+", " ")
                .replaceAll("\\(\\s*\\)", "")
                .replaceAll("^[\\s\\-–—_.,:|)\\]]+|[\\s\\-–—_,:|(\\[]+$", "")
                .replaceAll("(?<=\\s|\\p{L}{4})\\.$", "")
                .trim();
    }

    /** The same for all episodes of a series; empty where nothing can be looked up. */
    public String key() {
        String name = SearchText.key(title);
        if (kind == Kind.PRIVATE || name.isEmpty()) return "";
        return (kind == Kind.SERIES ? "s " : "m ") + name + (year > 0 ? " " + year : "");
    }
}

package dev.kadr;

import java.util.*;
import java.util.regex.*;

/** All subtitles of one file: SubRip, WebVTT, SubStation Alpha and its successor. */
public final class Captions {
    private static final int MOST = 100_000;
    private static final Pattern TIME =
            Pattern.compile(
                    "((?:\\d{1,3}:)?\\d{1,2}:\\d{1,2}[,.:]\\d{1,3})\\s*-{1,2}>\\s*"
                            + "((?:\\d{1,3}:)?\\d{1,2}:\\d{1,2}[,.:]\\d{1,3})(.*)");
    private static final Cue.Run PLAIN = new Cue.Run("");
    private final List<Cue> cues;
    /** The latest end of all subtitles up to this one. */
    private final long[] ends;

    private Captions(List<Cue> cues) {
        cues.removeIf(cue -> cue.runs().isEmpty() || cue.end() <= cue.start());
        cues.sort(Comparator.comparingLong(Cue::start));
        this.cues = Collections.unmodifiableList(cues);
        ends = new long[cues.size()];
        long latest = 0;
        for (int i = 0; i < ends.length; i++) ends[i] = latest = Math.max(latest, cues.get(i).end());
    }

    static Captions of(List<Cue> cues) {
        return new Captions(new ArrayList<>(cues));
    }

    public List<Cue> cues() {
        return cues;
    }

    /** What is to be seen at a time, in the order of the file. */
    public List<Cue> at(long time) {
        int low = 0, high = cues.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (cues.get(middle).start() <= time) low = middle + 1;
            else high = middle;
        }
        LinkedList<Cue> result = new LinkedList<>();
        for (int i = low - 1; i >= 0 && ends[i] > time; i--)
            if (cues.get(i).end() > time) result.addFirst(cues.get(i));
        return result;
    }

    /** Whether files of this name can be read here; the others are left to the engine. */
    public static boolean readable(String name) {
        return List.of("srt", "vtt", "ass", "ssa").contains(SideFile.extension(name));
    }

    /** Whether the file brings its own look. */
    public static boolean styled(String name) {
        return List.of("ass", "ssa").contains(SideFile.extension(name));
    }

    /** The content decides, because names are often wrong. No subtitles if nothing fits. */
    public static Captions parse(String text) {
        String start = text.substring(0, Math.min(4096, text.length()));
        List<String> lines = Arrays.asList(text.split("\r\n|\r|\n", -1));
        if (start.contains("[Script Info]") || start.contains("[Events]"))
            return new Captions(new Ass().read(lines));
        return new Captions(timed(lines, start.startsWith("WEBVTT")));
    }

    private static List<Cue> timed(List<String> lines, boolean web) {
        List<Cue> result = new ArrayList<>();
        for (int i = 0; i < lines.size() && result.size() < MOST; i++) {
            Matcher time = TIME.matcher(lines.get(i).trim());
            if (!time.matches()) continue;
            StringBuilder text = new StringBuilder();
            while (i + 1 < lines.size()) {
                String next = lines.get(i + 1);
                if (next.trim().isEmpty() && !continued(lines, i + 1, web)) break;
                // Some files forget the empty line in front of the next number.
                if (time(next) || next.trim().matches("\\d{1,6}") && i + 2 < lines.size() && time(lines.get(i + 2)))
                    break;
                if (text.length() > 0) text.append('\n');
                text.append(next.trim());
                i++;
            }
            int place = web ? place(time.group(3)) : Cue.BELOW;
            result.add(
                    CueText.read(
                            millis(time.group(1)), millis(time.group(2)), text.toString(), PLAIN, place));
        }
        return result;
    }

    private static boolean time(String line) {
        return line.contains(">") && TIME.matcher(line.trim()).matches();
    }

    /** SubRip files may contain empty lines inside a text; the next number tells the end. */
    private static boolean continued(List<String> lines, int empty, boolean web) {
        if (web || empty + 1 >= lines.size()) return false;
        String next = lines.get(empty + 1).trim();
        return !next.isEmpty() && !next.matches("\\d{1,6}") && !time(next);
    }

    /** Only tells above from below; exact positions depend on fonts anyway. */
    private static int place(String settings) {
        Matcher line = Pattern.compile("line:(-?\\d{1,3})(?:\\.\\d+)?(%?)").matcher(settings);
        if (!line.find()) return Cue.BELOW;
        int value = Integer.parseInt(line.group(1));
        boolean above = line.group(2).isEmpty() ? value >= 0 && value < 6 : value < 40;
        return above ? 8 : Cue.BELOW;
    }

    /** Hours are optional; digits behind the last mark are a fraction. */
    static long millis(String text) {
        String[] parts = text.split("[:,.]");
        String fraction = (parts[parts.length - 1] + "00").substring(0, 3);
        long seconds = 0;
        for (int i = 0; i < parts.length - 1; i++) seconds = seconds * 60 + Integer.parseInt(parts[i]);
        return seconds * 1000 + Integer.parseInt(fraction);
    }

    /** Reads styles as far as they carry meaning: italics, bold, colour and place. */
    static final class Ass {
        private record Style(Cue.Run look, int place) {}

        private final Map<String, Style> styles = new HashMap<>();
        private final List<Cue> result = new ArrayList<>();
        private List<String> format = List.of();
        private boolean old;

        List<Cue> read(List<String> lines) {
            for (String line : lines) {
                int colon = line.indexOf(':');
                if (line.startsWith("[")) {
                    old = old || line.trim().equalsIgnoreCase("[V4 Styles]");
                    format = List.of();
                } else if (colon > 0 && result.size() < MOST) {
                    String value = line.substring(colon + 1).trim();
                    switch (line.substring(0, colon).trim()) {
                        case "Format" -> format = Arrays.asList(value.split("\\s*,\\s*"));
                        case "Style" -> style(fields(value));
                        case "Dialogue" -> dialogue(fields(value));
                        default -> {}
                    }
                }
            }
            return result;
        }

        /** The last field may contain commas. */
        private Map<String, String> fields(String line) {
            String[] values = line.split(",", Math.max(1, format.size()));
            Map<String, String> fields = new HashMap<>();
            for (int i = 0; i < values.length && i < format.size(); i++)
                fields.put(format.get(i), values[i]);
            return fields;
        }

        private static int number(Map<String, String> fields, String name) {
            String value = fields.getOrDefault(name, "").trim();
            return value.matches("-?\\d{1,5}") ? Integer.parseInt(value) : 0;
        }

        /** An event the way Matroska stores it: without times, with a number in front. */
        Cue event(long start, long end, String line) {
            String[] fields = line.split(",", 9);
            return fields.length < 9 ? null : event(start, end, fields[2], fields[8]);
        }

        private Cue event(long start, long end, String name, String text) {
            Style style =
                    styles.getOrDefault(
                            name.trim().replaceFirst("^\\*", ""), new Style(PLAIN, Cue.BELOW));
            String plain =
                    text.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", "\u00a0");
            return CueText.read(start, end, plain, style.look(), style.place());
        }

        private void style(Map<String, String> fields) {
            int place = number(fields, "Alignment");
            if (old) place = CueText.oldPlace(Math.max(1, Math.min(11, place)));
            Cue.Run look =
                    new Cue.Run(
                            "",
                            number(fields, "Bold") != 0,
                            number(fields, "Italic") != 0,
                            number(fields, "Underline") != 0,
                            CueText.color(fields.getOrDefault("PrimaryColour", "").trim()));
            styles.put(
                    fields.getOrDefault("Name", "").trim(),
                    new Style(look, place >= 1 && place <= 9 ? place : Cue.BELOW));
        }

        private void dialogue(Map<String, String> fields) {
            String start = fields.getOrDefault("Start", "").trim();
            String end = fields.getOrDefault("End", "").trim();
            String time = "\\d{1,2}:\\d{1,2}:\\d{1,2}[.:]\\d{1,3}";
            if (!start.matches(time) || !end.matches(time)) return;
            result.add(
                    event(
                            millis(start),
                            millis(end),
                            fields.getOrDefault("Style", ""),
                            fields.getOrDefault("Text", "")));
        }
    }
}

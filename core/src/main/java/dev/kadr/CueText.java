package dev.kadr;

import java.util.*;
import java.util.regex.*;

/** Reads the marks inside the text of a subtitle, both the ones in angle and in curly brackets. */
final class CueText {
    private static final int LONGEST = 4000;
    private static final Pattern MARK =
            Pattern.compile("<(/?)([a-zA-Z0-9]*)([^>]{0,200})>|\\{([^}]{0,1000})\\}");
    private static final Pattern COLOR =
            Pattern.compile("color\\s*=\\s*[\"']?#?([0-9a-fA-F]{6})", Pattern.CASE_INSENSITIVE);
    private static final Pattern OVERRIDE = Pattern.compile("\\\\(an?|i|b|u|p|c|1c|r|pos|move)(\\(?[^\\\\]*)");
    private final List<Cue.Run> runs = new ArrayList<>();
    private boolean bold, italic, underline, drawing;
    private int color = -1;
    private int place;

    private CueText(Cue.Run style, int place) {
        bold = style.bold();
        italic = style.italic();
        underline = style.underline();
        color = style.color();
        this.place = place;
    }

    static Cue read(long start, long end, String text, Cue.Run style, int place) {
        CueText reader = new CueText(style, place);
        reader.parse(text.length() > LONGEST ? text.substring(0, LONGEST) : text, style);
        reader.trim();
        return new Cue(start, end, reader.runs, reader.place);
    }

    private void parse(String text, Cue.Run style) {
        Matcher mark = MARK.matcher(text);
        int from = 0;
        while (mark.find()) {
            boolean curly = mark.group(4) != null;
            String name = curly ? "" : mark.group(2).toLowerCase(Locale.ROOT);
            // A lonely bracket is text, such as "a < b > c".
            if (!curly && name.isEmpty() && mark.group(1).isEmpty()) continue;
            if (curly && mark.group(4).indexOf('\\') < 0) continue;
            add(text.substring(from, mark.start()));
            from = mark.end();
            if (curly) override(mark.group(4), style);
            else tag(name, mark.group(1).isEmpty(), mark.group(3));
        }
        add(text.substring(from));
    }

    private void tag(String name, boolean on, String attributes) {
        switch (name) {
            case "b" -> bold = on;
            case "i" -> italic = on;
            case "u" -> underline = on;
            case "font" -> {
                Matcher found = COLOR.matcher(attributes);
                color = on && found.find() ? Integer.parseInt(found.group(1), 16) : -1;
            }
            default -> {}
        }
    }

    private void override(String codes, Cue.Run style) {
        Matcher code = OVERRIDE.matcher(codes);
        while (code.find()) {
            String value = code.group(2).trim();
            int number = value.matches("\\d{1,4}") ? Integer.parseInt(value) : -1;
            switch (code.group(1)) {
                case "i" -> italic = number > 0;
                // Weights such as 700 count as well.
                case "b" -> bold = number == 1 || number >= 600;
                case "u" -> underline = number > 0;
                case "p" -> drawing = number > 0;
                case "an" -> {
                    if (number >= 1 && number <= 9) place = number;
                }
                case "a" -> {
                    if (number >= 1 && number <= 11) place = oldPlace(number);
                }
                case "c", "1c" -> color = color(value);
                case "r" -> {
                    bold = style.bold();
                    italic = style.italic();
                    underline = style.underline();
                    color = style.color();
                }
                default -> {}
            }
        }
    }

    /** SubStation Alpha 4 counts differently: 1 to 3 below, 5 to 7 above, 9 to 11 in the middle. */
    static int oldPlace(int number) {
        int column = Math.max(1, number & 3);
        return number >= 9 ? column + 3 : number >= 5 ? column + 6 : column;
    }

    /** Written as &HBBGGRR&; -1 for the usual white. */
    static int color(String value) {
        Matcher hex = Pattern.compile("&?H?([0-9a-fA-F]{1,8})&?").matcher(value);
        if (!hex.matches()) return -1;
        int bgr = (int) (Long.parseLong(hex.group(1), 16) & 0xffffff);
        int rgb = (bgr & 0xff) << 16 | bgr & 0xff00 | bgr >> 16;
        return rgb == 0xffffff ? -1 : rgb;
    }

    private void add(String text) {
        if (drawing || text.isEmpty()) return;
        String plain = unescape(text);
        Cue.Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
        Cue.Run run = new Cue.Run(plain, bold, italic, underline, color);
        if (last != null && last.equals(new Cue.Run(last.text(), bold, italic, underline, color)))
            runs.set(
                    runs.size() - 1,
                    new Cue.Run(last.text() + plain, bold, italic, underline, color));
        else runs.add(run);
    }

    private static String unescape(String text) {
        if (text.indexOf('&') < 0) return text;
        return text.replace("&nbsp;", "\u00a0")
                .replace("&lrm;", "\u200e")
                .replace("&rlm;", "\u200f")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&");
    }

    private void trim() {
        while (!runs.isEmpty() && runs.get(0).text().trim().isEmpty()) runs.remove(0);
        while (!runs.isEmpty() && runs.get(runs.size() - 1).text().trim().isEmpty())
            runs.remove(runs.size() - 1);
        if (runs.isEmpty()) return;
        set(0, runs.get(0).text().replaceAll("^\\s+", ""));
        int last = runs.size() - 1;
        set(last, runs.get(last).text().replaceAll("\\s+$", ""));
    }

    private void set(int index, String text) {
        Cue.Run run = runs.get(index);
        runs.set(index, new Cue.Run(text, run.bold(), run.italic(), run.underline(), run.color()));
    }
}

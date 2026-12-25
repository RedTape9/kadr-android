package dev.kadr;

import java.util.List;

/**
 * One subtitle.
 *
 * @param start in milliseconds
 * @param place as on a number pad: 2 is below, 8 above, 5 in the middle
 */
public record Cue(long start, long end, List<Run> runs, int place) {
    public static final int BELOW = 2;

    /**
     * Text of one style. Line breaks are part of the text.
     *
     * @param color 0xRRGGBB, or -1 for the usual one
     */
    public record Run(String text, boolean bold, boolean italic, boolean underline, int color) {
        public Run(String text) {
            this(text, false, false, false, -1);
        }
    }

    public Cue {
        runs = List.copyOf(runs);
    }

    public String text() {
        StringBuilder result = new StringBuilder();
        for (Run run : runs) result.append(run.text());
        return result.toString();
    }
}

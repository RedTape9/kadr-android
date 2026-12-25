package dev.kadr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Ten bands and a preamplifier, all in decibels. */
public record Equalizer(float preamp, List<Float> bands) {
    public static final int BANDS = 10;
    public static final float LIMIT = 20;

    public record Preset(String name, Equalizer equalizer) {}

    public Equalizer {
        if (bands.size() != BANDS) throw new IllegalArgumentException("Needs " + BANDS + " bands");
        preamp = limit(preamp);
        bands =
                Collections.unmodifiableList(
                        bands.stream().map(Equalizer::limit).collect(Collectors.toList()));
    }

    public static Equalizer flat() {
        return new Equalizer(0, Collections.nCopies(BANDS, 0f));
    }

    public Equalizer withPreamp(float value) {
        return new Equalizer(value, bands);
    }

    public Equalizer withBand(int band, float value) {
        List<Float> changed = new ArrayList<>(bands);
        changed.set(band, value);
        return new Equalizer(preamp, changed);
    }

    /** Read by {@link #parse}. */
    public String text() {
        StringBuilder result = new StringBuilder().append(preamp);
        for (float band : bands) result.append(' ').append(band);
        return result.toString();
    }

    /** Null if the text is damaged. */
    public static Equalizer parse(String text) {
        String[] numbers = text.split(" ");
        if (numbers.length != BANDS + 1) return null;
        try {
            List<Float> bands = new ArrayList<>();
            for (int i = 1; i <= BANDS; i++) bands.add(Float.valueOf(numbers[i]));
            return new Equalizer(Float.parseFloat(numbers[0]), bands);
        } catch (NumberFormatException damaged) {
            return null;
        }
    }

    private static float limit(float value) {
        return Float.isFinite(value) ? Math.max(-LIMIT, Math.min(LIMIT, value)) : 0;
    }
}

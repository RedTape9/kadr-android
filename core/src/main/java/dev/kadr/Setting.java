package dev.kadr;

import java.util.*;
import java.util.function.*;

/** A typed preference. Its key and written form are stored, so they must not change. */
public class Setting<T> {
    private final String key;
    private final T fallback;
    private final Function<String, T> parse;
    private final UnaryOperator<T> limit;

    /**
     * @param parse may throw or return null for text it does not understand
     * @param limit brings a value into the allowed range or throws
     */
    private Setting(
            String key, T fallback, Function<String, T> parse, UnaryOperator<T> limit) {
        this.key = key;
        this.fallback = fallback;
        this.parse = parse;
        this.limit = limit;
    }

    public static Setting<Boolean> toggle(String key, boolean fallback) {
        return new Setting<>(
                key,
                fallback,
                raw -> raw.equals("true") ? Boolean.TRUE : raw.equals("false") ? false : null,
                value -> value);
    }

    public static Setting<String> text(String key, String fallback, int maxLength) {
        return new Setting<>(
                key,
                fallback,
                raw -> raw,
                value -> {
                    String text = value.trim();
                    return text.length() > maxLength ? text.substring(0, maxLength) : text;
                });
    }

    public static Range range(String key, int min, int max, int step, int fallback) {
        return new Range(key, min, max, step, fallback);
    }

    public static <T> Choice<T> choice(String key, List<T> options, T fallback) {
        return new Choice<>(key, options, fallback);
    }

    /** A whole number between two bounds, in steps counted from the lower one. */
    public static final class Range extends Setting<Integer> {
        public final int min, max, step;

        private Range(String key, int min, int max, int step, int fallback) {
            super(
                    key,
                    fallback,
                    Integer::valueOf,
                    value -> {
                        int inside = Math.max(min, Math.min(max, value));
                        return min + Math.round((inside - min) / (float) step) * step;
                    });
            this.min = min;
            this.max = max;
            this.step = step;
        }
    }

    /** One of a fixed list of options, stored in their written form. */
    public static final class Choice<T> extends Setting<T> {
        private final List<T> options;

        private Choice(String key, List<T> options, T fallback) {
            super(
                    key,
                    fallback,
                    raw -> {
                        for (T option : options) if (option.toString().equals(raw)) return option;
                        return null;
                    },
                    value -> {
                        if (!options.contains(value))
                            throw new IllegalArgumentException("Unknown option for " + key);
                        return value;
                    });
            this.options = Collections.unmodifiableList(new ArrayList<>(options));
        }

        public List<T> options() {
            return options;
        }
    }

    public String key() {
        return key;
    }

    public T fallback() {
        return fallback;
    }

    T limit(T value) {
        return limit.apply(value);
    }

    /** Damaged or outdated values count as unset. */
    T read(String raw) {
        if (raw == null) return fallback;
        try {
            T value = parse.apply(raw);
            return value == null ? fallback : limit.apply(value);
        } catch (IllegalArgumentException damaged) {
            return fallback;
        }
    }
}

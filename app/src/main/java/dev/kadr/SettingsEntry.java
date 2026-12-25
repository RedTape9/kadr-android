package dev.kadr;

import android.content.Context;

import java.util.*;
import java.util.function.*;

/**
 * One row of the settings screen: what it says and what it does. A page is a row that opens more
 * rows. Titles identify rows, so no two rows of a page may share one.
 */
final class SettingsEntry {
    final int title, summary;
    private final Function<Screen, String> value;
    private final Predicate<Screen> checked;
    private final Consumer<SettingsActivity> action;
    final List<SettingsEntry> children;

    private Predicate<Screen> shown = screen -> true;

    private SettingsEntry(
            int title,
            int summary,
            Function<Screen, String> value,
            Predicate<Screen> checked,
            Consumer<SettingsActivity> action,
            List<SettingsEntry> children) {
        this.title = title;
        this.summary = summary;
        this.value = value;
        this.checked = checked;
        this.action = action;
        this.children = children;
    }

    static SettingsEntry page(int title, SettingsEntry... children) {
        return new SettingsEntry(title, 0, null, null, null, Arrays.asList(children));
    }

    static SettingsEntry toggle(int title, int summary, Setting<Boolean> setting) {
        return new SettingsEntry(
                title,
                summary,
                null,
                screen -> screen.app().settings.get(setting),
                screen -> {
                    Settings settings = screen.app().settings;
                    settings.set(setting, !settings.get(setting));
                },
                List.of());
    }

    /** For switches that need more than being stored. */
    static SettingsEntry toggle(
            int title, int summary, Predicate<Screen> read, Consumer<SettingsActivity> flip) {
        return new SettingsEntry(title, summary, null, read, flip, List.of());
    }

    /** Lets the screen decide what a change means. */
    static SettingsEntry toggle(
            int title,
            int summary,
            Setting<Boolean> setting,
            BiConsumer<SettingsActivity, Boolean> write) {
        return new SettingsEntry(
                title,
                summary,
                null,
                screen -> screen.app().settings.get(setting),
                screen -> write.accept(screen, !screen.app().settings.get(setting)),
                List.of());
    }

    static <T> SettingsEntry choice(
            int title,
            int summary,
            Setting.Choice<T> setting,
            BiFunction<Context, T, String> label) {
        return choice(
                title,
                summary,
                setting.options(),
                label,
                screen -> screen.app().settings.get(setting),
                (screen, value) -> screen.app().settings.set(setting, value));
    }

    /** For values that are kept elsewhere or need more than being stored. */
    static <T> SettingsEntry choice(
            int title,
            int summary,
            List<T> options,
            BiFunction<Context, T, String> label,
            Function<Screen, T> read,
            BiConsumer<SettingsActivity, T> write) {
        return new SettingsEntry(
                title,
                summary,
                screen -> label.apply(screen, read.apply(screen)),
                null,
                screen ->
                        SettingsDialogs.choice(
                                screen,
                                title,
                                options.stream()
                                        .map(option -> label.apply(screen, option))
                                        .toArray(String[]::new),
                                options.indexOf(read.apply(screen)),
                                index -> write.accept(screen, options.get(index))),
                List.of());
    }

    static SettingsEntry range(
            int title,
            int summary,
            Setting.Range setting,
            BiFunction<Context, Integer, String> label) {
        return new SettingsEntry(
                title,
                summary,
                screen -> label.apply(screen, screen.app().settings.get(setting)),
                null,
                screen -> SettingsDialogs.range(screen, title, setting, label),
                List.of());
    }

    static SettingsEntry text(int title, int summary, Setting<String> setting) {
        return new SettingsEntry(
                title,
                summary,
                screen -> screen.app().settings.get(setting),
                null,
                screen -> SettingsDialogs.text(screen, title, setting),
                List.of());
    }

    /** For values that are changed in a dialog of their own. */
    static SettingsEntry detail(
            int title,
            int summary,
            Function<Screen, String> value,
            Consumer<SettingsActivity> action) {
        return new SettingsEntry(title, summary, value, null, action, List.of());
    }

    static SettingsEntry action(int title, int summary, Consumer<SettingsActivity> action) {
        return new SettingsEntry(title, summary, null, null, action, List.of());
    }

    /** An action that also shows a value, unless it is null. */
    static SettingsEntry action(
            int title,
            int summary,
            Function<Screen, String> value,
            Consumer<SettingsActivity> action) {
        return new SettingsEntry(title, summary, value, null, action, List.of());
    }

    /** Only shows a value. */
    static SettingsEntry info(int title, Function<Screen, String> value) {
        return new SettingsEntry(title, 0, value, null, null, List.of());
    }

    /** Shows the row only where it has an effect. */
    SettingsEntry when(Predicate<Screen> condition) {
        shown = condition;
        return this;
    }

    boolean shown(Screen screen) {
        return shown.test(screen);
    }

    /** Null if the row has no value. */
    String value(Screen screen) {
        return value == null ? null : value.apply(screen);
    }

    /** Null if the row is not a switch. */
    Boolean checked(Screen screen) {
        return checked == null ? null : checked.test(screen);
    }

    boolean opens() {
        return action != null || !children.isEmpty();
    }

    void open(SettingsActivity screen) {
        if (!children.isEmpty()) screen.enter(this);
        else if (action != null) action.accept(screen);
    }
}

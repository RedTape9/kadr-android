package dev.kadr;

import java.util.*;
import java.util.function.Function;

/** Prepares and starts kids mode. */
final class KidsMenu extends PlayerMenu {
    KidsMenu(PlayerActivity screen) {
        super(screen);
    }

    void show() {
        screen.panel.show(text(R.string.kids_mode), this::rows);
    }

    private void rows(PlayerPanel panel) {
        panel.action(text(R.string.kids_start), "", this::start);
        limit(panel, R.string.kids_minutes, KidsPreferences.MINUTES, this::minutes);
        limit(panel, R.string.kids_episodes, KidsPreferences.EPISODES, this::episodes);
        toggle(
                panel,
                R.string.kids_unlock_pin,
                text(R.string.kids_unlock_pin_summary),
                KidsPreferences.PIN);
        toggle(panel, R.string.kids_lock_back, null, KidsPreferences.LOCK_BACK);
        toggle(panel, R.string.kids_lock_volume, null, KidsPreferences.LOCK_VOLUME);
        panel.note(text(R.string.kids_mode_hint));
    }

    private String minutes(int value) {
        return value == 0 ? text(R.string.kids_unlimited) : text(R.string.minutes, value);
    }

    private String episodes(int value) {
        return value == 0
                ? text(R.string.kids_unlimited)
                : String.format(Texts.locale(screen), "%d", value);
    }

    private void limit(
            PlayerPanel panel,
            int label,
            Setting.Choice<Integer> setting,
            Function<Integer, String> name) {
        panel.action(
                text(label),
                name.apply(settings().get(setting)),
                () -> {
                    List<Row> rows = new ArrayList<>();
                    for (int value : setting.options())
                        rows.add(
                                new Row(
                                        name.apply(value),
                                        () -> {
                                            settings().set(setting, value);
                                            screen.panel.refresh();
                                        }));
                    choose(text(label), rows);
                });
    }

    private void toggle(PlayerPanel panel, int label, String summary, Setting<Boolean> setting) {
        panel.toggle(
                text(label),
                summary,
                settings().get(setting),
                value -> settings().set(setting, value));
    }

    private void start() {
        if (settings().get(KidsPreferences.PIN) && !screen.app().pin.exists())
            new PinDialog(screen).create(this::begin);
        else begin();
    }

    private void begin() {
        if (!screen.ready()) return;
        service()
                .kids
                .start(
                        settings().get(KidsPreferences.MINUTES),
                        settings().get(KidsPreferences.EPISODES));
        screen.panel.close();
    }
}

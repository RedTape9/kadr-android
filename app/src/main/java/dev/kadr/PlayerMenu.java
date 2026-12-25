package dev.kadr;

import android.app.AlertDialog;

import java.util.*;
import java.util.function.IntConsumer;

/** What the menus of the player have in common. */
abstract class PlayerMenu {
    final PlayerActivity screen;

    record Row(String label, Runnable action) {}

    PlayerMenu(PlayerActivity screen) {
        this.screen = screen;
    }

    final PlaybackService service() {
        return screen.service;
    }

    final Session session() {
        return service().session;
    }

    final VideoEngine engine() {
        return service().engine;
    }

    final Settings settings() {
        return screen.app().settings;
    }

    final boolean can(MediaEngine.Capability capability) {
        return engine().capabilities().contains(capability);
    }

    final String text(int id, Object... values) {
        return screen.getString(id, values);
    }

    /** A name followed by its current value. */
    final String labeled(int name, String value) {
        return text(R.string.labeled, text(name), value);
    }

    final Row row(int label, Runnable action) {
        return new Row(text(label), action);
    }

    final void choose(String title, List<Row> rows) {
        List<PlayerPanel.Choice> choices = new ArrayList<>();
        for (Row row : rows) choices.add(new PlayerPanel.Choice(row.label(), row.action()));
        screen.panel.choose(title, choices);
    }

    final void choose(String title, String[] rows, IntConsumer select) {
        choose(title, rows, -1, select);
    }

    /**
     * @param chosen index of the current value, or -1
     */
    final void choose(String title, String[] rows, int chosen, IntConsumer select) {
        List<Row> all = new ArrayList<>();
        for (int i = 0; i < rows.length; i++) {
            int index = i;
            all.add(new Row(mark(i == chosen, rows[i]), () -> select.accept(index)));
        }
        choose(title, all);
    }

    static String mark(boolean chosen, String label) {
        return (chosen ? PlayerPanel.CHOSEN : "") + label;
    }

    final void confirm(String title, String message, Runnable action, Runnable refuse) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, (dialog, button) -> refuse.run())
                .setOnCancelListener(dialog -> refuse.run())
                .setPositiveButton(
                        android.R.string.ok,
                        (dialog, button) -> {
                            if (screen.ready()) action.run();
                        })
                .show();
    }
}

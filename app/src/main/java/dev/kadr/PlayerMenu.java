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
        choose(
                title,
                rows.stream().map(Row::label).toArray(String[]::new),
                i -> rows.get(i).action().run());
    }

    final void choose(String title, String[] rows, IntConsumer select) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setItems(
                        rows,
                        (dialog, i) -> {
                            if (screen.ready()) select.accept(i);
                        })
                .setOnDismissListener(dialog -> screen.hideLater())
                .show();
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

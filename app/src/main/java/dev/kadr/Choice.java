package dev.kadr;

import android.app.AlertDialog;

import java.util.List;
import java.util.function.*;

/** Asks for one of several options. */
final class Choice {
    private Choice() {}

    static <T> void show(
            Screen screen,
            int title,
            List<T> options,
            T current,
            Function<T, String> label,
            Consumer<T> save) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setSingleChoiceItems(
                        options.stream().map(label).toArray(String[]::new),
                        options.indexOf(current),
                        (dialog, i) -> {
                            dialog.dismiss();
                            save.accept(options.get(i));
                        })
                .show();
    }
}

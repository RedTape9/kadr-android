package dev.kadr;

import android.app.AlertDialog;
import android.view.KeyEvent;

import java.util.*;

/** Shows what the keys do and gives them other work. */
final class KeyDialogs {
    private KeyDialogs() {}

    static AlertDialog help(Screen screen) {
        List<String> lines = new ArrayList<>();
        for (int fixed :
                new int[] {
                    R.string.keys_arrows,
                    R.string.keys_confirm,
                    R.string.keys_back,
                    R.string.keys_digits,
                    R.string.keys_mouse
                }) lines.add(screen.getString(fixed));
        for (Command command : Command.values()) {
            List<Integer> keys = screen.app().bindings.keys(command);
            if (keys.isEmpty()) continue;
            lines.add(
                    screen.getString(
                            R.string.labeled,
                            Keys.title(screen, command),
                            Keys.names(screen, keys)));
        }
        // A list, because it can be read through with the arrow keys.
        return new AlertDialog.Builder(screen)
                .setTitle(R.string.keys_help)
                .setItems(lines.toArray(new String[0]), null)
                .setPositiveButton(R.string.got_it, null)
                .show();
    }

    /** Waits for the key that shall do this from now on. */
    static void assign(SettingsActivity screen, Command command) {
        KeyBindings bindings = screen.app().bindings;
        List<Integer> now = bindings.keys(command);
        String names =
                now.isEmpty() ? screen.getString(R.string.key_none) : Keys.names(screen, now);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(Keys.title(screen, command))
                        .setMessage(
                                screen.getString(R.string.key_press)
                                        + "\n\n"
                                        + screen.getString(R.string.key_current, names))
                        .setPositiveButton(
                                R.string.key_default, (d, button) -> bindings.reset(command))
                        .setNeutralButton(
                                R.string.key_none, (d, button) -> bindings.clear(command))
                        .setNegativeButton(R.string.cancel, null)
                        .setOnDismissListener(d -> screen.refresh())
                        .create();
        dialog.setOnKeyListener(
                (d, key, event) -> {
                    if (!Keys.free(key)) return false;
                    if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0)
                        return true;
                    Command before = bindings.command(key);
                    bindings.bind(key, command);
                    if (before != null && before != command)
                        screen.toast(
                                screen.getString(
                                        R.string.key_moved, Keys.title(screen, before)));
                    d.dismiss();
                    return true;
                });
        dialog.show();
    }
}

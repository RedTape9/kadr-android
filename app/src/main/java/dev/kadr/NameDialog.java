package dev.kadr;

import android.app.AlertDialog;
import android.widget.EditText;

import java.util.function.Consumer;

/** Asks for the name of a new or renamed playlist and refuses empty and taken ones. */
final class NameDialog {
    private NameDialog() {}

    static void show(
            Screen screen, int title, String initial, int button, Consumer<String> save) {
        EditText input = new EditText(screen);
        input.setHint(R.string.playlist_name);
        input.setSingleLine();
        input.setText(initial);
        input.setSelection(input.length());
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(title)
                        .setView(input)
                        .setPositiveButton(button, null)
                        .setNegativeButton(R.string.cancel, null)
                        .show();
        // Set afterwards, so that the dialog stays open for a correction.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String name = input.getText().toString().trim();
                            boolean taken =
                                    !name.equals(initial)
                                            && (screen.app().playlists.exists(name)
                                                    || screen.app().smart.exists(name));
                            if (name.isEmpty())
                                input.setError(screen.getString(R.string.playlist_name_missing));
                            else if (taken)
                                input.setError(screen.getString(R.string.playlist_name_taken));
                            else {
                                dialog.dismiss();
                                save.accept(name);
                            }
                        });
    }
}

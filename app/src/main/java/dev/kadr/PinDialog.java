package dev.kadr;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.*;


/** Asks for the PIN or for a new one. */
final class PinDialog {
    private final Screen screen;
    private final Pin pin;

    PinDialog(Screen screen) {
        this.screen = screen;
        pin = screen.app().pin;
    }

    /** Runs the action after the right PIN, or right away if there is none. */
    void unlock(Runnable action) {
        unlock(action, () -> {});
    }

    /**
     * @param cancelled called if the user gives up
     */
    void unlock(Runnable action, Runnable cancelled) {
        if (!pin.exists()) {
            action.run();
            return;
        }
        show(
                R.string.pin_enter,
                null,
                (dialog, field) -> {
                    String typed = field.getText().toString();
                    if (typed.isEmpty()) return;
                    field.setText("");
                    screen.app().check(
                                    () -> pin.check(typed) ? 0 : Math.max(1, pin.waiting()),
                                    waiting -> {
                                        if (!dialog.isShowing()) return;
                                        if (waiting == 0) {
                                            dialog.dismiss();
                                            action.run();
                                        } else field.setError(refusal(waiting));
                                    });
                })
                .setOnCancelListener(dialog -> cancelled.run());
    }

    private String refusal(long waiting) {
        return waiting == 1
                ? screen.getString(R.string.pin_wrong)
                : screen.getString(R.string.pin_wait, Playback.time(waiting + 999));
    }

    /** Sets a PIN; an existing one has to be known. */
    void create(Runnable done) {
        unlock(
                () ->
                        show(
                                R.string.pin_new,
                                screen.getString(R.string.pin_rule, Pin.SHORTEST, Pin.LONGEST),
                                (dialog, field) -> {
                                    String typed = field.getText().toString();
                                    if (!Pin.valid(typed))
                                        field.setError(
                                                screen.getString(
                                                        R.string.pin_rule,
                                                        Pin.SHORTEST,
                                                        Pin.LONGEST));
                                    else {
                                        dialog.dismiss();
                                        repeat(typed, done);
                                    }
                                }));
    }

    private void repeat(String first, Runnable done) {
        show(
                R.string.pin_repeat,
                null,
                (dialog, field) -> {
                    if (!first.equals(field.getText().toString())) {
                        field.setError(screen.getString(R.string.pin_differs));
                        return;
                    }
                    dialog.dismiss();
                    screen.app().check(
                                    () -> {
                                        pin.set(first);
                                        return 0L;
                                    },
                                    saved -> {
                                        screen.toast(R.string.pin_saved);
                                        done.run();
                                    });
                });
    }

    void remove(Runnable done) {
        unlock(
                () -> {
                    pin.clear();
                    screen.toast(R.string.pin_removed);
                    done.run();
                });
    }

    private interface Answer {
        void given(AlertDialog dialog, EditText field);
    }

    private AlertDialog show(int title, String message, Answer answer) {
        EditText field = new EditText(screen);
        field.setInputType(
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(Pin.LONGEST)});
        field.setContentDescription(screen.getString(title));
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(title)
                        .setMessage(message)
                        .setView(field)
                        .setNegativeButton(R.string.cancel, (asked, button) -> asked.cancel())
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
        // Set here, because a wrong PIN must not close the dialog.
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(v -> answer.given(dialog, field));
        field.requestFocus();
        return dialog;
    }
}

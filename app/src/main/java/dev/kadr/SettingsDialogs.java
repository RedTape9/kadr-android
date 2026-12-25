package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.*;

/** Every dialog refreshes the settings screen after a change. */
final class SettingsDialogs {
    private SettingsDialogs() {}

    static void choice(
            SettingsActivity screen, int title, String[] labels, int selected, IntConsumer save) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setSingleChoiceItems(
                        labels,
                        selected,
                        (dialog, index) -> {
                            dialog.dismiss();
                            save.accept(index);
                            screen.refresh();
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    static void range(
            SettingsActivity screen,
            int title,
            Setting.Range setting,
            BiFunction<Context, Integer, String> label) {
        Settings settings = screen.app().settings;
        LinearLayout box = screen.box(true);
        screen.pad(box, 16, 16);
        TextView value = screen.heading("", 20);
        SeekBar bar = new SeekBar(screen);
        Spoken.value(bar, screen.getString(title), () -> value.getText().toString());
        bar.setMax((setting.max - setting.min) / setting.step);
        IntUnaryOperator number = progress -> setting.min + progress * setting.step;
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {}

                    public void onProgressChanged(SeekBar s, int progress, boolean user) {
                        value.setText(label.apply(screen, number.applyAsInt(progress)));
                    }

                    public void onStopTrackingTouch(SeekBar s) {}
                });
        int current = settings.get(setting);
        bar.setProgress((current - setting.min) / setting.step);
        value.setText(label.apply(screen, current));
        box.addView(value, MATCH_PARENT, WRAP_CONTENT);
        box.addView(bar, MATCH_PARENT, screen.dp(56));
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        android.R.string.ok,
                        (dialog, button) -> {
                            settings.set(setting, number.applyAsInt(bar.getProgress()));
                            screen.refresh();
                        })
                .show();
    }

    static void text(SettingsActivity screen, int title, Setting<String> setting) {
        EditText input = new EditText(screen);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(screen.app().settings.get(setting));
        input.setContentDescription(screen.getString(title));
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setView(input)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        android.R.string.ok,
                        (dialog, button) -> {
                            screen.app().settings.set(setting, input.getText().toString());
                            screen.refresh();
                        })
                .show();
    }

    static void confirm(SettingsActivity screen, int title, int message, Runnable action) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        android.R.string.ok,
                        (dialog, button) -> {
                            action.run();
                            screen.refresh();
                        })
                .show();
    }

    /** Shows a text file shipped with the app. */
    static void document(SettingsActivity screen, int title, int file) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = screen.getResources().openRawResource(file)) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) != -1; ) out.write(buffer, 0, count);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        text(screen, title, new String(out.toByteArray(), StandardCharsets.UTF_8));
    }

    static void text(SettingsActivity screen, int title, String text) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}

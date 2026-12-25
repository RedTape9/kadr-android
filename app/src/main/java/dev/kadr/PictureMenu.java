package dev.kadr;

import android.app.AlertDialog;
import android.widget.EditText;

import java.util.*;

/** How the picture fills the screen and what it looks like. */
final class PictureMenu extends PlayerMenu {
    private final BarFinder bars;

    PictureMenu(PlayerActivity screen) {
        super(screen);
        bars = new BarFinder(screen);
    }

    void show() {
        List<Row> rows = new ArrayList<>();
        if (can(MediaEngine.Capability.LOOK))
            rows.add(row(R.string.picture_adjust, this::adjust));
        rows.add(row(R.string.bars_remove, bars::find));
        for (Aspect value : Preferences.SCALE.options())
            rows.add(
                    new Row(
                            (engine().aspect() == value ? "✓  " : "") + label(value),
                            () -> {
                                if (value == Aspect.CUSTOM) custom();
                                else service().preferences.chooseScale(value);
                            }));
        choose(text(R.string.scale), rows);
    }

    private String label(Aspect value) {
        String name = Texts.scale(screen, value);
        return value == Aspect.CUSTOM && engine().aspect() == value
                ? text(R.string.labeled, name, settings().get(PicturePreferences.RATIO))
                : name;
    }

    private void custom() {
        EditText input = new EditText(screen);
        input.setSingleLine();
        input.setHint(R.string.scale_custom_hint);
        input.setText(settings().get(PicturePreferences.RATIO));
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.scale_custom)
                        .setMessage(R.string.scale_custom_hint)
                        .setView(input)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String value = input.getText().toString().trim();
                            if (Ratio.parse(value) == 0) {
                                input.setError(text(R.string.scale_custom_invalid));
                                return;
                            }
                            dialog.dismiss();
                            settings().set(PicturePreferences.RATIO, value);
                            if (screen.ready())
                                service().preferences.chooseScale(Aspect.CUSTOM);
                        });
    }

    private void adjust() {
        screen.panel.show(text(R.string.picture), this::rows);
    }

    private void rows(PlayerPanel panel) {
        colour(panel, R.string.picture_brightness, PicturePreferences.BRIGHTNESS);
        colour(panel, R.string.picture_contrast, PicturePreferences.CONTRAST);
        colour(panel, R.string.picture_saturation, PicturePreferences.SATURATION);
        panel.slider(
                text(R.string.picture_hue),
                PicturePreferences.HUE.min,
                PicturePreferences.HUE.max,
                PicturePreferences.HUE.step,
                settings().get(PicturePreferences.HUE),
                value -> Texts.degrees(screen, value),
                value -> settings().set(PicturePreferences.HUE, value));
        panel.action(
                text(R.string.picture_turn),
                Texts.degrees(screen, engine().look().rotation()),
                () -> {
                    engine().look(engine().look().turned());
                    panel.refresh();
                });
        panel.toggle(
                text(R.string.picture_mirror),
                null,
                engine().look().mirrored(),
                value -> engine().look(engine().look().withMirrored(value)));
        gamma(panel);
        panel.action(
                text(R.string.deinterlace),
                Texts.deinterlace(screen, settings().get(PicturePreferences.DEINTERLACE)),
                this::deinterlace);
        panel.note(text(R.string.software_note));
        panel.action(text(R.string.reset), "", this::reset);
    }

    private void colour(PlayerPanel panel, int label, Setting.Range setting) {
        panel.slider(
                text(label),
                setting.min,
                setting.max,
                setting.step,
                settings().get(setting),
                value -> Texts.signed(screen, value),
                value -> settings().set(setting, value));
    }

    /** Reloads the video, so it waits until the finger lets go. */
    private void gamma(PlayerPanel panel) {
        Setting.Range gamma = PicturePreferences.GAMMA;
        int[] chosen = {settings().get(gamma)};
        panel.slider(
                text(R.string.picture_gamma),
                gamma.min,
                gamma.max,
                gamma.step,
                chosen[0],
                value -> Texts.percent(screen, value / 100f),
                value -> chosen[0] = value,
                () -> settings().set(gamma, chosen[0]));
    }

    private void deinterlace() {
        List<Row> rows = new ArrayList<>();
        for (var method : PicturePreferences.DEINTERLACE.options())
            rows.add(
                    new Row(
                            Texts.deinterlace(screen, method),
                            () -> {
                                settings().set(PicturePreferences.DEINTERLACE, method);
                                screen.panel.refresh();
                            }));
        choose(text(R.string.deinterlace), rows);
    }

    private void reset() {
        for (Setting<?> setting :
                List.of(
                        PicturePreferences.BRIGHTNESS,
                        PicturePreferences.CONTRAST,
                        PicturePreferences.SATURATION,
                        PicturePreferences.HUE,
                        PicturePreferences.GAMMA,
                        PicturePreferences.DEINTERLACE)) settings().reset(setting);
        engine().look(Look.PLAIN);
        engine().zoom(Zoom.NONE);
        screen.panel.refresh();
    }
}

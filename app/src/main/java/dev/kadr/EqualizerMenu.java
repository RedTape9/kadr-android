package dev.kadr;

import android.app.AlertDialog;
import android.widget.*;

import java.util.*;

/** Ten bands, the engine's presets and profiles of one's own. */
final class EqualizerMenu extends PlayerMenu {
    private final EqualizerProfiles profiles;
    private TextView profile;

    EqualizerMenu(PlayerActivity screen) {
        super(screen);
        profiles = new EqualizerProfiles(settings());
    }

    void show() {
        screen.panel.show(text(R.string.equalizer), this::rows);
    }

    private void rows(PlayerPanel panel) {
        SoundControl sound = service().sound;
        Equalizer current = sound.lastEqualizer();
        boolean on = engine().equalizer() != null;
        panel.toggle(
                text(R.string.equalizer),
                null,
                on,
                value -> {
                    sound.equalizer(value ? sound.lastEqualizer() : null);
                    panel.refresh();
                });
        if (!on) return;
        profile =
                panel.action(text(R.string.equalizer_profile), name(current), this::pick);
        band(
                panel,
                text(R.string.equalizer_preamp),
                current.preamp(),
                (equalizer, value) -> equalizer.withPreamp(value));
        List<Float> frequencies = engine().equalizerFrequencies();
        for (int i = 0; i < Equalizer.BANDS; i++) {
            int band = i;
            band(
                    panel,
                    Texts.frequency(screen, frequencies.get(i)),
                    current.bands().get(i),
                    (equalizer, value) -> equalizer.withBand(band, value));
        }
        panel.action(text(R.string.equalizer_save), "", this::save);
        if (!profiles.all().isEmpty())
            panel.action(text(R.string.equalizer_delete), "", this::delete);
    }

    private interface Change {
        Equalizer apply(Equalizer equalizer, float value);
    }

    private void band(PlayerPanel panel, String label, float value, Change change) {
        int limit = (int) Equalizer.LIMIT;
        // In halves of a decibel.
        panel.slider(
                label,
                -2 * limit,
                2 * limit,
                1,
                Math.round(value * 2),
                half -> Texts.decibels(screen, half / 2f),
                half -> {
                    SoundControl sound = service().sound;
                    sound.equalizer(change.apply(sound.lastEqualizer(), half / 2f));
                },
                () -> profile.setText(name(service().sound.lastEqualizer())));
    }

    private Map<String, Equalizer> known() {
        Map<String, Equalizer> result = new LinkedHashMap<>(profiles.all());
        for (Equalizer.Preset preset : engine().equalizerPresets())
            result.putIfAbsent(preset.name(), preset.equalizer());
        return result;
    }

    private String name(Equalizer equalizer) {
        for (var entry : known().entrySet())
            if (entry.getValue().equals(equalizer)) return entry.getKey();
        return text(R.string.equalizer_profile_own);
    }

    private void pick() {
        List<Row> rows = new ArrayList<>();
        known().forEach(
                        (name, equalizer) ->
                                rows.add(
                                        new Row(
                                                name,
                                                () -> {
                                                    service().sound.equalizer(equalizer);
                                                    screen.panel.refresh();
                                                })));
        choose(text(R.string.equalizer_profile), rows);
    }

    private void save() {
        EditText name = new EditText(screen);
        name.setSingleLine();
        name.setHint(R.string.playlist_name);
        new AlertDialog.Builder(screen)
                .setTitle(R.string.equalizer_save)
                .setView(name)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.save,
                        (dialog, button) -> {
                            Equalizer value = service().sound.lastEqualizer();
                            if (!profiles.save(name.getText().toString(), value))
                                screen.toast(
                                        text(
                                                R.string.equalizer_save_failed,
                                                EqualizerProfiles.MOST));
                            screen.panel.refresh();
                        })
                .show();
    }

    private void delete() {
        List<Row> rows = new ArrayList<>();
        for (String name : profiles.all().keySet())
            rows.add(
                    new Row(
                            name,
                            () -> {
                                profiles.delete(name);
                                screen.panel.refresh();
                            }));
        choose(text(R.string.equalizer_delete), rows);
    }
}

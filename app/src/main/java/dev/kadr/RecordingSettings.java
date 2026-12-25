package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.content.Intent;
import android.text.format.Formatter;

import java.util.List;

/** The settings for recordings and for pausing live TV. */
final class RecordingSettings {
    private RecordingSettings() {}

    static SettingsEntry shift() {
        return SettingsEntry.page(
                R.string.shift_title,
                choice(
                        R.string.shift_mode,
                        R.string.shift_mode_summary,
                        LiveShift.MODE,
                        (context, mode) ->
                                context.getString(
                                        switch (mode) {
                                            case OFF -> R.string.shift_off;
                                            case PAUSE -> R.string.shift_pause;
                                            case ALWAYS -> R.string.shift_always;
                                        })),
                choice(R.string.shift_length, 0, LiveShift.MINUTES, GuideTexts::minutes),
                choice(
                        R.string.shift_size,
                        0,
                        LiveShift.SIZE,
                        (context, size) ->
                                Formatter.formatShortFileSize(context, size * 1_000_000L)),
                choice(
                        R.string.shift_place,
                        0,
                        List.of(false, true),
                        (context, card) ->
                                context.getString(
                                        card ? R.string.shift_card : R.string.shift_device),
                        screen -> screen.app().settings.get(LiveShift.CARD),
                        (screen, card) -> {
                            if (card && !LiveBuffer.card(screen))
                                screen.toast(R.string.shift_card_none);
                            else screen.app().settings.set(LiveShift.CARD, card);
                        }));
    }

    static SettingsEntry page() {
        return SettingsEntry.page(
                R.string.record_title,
                action(
                        R.string.record_list,
                        0,
                        screen -> screen.startActivity(new Intent(screen, RecordingsActivity.class))),
                choice(R.string.replay_before, 0, IptvPreferences.RECORD_BEFORE, GuideTexts::minutes),
                choice(R.string.replay_after, 0, IptvPreferences.RECORD_AFTER, GuideTexts::minutes),
                action(
                        R.string.record_folder,
                        R.string.record_folder_summary,
                        screen -> FolderChoice.name(screen, IptvPreferences.RECORD_FOLDER),
                        screen -> screen.recordings.ask()));
    }
}

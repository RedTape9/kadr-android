package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.content.Intent;

/** The settings for recordings. */
final class RecordingSettings {
    private RecordingSettings() {}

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

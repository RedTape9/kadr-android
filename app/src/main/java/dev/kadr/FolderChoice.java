package dev.kadr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;

/** Lets the user choose between the app's own folder and one of the device or a memory card. */
final class FolderChoice {
    private static final int REQUEST = 61;
    private static final int ACCESS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final SettingsActivity screen;
    private final Setting<String> setting;

    FolderChoice(SettingsActivity screen, Setting<String> setting) {
        this.screen = screen;
        this.setting = setting;
    }

    static String name(Screen screen, Setting<String> setting) {
        String tree = screen.app().settings.get(setting);
        if (tree.isEmpty()) return screen.getString(R.string.record_folder_app);
        try {
            // Such as primary:Movies/Kadr
            return DocumentsContract.getTreeDocumentId(Uri.parse(tree)).replaceFirst("^primary:", "");
        } catch (IllegalArgumentException unusual) {
            return tree;
        }
    }

    void ask() {
        String[] labels = {
            screen.getString(R.string.record_folder_app),
            screen.getString(R.string.record_folder_choose)
        };
        new AlertDialog.Builder(screen)
                .setTitle(R.string.record_folder)
                .setItems(labels, (dialog, index) -> {
                    if (index == 0) save("");
                    else browse();
                })
                .show();
    }

    private void browse() {
        try {
            screen.startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                            .addFlags(ACCESS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    REQUEST);
        } catch (ActivityNotFoundException none) {
            screen.toast(R.string.files_unreadable);
        }
    }

    void result(int request, int result, Intent data) {
        if (request != REQUEST || result != Activity.RESULT_OK) return;
        if (data == null || data.getData() == null) return;
        try {
            screen.getContentResolver().takePersistableUriPermission(data.getData(), ACCESS);
        } catch (SecurityException refused) {
            screen.toast(R.string.record_folder_refused);
            return;
        }
        save(data.getData().toString());
    }

    private void save(String tree) {
        screen.app().settings.set(setting, tree);
        screen.refresh();
    }
}

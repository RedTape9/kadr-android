package dev.kadr;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.widget.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/** Saves backups to files and restores them; asks what belongs in and what comes out. */
final class Backups {
    private static final int SAVE = 21, OPEN = 22;
    private static final int SHORTEST = 8, LARGEST = 64 << 20;
    private static final String TYPE = "application/json";
    private final SettingsActivity screen;
    private final ExecutorService worker = Workers.single();

    Backups(SettingsActivity screen) {
        this.screen = screen;
    }

    /** What has begun is still finished. */
    void close() {
        worker.shutdown();
    }

    /**
     * Areas that take part. A new one adds a line here and its title in {@link #title}.
     *
     * @param tv what was read for saving; null for restoring
     */
    static List<BackupPart> parts(Kadr app, IptvArchive.Content tv) {
        return parts(app, tv, NetworkArchive.Content.EMPTY);
    }

    private static List<BackupPart> parts(
            Kadr app, IptvArchive.Content tv, NetworkArchive.Content network) {
        return List.of(
                new SettingsBackup(app.settings, new PreferenceStore(app)::all),
                new LibraryBackup(app.library, app.files, app.remembered),
                new PlaylistsBackup(app.playlists, app.smart),
                new SeriesMarksBackup(app.seriesMarks),
                new IptvBackup(app.iptv, tv),
                new ServersBackup(app.network, network),
                new DownloadsBackup(app.downloads, network));
    }

    private static int title(BackupPart part) {
        return switch (part.name()) {
            case "settings" -> R.string.settings;
            case "library" -> R.string.settings_library;
            case "playlists" -> R.string.playlists;
            case "series" -> R.string.marks;
            case "iptv" -> R.string.iptv_sources;
            case "servers" -> R.string.network_servers;
            case "downloads" -> R.string.downloads;
            default -> throw new IllegalArgumentException(part.name());
        };
    }

    void save() {
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        start(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(TYPE)
                        .putExtra(Intent.EXTRA_TITLE, "Kadr " + day + ".json"),
                SAVE);
    }

    void open() {
        start(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"),
                OPEN);
    }

    private void start(Intent intent, int request) {
        try {
            screen.startActivityForResult(intent, request);
        } catch (ActivityNotFoundException none) {
            screen.toast(R.string.files_unreadable);
        }
    }

    void result(int request, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri file = data.getData();
        screen.app()
                .library
                .whenReady(
                        () -> {
                            if (request == SAVE) collect(file);
                            else if (request == OPEN) read(file);
                        });
    }

    private void onScreen(Runnable action) {
        screen.runOnUiThread(
                () -> {
                    if (!screen.isDestroyed()) action.run();
                });
    }

    private void collect(Uri file) {
        screen.app()
                .iptv
                .archive(
                        tv -> {
                            if (screen.isDestroyed()) return;
                            if (tv == null) fail(file);
                            else collect(file, tv);
                        });
    }

    /** Better none than one that silently lacks something. */
    private void fail(Uri file) {
        discard(file);
        screen.toast(R.string.playlist_export_failed);
    }

    private void collect(Uri file, IptvArchive.Content tv) {
        screen.app()
                .network
                .archive(
                        new NetworkListener<>() {
                            public void done(NetworkArchive.Content network) {
                                if (!screen.isDestroyed()) collect(file, tv, network);
                            }

                            public void failed(dev.kadr.sources.SourceException failure) {
                                if (!screen.isDestroyed()) fail(file);
                            }
                        });
    }

    private void collect(Uri file, IptvArchive.Content tv, NetworkArchive.Content network) {
        Backup.Content content =
                Backup.collect(parts(screen.app(), tv, network), System.currentTimeMillis());
        if (content.secrets().isEmpty()) write(file, content, null);
        else askForNewPassword(file, content);
    }

    private EditText password(int hint) {
        EditText input = new EditText(screen);
        input.setHint(hint);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return input;
    }

    private void askForNewPassword(Uri file, Backup.Content content) {
        LinearLayout box = screen.box(true);
        screen.pad(box, 20, 4);
        EditText first = password(R.string.backup_lock), second = password(R.string.backup_repeat);
        for (EditText input : List.of(first, second)) box.addView(input, -1, -2);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.backup_access)
                        .setMessage(R.string.backup_access_hint)
                        .setView(box)
                        .setNegativeButton(R.string.cancel, (d, b) -> discard(file))
                        .setNeutralButton(
                                R.string.backup_without, (d, b) -> write(file, content, null))
                        .setPositiveButton(R.string.backup_encrypt, null)
                        .setCancelable(false)
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            if (first.length() < SHORTEST)
                                first.setError(
                                        screen.getString(R.string.backup_lock_short, SHORTEST));
                            else if (!first.getText().toString().contentEquals(second.getText()))
                                second.setError(screen.getString(R.string.backup_lock_differs));
                            else {
                                dialog.dismiss();
                                write(file, content, characters(first));
                            }
                        });
    }

    private static char[] characters(EditText input) {
        char[] result = new char[input.length()];
        input.getText().getChars(0, result.length, result, 0);
        return result;
    }

    /** The system has created an empty file already. */
    private void discard(Uri file) {
        ContentResolver resolver = screen.getContentResolver();
        worker.execute(
                () -> {
                    try {
                        DocumentsContract.deleteDocument(resolver, file);
                    } catch (Exception kept) {
                        /* Then an empty file stays. */
                    }
                });
    }

    private void write(Uri file, Backup.Content content, char[] password) {
        ContentResolver resolver = screen.getContentResolver();
        worker.execute(
                () -> {
                    boolean done = false;
                    try (OutputStream out = resolver.openOutputStream(file, "wt")) {
                        if (out != null) {
                            out.write(content.write(password).getBytes(StandardCharsets.UTF_8));
                            done = true;
                        }
                    } catch (IOException | RuntimeException failed) {
                        /* Reported below. */
                    }
                    if (password != null) Arrays.fill(password, '\0');
                    int message = done ? R.string.backup_saved : R.string.playlist_export_failed;
                    onScreen(() -> screen.toast(message));
                });
    }

    private void read(Uri file) {
        ContentResolver resolver = screen.getContentResolver();
        worker.execute(
                () -> {
                    try (InputStream in = resolver.openInputStream(file)) {
                        if (in == null) throw new IOException("No content");
                        String text =
                                new String(RemoteText.bytes(in, LARGEST), StandardCharsets.UTF_8);
                        Backup backup = Backup.read(text);
                        onScreen(() -> opened(backup));
                    } catch (BackupException unreadable) {
                        onScreen(() -> explain(unreadable.reason));
                    } catch (IOException | RuntimeException denied) {
                        onScreen(() -> screen.toast(R.string.files_unreadable));
                    }
                });
    }

    private void explain(BackupException.Reason reason) {
        new AlertDialog.Builder(screen)
                .setTitle(R.string.backup_open)
                .setMessage(
                        reason == BackupException.Reason.NEWER
                                ? R.string.backup_newer
                                : R.string.backup_damaged)
                .setPositiveButton(R.string.got_it, null)
                .show();
    }

    private void opened(Backup backup) {
        if (!backup.locked()) {
            preview(backup);
            return;
        }
        EditText input = password(R.string.backup_lock);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.backup_open)
                        .setMessage(R.string.backup_locked)
                        .setView(input)
                        .setNegativeButton(R.string.cancel, null)
                        .setNeutralButton(R.string.backup_without, (d, b) -> preview(backup))
                        .setPositiveButton(R.string.backup_unlock, null)
                        .show();
        Button unlock = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        unlock.setOnClickListener(
                v -> {
                    unlock.setEnabled(false);
                    unlock(
                            backup,
                            characters(input),
                            failure -> {
                                unlock.setEnabled(true);
                                if (failure == null) {
                                    dialog.dismiss();
                                    preview(backup);
                                } else if (failure == BackupException.Reason.PASSWORD)
                                    input.setError(screen.getString(R.string.backup_lock_wrong));
                                else {
                                    dialog.dismiss();
                                    explain(failure);
                                }
                            });
                });
    }

    private void unlock(Backup backup, char[] password, Consumer<BackupException.Reason> done) {
        worker.execute(
                () -> {
                    BackupException.Reason failure = null;
                    try {
                        backup.unlock(password);
                    } catch (BackupException wrong) {
                        failure = wrong.reason;
                    }
                    Arrays.fill(password, '\0');
                    BackupException.Reason result = failure;
                    onScreen(() -> done.accept(result));
                });
    }

    private void preview(Backup backup) {
        List<BackupPart> parts = new ArrayList<>();
        for (BackupPart part : parts(screen.app(), null)) if (backup.count(part) > 0) parts.add(part);
        if (parts.isEmpty()) {
            explain(BackupException.Reason.DAMAGED);
            return;
        }
        String[] rows = new String[parts.size()];
        boolean[] chosen = new boolean[parts.size()];
        Arrays.fill(chosen, true);
        for (int i = 0; i < rows.length; i++)
            rows[i] =
                    screen.getString(
                            R.string.filter_row,
                            screen.getString(title(parts.get(i))),
                            Integer.toString(backup.count(parts.get(i))));
        String date =
                android.text.format.DateFormat.getMediumDateFormat(screen)
                        .format(new Date(backup.created()));
        Consumer<Boolean> restore =
                replace -> {
                    List<BackupPart> selected = new ArrayList<>();
                    for (int i = 0; i < chosen.length; i++)
                        if (chosen[i]) selected.add(parts.get(i));
                    if (!selected.isEmpty())
                        screen.app()
                                .iptv
                                .parental
                                .permit(screen, () -> restore(backup, selected, replace));
                };
        new AlertDialog.Builder(screen)
                .setTitle(screen.getString(R.string.backup_from, date))
                .setMultiChoiceItems(rows, chosen, (d, i, on) -> chosen[i] = on)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.backup_replace, (d, b) -> confirm(() -> restore.accept(true)))
                .setPositiveButton(R.string.backup_merge, (d, b) -> restore.accept(false))
                .show();
    }

    private void confirm(Runnable action) {
        new AlertDialog.Builder(screen)
                .setTitle(R.string.backup_replace)
                .setMessage(R.string.backup_replace_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.backup_replace, (d, b) -> action.run())
                .show();
    }

    private void restore(Backup backup, List<BackupPart> parts, boolean replace) {
        screen.app()
                .reports
                .quietly(
                        () -> {
                            for (BackupPart part : parts) backup.restore(part, replace);
                        });
        screen.app().sync.refresh();
        screen.refresh();
        new AlertDialog.Builder(screen)
                .setTitle(R.string.backup_restored)
                .setMessage(R.string.backup_restored_hint)
                .setPositiveButton(R.string.got_it, (d, b) -> screen.adoptLanguage())
                .setCancelable(false)
                .show();
    }
}

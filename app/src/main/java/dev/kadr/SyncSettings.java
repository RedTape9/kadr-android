package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;

import dev.kadr.sources.*;

import java.util.*;
import java.util.function.Consumer;

/** Sets up the exchange between the user's devices. */
final class SyncSettings {
    private static final int NEW = 31, OPEN = 32;
    private static final int SHORTEST = 8;
    private static final int ACCESS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    private SyncSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(
                R.string.sync,
                action(
                        R.string.sync_place,
                        R.string.sync_place_summary,
                        SyncSettings::place,
                        SyncSettings::choose),
                action(R.string.sync_now, 0, SyncSettings::state, SyncSettings::run),
                toggle(R.string.sync_auto, R.string.sync_auto_summary, DeviceSync.AUTO),
                action(R.string.sync_stop, 0, SyncSettings::stop));
    }

    private static String place(Screen screen) {
        SyncPlace place = screen.app().devices.place();
        return place == null ? screen.getString(R.string.sync_off) : place.label();
    }

    private static String state(Screen screen) {
        DeviceSync devices = screen.app().devices;
        if (devices.running()) return screen.getString(R.string.sync_running);
        if (devices.problem() != 0) return screen.getString(devices.problem());
        if (devices.place() == null || devices.last() == 0) return null;
        return screen.getString(R.string.sync_last, Texts.dateAndTime(screen, devices.last()));
    }

    private static void run(SettingsActivity screen) {
        DeviceSync devices = screen.app().devices;
        if (devices.place() == null) {
            choose(screen);
            return;
        }
        if (devices.running()) return;
        devices.run(finished(screen, problem -> {}));
        screen.refresh();
    }

    private static DeviceSync.Listener finished(SettingsActivity screen, Consumer<Integer> then) {
        return problem -> {
            if (screen.isDestroyed()) return;
            if (problem == 0) screen.toast(R.string.sync_done);
            then.accept(problem);
            screen.refresh();
        };
    }

    private static void stop(SettingsActivity screen) {
        if (screen.app().devices.place() == null) {
            screen.toast(R.string.sync_off);
            return;
        }
        screen.app()
                .iptv
                .parental
                .permit(
                        screen,
                        () ->
                                SettingsDialogs.confirm(
                                        screen,
                                        R.string.sync_stop,
                                        R.string.sync_stop_confirm,
                                        () -> screen.app().devices.stop()));
    }

    /** Whoever changes the place could bring in or remove sources. */
    private static void choose(SettingsActivity screen) {
        screen.app().iptv.parental.permit(screen, () -> servers(screen));
    }

    private static void servers(SettingsActivity screen) {
        screen.app()
                .network
                .servers(
                        new NetworkListener<>() {
                            public void done(List<Server> servers) {
                                if (!screen.isDestroyed()) choose(screen, servers);
                            }

                            public void failed(SourceException failure) {
                                if (!screen.isDestroyed()) choose(screen, List.of());
                            }
                        });
    }

    private static void choose(SettingsActivity screen, List<Server> servers) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (Server server : servers) {
            if (server.kind() != ServerKind.WEBDAV) continue;
            labels.add(server.name());
            actions.add(() -> lock(screen, new SyncPlace(server.id(), "", server.name())));
        }
        labels.add(screen.getString(R.string.network_add));
        actions.add(
                () ->
                        new NetworkForms(screen, server -> choose(screen))
                                .add(ServerKind.WEBDAV));
        labels.add(screen.getString(R.string.sync_file_new));
        actions.add(
                () ->
                        pick(
                                screen,
                                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                        .setType("application/json")
                                        .putExtra(Intent.EXTRA_TITLE, "kadr-sync.json"),
                                NEW));
        labels.add(screen.getString(R.string.sync_file_open));
        actions.add(
                () -> pick(screen, new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN));
        new AlertDialog.Builder(screen)
                .setTitle(R.string.sync_place)
                .setItems(labels.toArray(new String[0]), (d, index) -> actions.get(index).run())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void pick(SettingsActivity screen, Intent intent, int request) {
        try {
            screen.startActivityForResult(
                    intent.addCategory(Intent.CATEGORY_OPENABLE)
                            .addFlags(ACCESS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    request);
        } catch (ActivityNotFoundException none) {
            screen.toast(R.string.files_unreadable);
        }
    }

    static void result(SettingsActivity screen, int request, int result, Intent data) {
        if (request != NEW && request != OPEN) return;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri file = data.getData();
        try {
            screen.getContentResolver().takePersistableUriPermission(file, ACCESS);
        } catch (SecurityException notLasting) {
            screen.toast(R.string.files_unreadable);
            return;
        }
        String host = Objects.toString(file.getAuthority(), "");
        String name = Objects.toString(file.getLastPathSegment(), host);
        lock(screen, new SyncPlace(0, file.toString(), name.substring(name.lastIndexOf('/') + 1)));
    }

    private static void lock(SettingsActivity screen, SyncPlace place) {
        Form form = new Form(screen, place.label());
        EditText first = form.field(R.string.backup_lock, "", Form.SECRET);
        EditText second = form.field(R.string.backup_repeat, "", Form.SECRET);
        TextView note = form.note(R.string.sync_lock_note);
        AlertDialog[] dialog = new AlertDialog[1];
        dialog[0] =
                form.show(
                        R.string.sync_begin,
                        () -> {
                            String password = first.getText().toString();
                            if (password.length() < SHORTEST) {
                                first.setError(
                                        screen.getString(R.string.backup_lock_short, SHORTEST));
                                return false;
                            }
                            if (!password.contentEquals(second.getText()))
                                return form.invalid(second, R.string.backup_lock_differs);
                            Button begin = dialog[0].getButton(AlertDialog.BUTTON_POSITIVE);
                            begin.setEnabled(false);
                            note.setTextColor(screen.palette.muted());
                            note.setText(R.string.sync_running);
                            screen.app()
                                    .devices
                                    .setUp(
                                            place,
                                            password,
                                            finished(
                                                    screen,
                                                    problem -> {
                                                        if (problem == 0) {
                                                            dialog[0].dismiss();
                                                            return;
                                                        }
                                                        begin.setEnabled(true);
                                                        note.setTextColor(screen.palette.error());
                                                        note.setText(problem);
                                                    }));
                            return false;
                        });
    }
}

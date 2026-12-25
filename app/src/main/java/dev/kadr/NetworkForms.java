package dev.kadr;

import android.app.AlertDialog;
import android.widget.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.util.function.Consumer;

/** Dialogs that add and change servers. */
final class NetworkForms {
    private static final ServerKind[] KINDS = ServerKind.values();
    private final Screen screen;
    private final Network network;
    private final Consumer<Server> saved;

    /**
     * @param saved called after a server was added or changed
     */
    NetworkForms(Screen screen, Consumer<Server> saved) {
        this.screen = screen;
        this.saved = saved;
        network = screen.app().network;
    }

    void add() {
        String[] labels = new String[KINDS.length];
        for (int i = 0; i < labels.length; i++)
            labels[i] = screen.getString(NetworkTexts.kind(KINDS[i]));
        new AlertDialog.Builder(screen)
                .setTitle(R.string.network_add)
                .setItems(
                        labels,
                        (dialog, i) -> edit(new ServerDraft(KINDS[i], "", "", Login.NONE)))
                .show();
    }

    void add(ServerKind kind) {
        edit(new ServerDraft(kind, "", "", Login.NONE));
    }

    void add(Found server) {
        edit(new ServerDraft(server.kind(), server.name(), server.address(), Login.NONE));
    }

    void change(Server server) {
        if (server.kind() == ServerKind.PLEX) {
            new PlexDialog(screen, server.id(), saved).show();
            return;
        }
        network.login(
                server,
                new NetworkListener<>() {
                    public void done(Login login) {
                        if (screen.isDestroyed()) return;
                        edit(
                                new ServerDraft(
                                        server.id(),
                                        server.kind(),
                                        server.name(),
                                        server.address(),
                                        // What is saved instead of a password is no use here.
                                        server.kind().signsIn() ? Login.NONE : login));
                    }

                    public void failed(SourceException failure) {
                        if (!screen.isDestroyed()) screen.toast(NetworkTexts.failure(failure));
                    }
                });
    }

    private void edit(ServerDraft draft) {
        ServerKind kind = draft.kind();
        if (kind == ServerKind.PLEX) {
            new PlexDialog(screen, draft.id(), saved).show();
            return;
        }
        Form form = new Form(screen, screen.getString(NetworkTexts.kind(kind)));
        EditText address = form.field(R.string.network_address, draft.address(), Form.ADDRESS);
        address.setHint(NetworkTexts.example(kind));
        EditText name = form.field(R.string.network_name, draft.name(), Form.NAME);
        boolean login = kind.access != ServerKind.Access.NONE;
        EditText user = login ? form.field(R.string.network_user, draft.login().user(), Form.PLAIN) : null;
        EditText password = login ? form.field(R.string.network_lock, "", Form.SECRET) : null;
        // A saved password is never shown again.
        boolean keeps = !draft.login().password().isEmpty();
        if (keeps) password.setHint(R.string.network_lock_kept);
        TextView note = form.note(note(kind));
        AlertDialog[] dialog = new AlertDialog[1];
        Task[] running = {new Task()};
        dialog[0] =
                form.show(
                        R.string.network_connect,
                        () -> {
                            if (kind.access == ServerKind.Access.REQUIRED && Form.text(user).isEmpty())
                                return form.invalid(user, R.string.network_user_missing);
                            try {
                                kind.address(Form.text(address));
                            } catch (SourceException invalid) {
                                return form.invalid(address, R.string.network_error_address);
                            }
                            String secret = login ? password.getText().toString() : "";
                            if (secret.isEmpty() && keeps && Form.text(user).equals(draft.login().user()))
                                secret = draft.login().password();
                            Login used = login ? new Login(Form.text(user), secret) : Login.NONE;
                            Button connect = dialog[0].getButton(AlertDialog.BUTTON_POSITIVE);
                            connect.setEnabled(false);
                            note.setTextColor(screen.palette.muted());
                            note.setText(R.string.network_connecting);
                            running[0] =
                                    network.save(
                                            new ServerDraft(
                                                    draft.id(),
                                                    kind,
                                                    Form.text(name),
                                                    Form.text(address),
                                                    used),
                                            result(dialog[0], note, connect));
                            return false;
                        });
        dialog[0].setOnDismissListener(d -> running[0].cancel());
    }

    private NetworkListener<Server> result(AlertDialog dialog, TextView note, Button connect) {
        return new NetworkListener<>() {
            public void done(Server server) {
                if (screen.isDestroyed()) return;
                dialog.dismiss();
                saved.accept(server);
            }

            public void failed(SourceException failure) {
                if (!dialog.isShowing()) return;
                connect.setEnabled(true);
                note.setTextColor(screen.palette.error());
                note.setText(NetworkTexts.failure(failure));
            }
        };
    }

    private static int note(ServerKind kind) {
        return switch (kind) {
            case FTP, NFS -> R.string.network_note_open;
            case DLNA -> R.string.network_note_dlna;
            case JELLYFIN, EMBY -> R.string.network_note_access;
            default -> R.string.network_note;
        };
    }
}

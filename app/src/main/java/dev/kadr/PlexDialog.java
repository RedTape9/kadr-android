package dev.kadr;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;
import dev.kadr.sources.PlexAccount.PlexServer;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Connects a Plex server: the user confirms a code on the web, so no password is typed here. */
final class PlexDialog {
    private static final int PAUSE = 2000;
    private final Screen screen;
    private final Network network;
    private final Consumer<Server> saved;
    private final long id;
    private final String device = UUID.randomUUID().toString();
    private final PlexAccount account;
    private Task running = new Task();
    private AlertDialog dialog;
    private TextView message, code;

    /**
     * @param id of the server to connect again, or 0
     */
    PlexDialog(Screen screen, long id, Consumer<Server> saved) {
        this.screen = screen;
        this.id = id;
        this.saved = saved;
        network = screen.app().network;
        account = network.plexAccount(device);
    }

    private abstract class Step<T> implements NetworkListener<T> {
        abstract void next(T value);

        public void done(T value) {
            if (!screen.isDestroyed() && dialog.isShowing()) next(value);
        }

        public void failed(SourceException failure) {
            if (screen.isDestroyed() || !dialog.isShowing()) return;
            code.setVisibility(View.GONE);
            message.setText(
                    failure.reason() == SourceException.Reason.NOT_FOUND
                            ? R.string.network_plex_expired
                            : NetworkTexts.failure(failure));
        }
    }

    private static <T> Step<T> step(PlexDialog owner, Consumer<T> action) {
        return owner.new Step<>() {
            void next(T value) {
                action.accept(value);
            }
        };
    }

    void show() {
        LinearLayout view = screen.box(true);
        screen.pad(view, 22, 12);
        message = screen.text(screen.getString(R.string.network_connecting), 15, screen.palette.muted());
        message.setLineSpacing(screen.dp(3), 1);
        view.addView(message);
        code = screen.heading("", 38);
        code.setLetterSpacing(.2f);
        code.setTextColor(screen.palette.accent());
        code.setTextIsSelectable(true);
        code.setVisibility(View.GONE);
        screen.pad(code, 0, 16);
        view.addView(code);
        ScrollView scroll = new Scroller(screen);
        scroll.addView(view);
        dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.network_plex)
                        .setView(scroll)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.network_browser, null)
                        .setOnDismissListener(d -> running.cancel())
                        .show();
        Button browser = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        browser.setVisibility(View.GONE);
        browser.setOnClickListener(v -> browse());
        running = network.start(step(this, this::showCode), account::start);
    }

    private void browse() {
        try {
            screen.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PlexAccount.LINK)));
        } catch (ActivityNotFoundException television) {
            screen.toast(R.string.network_no_browser);
        }
    }

    private void showCode(PlexAccount.Pin pin) {
        message.setText(screen.getString(R.string.network_plex_code, "plex.tv/link"));
        code.setText(pin.code());
        code.setVisibility(View.VISIBLE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
        running = network.start(step(this, this::showServers), task -> wait(pin, task));
    }

    /** Blocks until the code was entered or has expired. */
    private List<PlexServer> wait(PlexAccount.Pin pin, Task task) throws Exception {
        String token = "";
        while (token.isEmpty()) {
            Thread.sleep(PAUSE);
            task.check();
            try {
                token = account.token(pin, task);
            } catch (SourceException failure) {
                if (!failure.temporary()) throw failure;
            }
        }
        return account.servers(token, task);
    }

    private void showServers(List<PlexServer> servers) {
        code.setVisibility(View.GONE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE);
        message.setText(
                servers.isEmpty() ? R.string.network_plex_none : R.string.network_connecting);
        if (servers.size() == 1) connect(servers.get(0));
        if (servers.size() < 2) return;
        new AlertDialog.Builder(screen)
                .setTitle(R.string.network_plex)
                .setItems(
                        servers.stream().map(PlexServer::name).toArray(String[]::new),
                        (choice, i) -> connect(servers.get(i)))
                .setOnCancelListener(choice -> dialog.dismiss())
                .show();
    }

    private void connect(PlexServer server) {
        running =
                network.start(
                        step(
                                this,
                                address ->
                                        running =
                                                network.save(
                                                        draft(server, address),
                                                        step(this, this::finish))),
                        task -> account.reachable(server, task));
    }

    private ServerDraft draft(PlexServer server, String address) {
        Login login = new Login(device, server.token());
        return new ServerDraft(id, ServerKind.PLEX, server.name(), address, login);
    }

    private void finish(Server server) {
        dialog.dismiss();
        saved.accept(server);
    }
}

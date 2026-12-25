package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.app.AlertDialog;
import android.widget.EditText;

/** Signing in to Trakt with a code that is typed on its web page. */
final class TraktSettings {
    private static final String PAGE = "https://trakt.tv/oauth/applications/new";

    private TraktSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(
                R.string.trakt,
                OnlineSettings.key(R.string.trakt_key, ServiceKeys.TRAKT, TraktSettings::askKey),
                action(
                        R.string.trakt_account,
                        0,
                        screen ->
                                screen.getString(
                                        screen.app().trakt.connected()
                                                ? R.string.trakt_connected
                                                : R.string.trakt_disconnected),
                        TraktSettings::account),
                action(
                        R.string.trakt_sync,
                        R.string.trakt_sync_summary,
                        TraktSettings::state,
                        TraktSettings::sync));
    }

    private static String state(Screen screen) {
        TraktSync trakt = screen.app().trakt;
        if (!trakt.connected()) return screen.getString(R.string.trakt_disconnected);
        if (trakt.problem() != null) return TitleTexts.problem(screen, trakt.problem());
        return trakt.synced() == 0
                ? screen.getString(R.string.trakt_never)
                : Texts.dateAndTime(screen, trakt.synced());
    }

    private static void askKey(SettingsActivity screen) {
        Form form = new Form(screen, screen.getString(R.string.trakt_key));
        form.note(R.string.trakt_sends);
        form.note(R.string.trakt_key_hint);
        form.link(R.string.online_key_page, PAGE);
        EditText id = form.field(R.string.trakt_client, "", Form.PLAIN);
        EditText key = form.field(R.string.trakt_client_key, "", Form.SECRET);
        form.show(
                R.string.save,
                () -> {
                    boolean empty = Form.text(id).isEmpty();
                    if (!empty && Form.text(key).isEmpty())
                        return form.invalid(key, R.string.trakt_client_missing);
                    OnlineSettings.save(
                            screen,
                            ServiceKeys.TRAKT,
                            empty ? "" : TraktSync.client(Form.text(id), Form.text(key)),
                            () -> {});
                    return true;
                });
    }

    private static void account(SettingsActivity screen) {
        TraktSync trakt = screen.app().trakt;
        if (trakt.connected())
            SettingsDialogs.confirm(
                    screen,
                    R.string.trakt_account,
                    R.string.trakt_sign_out,
                    () ->
                            trakt.signOut(
                                    () -> {
                                        if (!screen.isDestroyed()) screen.refresh();
                                    }));
        else if (!screen.app().keys.has(ServiceKeys.TRAKT)) askKey(screen);
        else
            SettingsDialogs.confirm(
                    screen, R.string.trakt_account, R.string.trakt_sends, () -> signIn(screen));
    }

    private static void signIn(SettingsActivity screen) {
        AlertDialog[] dialog = new AlertDialog[1];
        TraktSync trakt = screen.app().trakt;
        trakt.signIn(
                new TraktSync.SignIn() {
                    public void code(Trakt.Code code) {
                        if (screen.isDestroyed()) {
                            trakt.cancelSignIn();
                            return;
                        }
                        dialog[0] =
                                new AlertDialog.Builder(screen)
                                        .setTitle(code.user())
                                        .setMessage(
                                                screen.getString(
                                                        R.string.trakt_code, code.address()))
                                        .setNegativeButton(
                                                R.string.cancel, (d, button) -> trakt.cancelSignIn())
                                        .setPositiveButton(R.string.trakt_open, null)
                                        .setOnCancelListener(d -> trakt.cancelSignIn())
                                        .show();
                        // The code has to stay readable while the page is open.
                        dialog[0].getButton(AlertDialog.BUTTON_POSITIVE)
                                .setOnClickListener(v -> screen.browse(code.address()));
                    }

                    public void done(ServiceException.Reason failure) {
                        if (screen.isDestroyed()) return;
                        if (dialog[0] != null) dialog[0].dismiss();
                        if (failure == null) screen.toast(R.string.trakt_connected);
                        else if (failure == ServiceException.Reason.LOGIN)
                            screen.toast(R.string.trakt_refused);
                        else screen.toast(TitleTexts.problem(screen, failure));
                        screen.refresh();
                    }
                });
    }

    private static void sync(SettingsActivity screen) {
        screen.app()
                .trakt
                .sync(
                        failure -> {
                            if (screen.isDestroyed()) return;
                            if (failure != null) screen.toast(TitleTexts.problem(screen, failure));
                            screen.refresh();
                        });
    }
}

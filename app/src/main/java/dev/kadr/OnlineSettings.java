package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.widget.EditText;

/** Services on the web, each with the user's own key. Nothing is asked before that is entered. */
final class OnlineSettings {
    private static final String TMDB_PAGE = "https://www.themoviedb.org/settings/api";
    private static final String SUBTITLES_PAGE = "https://www.opensubtitles.com/consumers";

    private OnlineSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(R.string.online, tmdb(), subtitles(), TraktSettings.page());
    }

    private static SettingsEntry tmdb() {
        return SettingsEntry.page(
                R.string.tmdb,
                toggle(
                        R.string.tmdb_use,
                        R.string.tmdb_use_summary,
                        screen -> screen.app().metadata.online(),
                        OnlineSettings::flipTmdb),
                key(R.string.tmdb_key, ServiceKeys.TMDB, OnlineSettings::askTmdb));
    }

    private static SettingsEntry subtitles() {
        return SettingsEntry.page(
                R.string.opensubtitles,
                key(
                        R.string.opensubtitles_key,
                        ServiceKeys.SUBTITLES,
                        screen ->
                                askKey(
                                        screen,
                                        R.string.opensubtitles_key,
                                        R.string.opensubtitles_sends,
                                        R.string.opensubtitles_key_hint,
                                        SUBTITLES_PAGE,
                                        ServiceKeys.SUBTITLES)),
                key(
                        R.string.opensubtitles_account,
                        ServiceKeys.SUBTITLES_USER,
                        OnlineSettings::askAccount),
                action(
                        R.string.opensubtitles_limit,
                        R.string.opensubtitles_limit_summary,
                        screen -> screen.app().subtitles.limit(screen),
                        OnlineSettings::askLimit));
    }

    private static void askLimit(SettingsActivity screen) {
        screen.app()
                .subtitles
                .refreshLimit(
                        failure -> {
                            if (screen.isDestroyed()) return;
                            if (failure != null) screen.toast(TitleTexts.problem(screen, failure));
                            screen.refresh();
                        });
    }

    private static void askAccount(SettingsActivity screen) {
        Form form = new Form(screen, screen.getString(R.string.opensubtitles_account));
        form.note(R.string.opensubtitles_account_hint);
        EditText user = form.field(R.string.online_user, "", Form.PLAIN);
        EditText pass = form.field(R.string.online_pass, "", Form.SECRET);
        form.show(
                R.string.save,
                () -> {
                    screen.app().subtitles.forgetLogin();
                    String login =
                            Form.text(user).isEmpty()
                                    ? ""
                                    : SubtitleSearch.account(
                                            Form.text(user), pass.getText().toString());
                    save(screen, ServiceKeys.SUBTITLES_USER, login, () -> {});
                    return true;
                });
    }

    static void askKey(
            SettingsActivity screen, int title, int sends, int hint, String page, String name) {
        Form form = new Form(screen, screen.getString(title));
        form.note(sends);
        form.note(hint);
        form.link(R.string.online_key_page, page);
        EditText key = form.field(title, "", Form.SECRET);
        form.show(
                R.string.save,
                () -> {
                    save(screen, name, Form.text(key), () -> {});
                    return true;
                });
    }

    /** Shows whether a key is there, never the key. */
    static SettingsEntry key(
            int title, String name, java.util.function.Consumer<SettingsActivity> ask) {
        return action(
                title,
                0,
                screen ->
                        screen.getString(
                                screen.app().keys.has(name)
                                        ? R.string.online_ready
                                        : R.string.online_missing),
                ask);
    }

    private static void flipTmdb(SettingsActivity screen) {
        if (screen.app().metadata.online())
            screen.app().settings.set(OnlinePreferences.TMDB, false);
        else if (!screen.app().keys.has(ServiceKeys.TMDB)) askTmdb(screen);
        else
            SettingsDialogs.confirm(
                    screen,
                    R.string.tmdb_use,
                    R.string.tmdb_sends,
                    () -> enableTmdb(screen));
    }

    private static void enableTmdb(SettingsActivity screen) {
        screen.app().settings.set(OnlinePreferences.TMDB, true);
        screen.app().metadata.refresh();
    }

    private static void askTmdb(SettingsActivity screen) {
        Form form = new Form(screen, screen.getString(R.string.tmdb_key));
        form.note(R.string.tmdb_sends);
        form.note(R.string.tmdb_key_hint);
        form.link(R.string.online_key_page, TMDB_PAGE);
        EditText key = form.field(R.string.tmdb_key, "", Form.SECRET);
        form.show(
                R.string.save,
                () -> {
                    String typed = Form.text(key);
                    save(
                            screen,
                            ServiceKeys.TMDB,
                            typed,
                            () -> {
                                if (typed.isEmpty())
                                    screen.app().settings.set(OnlinePreferences.TMDB, false);
                                else enableTmdb(screen);
                            });
                    return true;
                });
    }

    static void save(SettingsActivity screen, String name, String value, Runnable then) {
        screen.app()
                .keys
                .save(
                        name,
                        value,
                        kept -> {
                            if (kept) then.run();
                            if (screen.isDestroyed()) return;
                            if (!kept) screen.toast(R.string.online_key_unsafe);
                            screen.refresh();
                        });
    }
}

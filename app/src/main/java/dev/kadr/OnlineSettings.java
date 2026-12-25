package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.widget.EditText;

/** Services on the web, each with the user's own key. Nothing is asked before that is entered. */
final class OnlineSettings {
    private static final String TMDB_PAGE = "https://www.themoviedb.org/settings/api";

    private OnlineSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(R.string.online, tmdb());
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

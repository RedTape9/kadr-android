package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.content.Context;
import android.content.Intent;

import java.util.*;

/** The player's own areas of the {@link SettingsCatalog}. */
final class PlayerSettings {
    private PlayerSettings() {}

    static SettingsEntry gestures() {
        return page(
                R.string.gestures,
                choice(
                        R.string.gesture_seek,
                        R.string.gesture_seek_summary,
                        Gestures.SEEK,
                        PlayerSettings::strength),
                choice(
                        R.string.gesture_brightness,
                        0,
                        Gestures.BRIGHTNESS,
                        PlayerSettings::strength),
                choice(R.string.gesture_volume, 0, Gestures.VOLUME, PlayerSettings::strength),
                choice(R.string.gesture_zoom, 0, Gestures.ZOOM, PlayerSettings::strength),
                toggle(
                        R.string.gesture_double_tap,
                        R.string.gesture_double_tap_summary,
                        Gestures.DOUBLE_TAP),
                choice(
                        R.string.gesture_hold,
                        0,
                        Gestures.HOLD,
                        (context, speed) ->
                                speed == 0
                                        ? context.getString(R.string.setting_off)
                                        : Texts.speed(context, speed)));
    }

    static SettingsEntry keys() {
        List<SettingsEntry> entries = new ArrayList<>();
        entries.add(action(R.string.keys_all, R.string.keys_help_summary, KeyDialogs::help));
        for (Command command : Command.values())
            entries.add(
                    detail(
                            Keys.title(command),
                            0,
                            screen -> names(screen, command),
                            screen -> KeyDialogs.assign(screen, command)));
        entries.add(
                action(
                        R.string.keys_reset,
                        0,
                        screen ->
                                SettingsDialogs.confirm(
                                        screen,
                                        R.string.keys_reset,
                                        R.string.keys_reset_confirm,
                                        screen.app().bindings::reset)));
        return page(R.string.keys, entries.toArray(new SettingsEntry[0]));
    }

    private static String names(Screen screen, Command command) {
        List<Integer> keys = screen.app().bindings.keys(command);
        return keys.isEmpty() ? screen.getString(R.string.key_none) : Keys.names(screen, keys);
    }

    static SettingsEntry kids() {
        return page(
                R.string.kids_mode,
                toggle(
                        R.string.kids_unlock_pin,
                        R.string.kids_unlock_pin_summary,
                        KidsPreferences.PIN),
                toggle(R.string.kids_lock_back, 0, KidsPreferences.LOCK_BACK),
                toggle(R.string.kids_lock_volume, 0, KidsPreferences.LOCK_VOLUME));
    }

    static SettingsEntry privacy() {
        return page(
                R.string.privacy,
                action(
                        R.string.private_area,
                        R.string.private_area_summary,
                        screen -> screen.startActivity(new Intent(screen, PrivateActivity.class))),
                toggle(
                        R.string.lock_app,
                        R.string.lock_app_summary,
                        LockPreferences.APP,
                        PlayerSettings::lock),
                choice(R.string.lock_delay, 0, LockPreferences.DELAY, PlayerSettings::delay),
                toggle(
                        R.string.lock_biometric,
                        R.string.lock_biometric_summary,
                        LockPreferences.BIOMETRIC),
                toggle(
                        R.string.lock_recents,
                        R.string.lock_recents_summary,
                        LockPreferences.RECENTS),
                action(
                        R.string.pin_new,
                        0,
                        screen -> new PinDialog(screen).create(screen::refresh)),
                action(R.string.pin_remove, 0, PlayerSettings::removePin));
    }

    private static String delay(Context context, int seconds) {
        if (seconds == 0) return context.getString(R.string.lock_at_once);
        return seconds < 60
                ? Texts.seconds(context, seconds)
                : context.getString(R.string.minutes, seconds / 60);
    }

    /** Switching on needs a PIN, switching off its knowledge. */
    private static void lock(SettingsActivity screen, boolean on) {
        Runnable save =
                () -> {
                    screen.app().lock.unlock();
                    screen.app().settings.set(LockPreferences.APP, on);
                    screen.refresh();
                };
        if (on && !screen.app().pin.exists()) new PinDialog(screen).create(save);
        else if (on) save.run();
        else Unlock.ask(screen, save);
    }

    private static void removePin(SettingsActivity screen) {
        Kadr app = screen.app();
        boolean used = !app.privacy.videos.ready() || !app.privacy.videos.all().isEmpty();
        if (!app.pin.exists()) screen.toast(R.string.pin_none);
        else if (used || app.settings.get(LockPreferences.APP))
            screen.toast(R.string.pin_needed);
        else new PinDialog(screen).remove(screen::refresh);
    }

    private static String strength(Context context, int percent) {
        return percent == Gestures.OFF
                ? context.getString(R.string.setting_off)
                : Texts.percent(context, percent / 100f);
    }
}

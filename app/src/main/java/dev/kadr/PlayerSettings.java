package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.content.Context;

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

    static SettingsEntry kids() {
        return page(
                R.string.kids_mode,
                toggle(
                        R.string.kids_unlock_pin,
                        R.string.kids_unlock_pin_summary,
                        KidsPreferences.PIN),
                toggle(R.string.kids_lock_back, 0, KidsPreferences.LOCK_BACK),
                toggle(R.string.kids_lock_volume, 0, KidsPreferences.LOCK_VOLUME),
                action(
                        R.string.pin_new,
                        0,
                        screen -> new PinDialog(screen).create(screen::refresh)),
                action(
                        R.string.pin_remove,
                        0,
                        screen -> {
                            if (screen.app().pin.exists())
                                new PinDialog(screen).remove(screen::refresh);
                            else screen.toast(R.string.pin_none);
                        }));
    }

    private static String strength(Context context, int percent) {
        return percent == Gestures.OFF
                ? context.getString(R.string.setting_off)
                : Texts.percent(context, percent / 100f);
    }
}

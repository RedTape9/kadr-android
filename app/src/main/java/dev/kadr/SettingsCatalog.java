package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import java.util.Arrays;

/**
 * Everything the settings screen shows. A new feature adds rows to an area or an area to {@link
 * #root}; display, search and navigation follow from that. Only list what already has an effect.
 */
final class SettingsCatalog {
    private SettingsCatalog() {}

    static SettingsEntry root() {
        return page(R.string.settings, general(), playback(), PlayerSettings.gestures(), audio(), library(), PlayerSettings.kids(), about());
    }

    private static SettingsEntry general() {
        return page(
                R.string.settings_general,
                choice(
                        R.string.language,
                        0,
                        Preferences.LANGUAGE.options(),
                        Language::name,
                        Language::chosen,
                        Language::choose),
                action(R.string.settings_reset, 0, SettingsCatalog::reset));
    }

    private static SettingsEntry playback() {
        return page(
                R.string.playback,
                range(
                        R.string.skip_length,
                        R.string.skip_length_summary,
                        Preferences.SKIP,
                        Texts::seconds),
                choice(R.string.speed_default, 0, Preferences.SPEED, Texts::speed),
                choice(R.string.scale_default, 0, Preferences.SCALE, Texts::scale),
                choice(
                        R.string.deinterlace,
                        R.string.deinterlace_summary,
                        PicturePreferences.DEINTERLACE,
                        Texts::deinterlace),
                choice(
                        R.string.decoder,
                        R.string.decoder_summary,
                        Arrays.asList(true, false),
                        (context, hardware) ->
                                context.getString(
                                        hardware
                                                ? R.string.decoder_option_auto
                                                : R.string.decoder_option_software),
                        screen -> screen.app().settings.get(Preferences.HARDWARE),
                        (screen, hardware) ->
                                screen.app().settings.set(Preferences.HARDWARE, hardware)),
                range(
                        R.string.reconnect,
                        R.string.reconnect_summary,
                        Preferences.RECONNECT,
                        Texts::attempts),
                toggle(R.string.pip_auto, R.string.pip_auto_summary, Preferences.AUTO_PIP),
                toggle(
                        R.string.mini_player,
                        R.string.mini_player_summary,
                        Preferences.MINI_PLAYER),
                choice(
                        R.string.resume_mode,
                        0,
                        Arrays.asList(Resume.values()),
                        Texts::resume,
                        screen -> Resume.of(screen.app().settings),
                        (screen, value) -> value.save(screen.app().settings)),
                toggle(
                        R.string.announce_next,
                        R.string.announce_next_summary,
                        EpisodePreferences.ANNOUNCE),
                toggle(
                        R.string.queue_folder,
                        R.string.queue_folder_summary,
                        EpisodePreferences.FOLDER),
                toggle(
                        R.string.skip_intro_auto,
                        R.string.skip_intro_auto_summary,
                        EpisodePreferences.SKIP_INTRO),
                toggle(R.string.remember, R.string.remember_summary, Preferences.REMEMBER),
                action(R.string.remember_clear, 0, SettingsCatalog::forget));
    }

    private static SettingsEntry audio() {
        return page(
                R.string.audio,
                toggle(
                        R.string.background_audio,
                        R.string.background_audio_summary,
                        Preferences.BACKGROUND),
                toggle(
                        R.string.night_mode,
                        R.string.night_mode_summary,
                        SoundPreferences.NIGHT),
                toggle(R.string.mono, R.string.mono_summary, SoundPreferences.MONO),
                toggle(
                        R.string.passthrough,
                        R.string.passthrough_summary,
                        SoundPreferences.PASSTHROUGH));
    }

    private static SettingsEntry library() {
        return page(
                R.string.settings_library,
                choice(R.string.sort_order, 0, Preferences.SORT, Texts::sort));
    }

    private static SettingsEntry about() {
        return page(
                R.string.settings_about,
                info(R.string.version, SettingsCatalog::version),
                page(
                        R.string.licenses,
                        action(
                                R.string.license_kadr,
                                R.string.license_kadr_name,
                                screen ->
                                        SettingsDialogs.document(
                                                screen, R.string.license_kadr, R.raw.license_mit)),
                        action(
                                R.string.license_vlc,
                                R.string.license_vlc_name,
                                screen ->
                                        SettingsDialogs.document(
                                                screen,
                                                R.string.license_vlc,
                                                R.raw.license_lgpl))));
    }

    private static void reset(SettingsActivity screen) {
        SettingsDialogs.confirm(
                screen,
                R.string.settings_reset,
                R.string.settings_reset_confirm,
                () -> {
                    screen.app().settings.reset();
                    screen.toast(R.string.settings_reset_done);
                    Language.choose(screen, "");
                });
    }

    private static void forget(SettingsActivity screen) {
        SettingsDialogs.confirm(
                screen,
                R.string.remember_clear,
                R.string.remember_clear_confirm,
                () -> {
                    screen.app().remembered.forgetAll();
                    screen.toast(R.string.remember_clear_done);
                });
    }

    private static String version(Screen screen) {
        try {
            return screen.getPackageManager()
                    .getPackageInfo(screen.getPackageName(), 0)
                    .versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

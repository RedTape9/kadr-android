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
        return page(
                R.string.settings,
                general(),
                playback(),
                audio(),
                library(),
                tv(),
                backup(),
                about());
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
                toggle(R.string.resume, R.string.resume_summary, Preferences.RESUME),
                toggle(R.string.remember, R.string.remember_summary, Preferences.REMEMBER),
                action(R.string.remember_clear, 0, SettingsCatalog::forget));
    }

    private static SettingsEntry audio() {
        return page(
                R.string.audio,
                toggle(
                        R.string.background_audio,
                        R.string.background_audio_summary,
                        Preferences.BACKGROUND));
    }

    private static SettingsEntry library() {
        return page(
                R.string.settings_library,
                choice(R.string.view, 0, LibraryPreferences.VIEW, FilterTexts::view),
                choice(R.string.sort_order, 0, Preferences.SORT, Texts::sort),
                action(
                        R.string.library_refresh,
                        R.string.library_refresh_summary,
                        SettingsCatalog::refreshLibrary));
    }

    private static SettingsEntry backup() {
        return page(
                R.string.backup,
                action(
                        R.string.backup_save,
                        R.string.backup_save_summary,
                        screen -> screen.backups.save()),
                action(
                        R.string.backup_open,
                        R.string.backup_open_summary,
                        screen -> screen.backups.open()));
    }

    private static void refreshLibrary(SettingsActivity screen) {
        screen.app().sync.refresh();
        screen.toast(R.string.library_refresh_started);
    }

    private static SettingsEntry tv() {
        return page(
                R.string.iptv_live,
                action(
                        R.string.iptv_sources,
                        0,
                        screen ->
                                screen.startActivity(
                                        new android.content.Intent(screen, SourcesActivity.class))),
                toggle(
                        R.string.iptv_resume,
                        R.string.iptv_resume_summary,
                        IptvPreferences.RESUME),
                choice(R.string.iptv_quality, 0, IptvPreferences.LIMIT, IptvTexts::limit),
                choice(
                        R.string.iptv_quality_metered,
                        R.string.iptv_quality_summary,
                        IptvPreferences.LIMIT_METERED,
                        IptvTexts::limit),
                choice(
                        R.string.iptv_buffer,
                        R.string.iptv_buffer_summary,
                        IptvPreferences.BUFFER,
                        IptvTexts::buffer),
                toggle(R.string.film_next, R.string.film_next_summary, IptvPreferences.NEXT),
                choice(R.string.film_order, 0, IptvPreferences.ORDER, IptvOrder::name),
                action(
                        R.string.remind_title,
                        0,
                        screen ->
                                screen.startActivity(
                                        new android.content.Intent(
                                                screen, RemindersActivity.class))),
                choice(R.string.remind_lead, 0, IptvPreferences.LEAD, GuideTexts::minutes),
                toggle(R.string.remind_switch, 0, IptvPreferences.SWITCH),
                range(
                        R.string.replay_before,
                        R.string.replay_before_summary,
                        IptvPreferences.BEFORE,
                        GuideTexts::minutes),
                range(
                        R.string.replay_after,
                        R.string.replay_after_summary,
                        IptvPreferences.AFTER,
                        GuideTexts::minutes),
                page(
                        R.string.iptv_names,
                        toggle(
                                R.string.iptv_names_prefix,
                                R.string.iptv_names_prefix_summary,
                                IptvPreferences.PREFIX),
                        toggle(
                                R.string.iptv_names_quality,
                                R.string.iptv_names_quality_summary,
                                IptvPreferences.QUALITY),
                        toggle(R.string.iptv_names_brackets, 0, IptvPreferences.BRACKETS),
                        text(
                                R.string.iptv_names_words,
                                R.string.iptv_names_words_summary,
                                IptvPreferences.WORDS)));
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

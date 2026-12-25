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
                PlayerSettings.gestures(),
                PlayerSettings.keys(),
                audio(),
                CaptionSettings.page(),
                library(),
                history(),
                tv(),
                OnlineSettings.page(),
                downloads(),
                PlayerSettings.kids(),
                PlayerSettings.privacy(),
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
                        R.string.deinterlace,
                        R.string.deinterlace_summary,
                        PicturePreferences.DEINTERLACE,
                        Texts::deinterlace),
                choice(
                        R.string.decoder,
                        R.string.decoder_summary,
                        Arrays.asList(Decoder.values()),
                        Texts::decoder,
                        screen -> Decoder.of(screen.app().settings),
                        (screen, decoder) -> decoder.save(screen.app().settings)),
                toggle(
                        R.string.frame_rate,
                        R.string.frame_rate_summary,
                        PicturePreferences.FRAME_RATE),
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
                choice(R.string.view, 0, LibraryPreferences.VIEW, FilterTexts::view),
                choice(R.string.sort_order, 0, Preferences.SORT, Texts::sort),
                toggle(R.string.tv_home, R.string.tv_home_summary, TvPreferences.HOME)
                        .when(Tv::is),
                action(
                        R.string.library_refresh,
                        R.string.library_refresh_summary,
                        SettingsCatalog::refreshLibrary));
    }

    private static SettingsEntry history() {
        return page(
                R.string.history,
                action(
                        R.string.history_show,
                        0,
                        screen ->
                                screen.startActivity(
                                        new android.content.Intent(
                                                screen, HistoryActivity.class))),
                toggle(
                        R.string.incognito,
                        R.string.incognito_summary,
                        HistoryPreferences.INCOGNITO));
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
                toggle(R.string.tv_start, R.string.tv_start_summary, IptvPreferences.START),
                toggle(R.string.tv_boot, R.string.tv_boot_summary, IptvPreferences.BOOT)
                        .when(screen -> Tv.autostarts()),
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
                action(
                        R.string.profiles,
                        R.string.profiles_summary,
                        screen ->
                                screen.startActivity(
                                        new android.content.Intent(
                                                screen, ProfilesActivity.class))),
                RecordingSettings.shift(),
                RecordingSettings.page(),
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

    private static SettingsEntry downloads() {
        return page(
                R.string.downloads,
                toggle(
                        R.string.download_wifi,
                        R.string.download_wifi_summary,
                        Downloads.WIFI_ONLY),
                action(
                        R.string.download_folder,
                        0,
                        screen ->
                                screen.startActivity(
                                        new android.content.Intent(
                                                screen, DownloadsActivity.class))));
    }

    private static SettingsEntry about() {
        return page(
                R.string.settings_about,
                info(R.string.version, SettingsCatalog::version),
                info(R.string.tmdb, screen -> screen.getString(R.string.tmdb_notice)),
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
                    // Otherwise a reset would be a way around the lock.
                    if (screen.app().settings.get(LockPreferences.APP))
                        Unlock.ask(screen, () -> resetNow(screen));
                    else resetNow(screen);
                });
    }

    private static void resetNow(SettingsActivity screen) {
        screen.app().settings.reset();
        screen.toast(R.string.settings_reset_done);
        Language.choose(screen, "");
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

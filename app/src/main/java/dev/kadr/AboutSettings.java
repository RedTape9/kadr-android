package dev.kadr;

import static dev.kadr.SettingsEntry.*;

/** Version, updates and licenses. */
final class AboutSettings {
    private static final String VLC = "3.7.8";
    private static final String VLC_SOURCE =
            "https://code.videolan.org/videolan/vlc-android\n"
                    + "https://code.videolan.org/videolan/libvlcjni\n"
                    + "https://code.videolan.org/videolan/vlc";
    private static final String KADR_SOURCE = "https://github.com/RedTape9/kadr-android";

    private AboutSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(
                R.string.settings_about,
                info(R.string.version, UpdateNotice::installed),
                info(R.string.tmdb, screen -> screen.getString(R.string.tmdb_notice)),
                action(
                        R.string.update_releases,
                        R.string.update_releases_summary,
                        screen -> screen.app().updates.available(screen),
                        screen -> WebPage.open(screen, screen.app().updates.page())),
                toggle(R.string.update_check, R.string.update_check_summary, Updates.CHECK),
                action(
                        R.string.crash_report,
                        R.string.crash_report_summary,
                        AboutSettings::crash,
                        screen -> screen.app().crashes.show(screen)),
                licenses());
    }

    private static String crash(Screen screen) {
        return screen.app().crashes.exists() ? null : screen.getString(R.string.crash_none);
    }

    private static SettingsEntry licenses() {
        return SettingsEntry.page(
                R.string.licenses,
                license(R.string.license_kadr, R.string.license_kadr_name, R.raw.license_mit),
                license(R.string.license_vlc, R.string.license_vlc_name, R.raw.license_lgpl),
                license(
                        R.string.license_vlc_parts,
                        R.string.license_vlc_parts_name,
                        R.raw.license_gpl),
                action(R.string.license_vlc_notice, 0, AboutSettings::notice),
                license(
                        R.string.license_androidx,
                        R.string.license_androidx_name,
                        R.raw.license_apache),
                license(R.string.license_xz, R.string.license_xz_name, R.raw.license_xz));
    }

    private static SettingsEntry license(int name, int terms, int text) {
        return action(name, terms, screen -> SettingsDialogs.document(screen, name, text));
    }

    private static void notice(SettingsActivity screen) {
        SettingsDialogs.text(
                screen,
                R.string.license_vlc_notice,
                screen.getString(
                        R.string.license_vlc_notice_text, VLC, VLC_SOURCE, KADR_SOURCE));
    }
}

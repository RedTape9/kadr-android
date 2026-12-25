package dev.kadr;

import org.junit.Test;
import org.robolectric.*;

public class AboutLayoutTest extends Layouts {
    public AboutLayoutTest(String language) {
        super(language);
    }

    @Test
    public void noticesFitOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        app.crashes.record(new IllegalStateException(), "main");
        Robolectric.buildActivity(LibraryActivity.class).setup();
        layout(Views.dialog(), "dialog-crash");
        new PreferenceStore(app, "updates").write("latest", "99.0.0");
        app.updates = new UpdateNotice(app, () -> "");
        app.updates.check();
        layout(Views.dialog(), "dialog-update");
        SettingsActivity settings =
                Robolectric.buildActivity(SettingsActivity.class).setup().get();
        Views.row(settings.getWindow().getDecorView(), settings.getString(R.string.settings_about))
                .performClick();
        layout(settings, 320, 900, "settings-about-news");
        Views.row(settings.getWindow().getDecorView(), settings.getString(R.string.licenses))
                .performClick();
        Views.row(
                        settings.getWindow().getDecorView(),
                        settings.getString(R.string.license_vlc_notice))
                .performClick();
        layout(Views.dialog(), "dialog-license-notice");
    }

    @Test
    public void settingUpTheExchangeFitsOnNarrowPhone() throws Exception {
        SettingsActivity settings =
                Robolectric.buildActivity(SettingsActivity.class).setup().get();
        SyncSettings.result(
                settings,
                31,
                android.app.Activity.RESULT_OK,
                new android.content.Intent()
                        .setData(android.net.Uri.parse("content://files/kadr-sync.json")));
        layout(Views.dialog(), "dialog-sync");
    }
}

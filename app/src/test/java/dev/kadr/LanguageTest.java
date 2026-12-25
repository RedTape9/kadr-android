package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.os.*;
import android.view.View;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Android 13 and later manage the language themselves, older versions rely on Kadr. */
@RunWith(RobolectricTestRunner.class)
@Config(
        qualifiers = "en",
        instrumentedPackages = "org.videolan.libvlc",
        shadows = {FakeVlc.Core.class, FakeVlc.Player.class})
public class LanguageTest {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();

    @Before
    public void prepare() {
        Startup.finish(app);
    }

    @Test
    @Config(sdk = {27, 32})
    public void choiceAppliesToOpenScreensAtOnce() {
        var library = Robolectric.buildActivity(LibraryActivity.class).setup();
        library.pause().stop();
        var settings = Robolectric.buildActivity(SettingsActivity.class).setup();
        assertEquals("Settings", settings.get().getString(R.string.settings));

        Language.choose(settings.get(), "pl");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Ustawienia", settings.get().getString(R.string.settings));
        library.restart();
        shadowOf(Looper.getMainLooper()).idle();
        library.resume();
        assertEquals("Ustawienia", library.get().getString(R.string.settings));
        assertEquals("pl", Language.chosen(app));

        Language.choose(settings.get(), "");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Settings", settings.get().getString(R.string.settings));
    }

    @Test
    @Config(sdk = {27, 32})
    public void applicationServiceAndNotificationFollowWithoutRestart() {
        var controller =
                Robolectric.buildService(PlaybackService.class).create().startCommand(0, 1);
        PlaybackService service = controller.get();
        service.prepare();
        assertEquals("Next", action(service));
        app.settings.set(Preferences.LANGUAGE, "uk");
        assertEquals("Наступне", app.getString(R.string.next));
        assertEquals("Наступне", action(service));
        NotificationChannel channel =
                app.getSystemService(NotificationManager.class)
                        .getNotificationChannel("playback");
        assertEquals("Відтворення", channel.getName().toString());
    }

    private static String action(PlaybackService service) {
        Notification shown = shadowOf(service).getLastForegroundNotification();
        return shown.actions[2].title.toString();
    }

    /** Otherwise the app crashes with every broadcast, for example when the device has started. */
    @Test
    @Config(sdk = {27, 34})
    public void broadcastsFindTheContextAndroidNeeds() {
        assertEquals("android.app.ContextImpl", app.getBaseContext().getClass().getName());
    }

    @Test
    @Config(sdk = {27, 32})
    public void arabicTurnsTheScreenAroundAndKeepsWesternDigits() {
        app.settings.set(Preferences.LANGUAGE, "ar");
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertEquals(
                View.LAYOUT_DIRECTION_RTL, screen.getWindow().getDecorView().getLayoutDirection());
        assertEquals("30 ثانية", Texts.seconds(screen, 30));
        assertEquals("30 ثانية", Texts.seconds(app, 30));
    }

    @Test
    @Config(sdk = {33, 34})
    public void newerSystemsKeepTheChoice() {
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertEquals("", Language.chosen(app));
        Language.choose(screen, "fr");
        LocaleManager system = app.getSystemService(LocaleManager.class);
        assertEquals("fr", system.getApplicationLocales().toLanguageTags());
        assertEquals("fr", Language.chosen(app));
        assertEquals("", app.settings.get(Preferences.LANGUAGE));
        system.setApplicationLocales(LocaleList.forLanguageTags("de-AT"));
        assertEquals("de", Language.chosen(app));
        Language.choose(screen, "");
        assertTrue(system.getApplicationLocales().isEmpty());
    }

    @Test
    @Config(sdk = 34)
    public void choiceSurvivesTheUpdateToAndroid13() {
        app.settings.set(Preferences.LANGUAGE, "it");
        Language.migrate(app, app.settings);
        assertEquals("it", Language.chosen(app));
        assertEquals("", app.settings.get(Preferences.LANGUAGE));
    }

    @Test
    @Config(sdk = 34)
    public void languagesAreListedInTheirOwnName() {
        assertEquals("System language", Language.name(app, ""));
        assertEquals("Deutsch", Language.name(app, "de"));
        assertEquals("Українська", Language.name(app, "uk"));
        assertEquals("العربية", Language.name(app, "ar"));
    }
}

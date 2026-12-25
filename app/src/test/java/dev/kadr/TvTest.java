package dev.kadr;

import static android.view.KeyEvent.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.media.tv.TvContract;
import android.media.tv.TvContract.WatchNextPrograms;
import android.net.Uri;
import android.speech.RecognizerIntent;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.*;
import java.net.*;
import java.util.*;

/** A television with a remote control. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TvTest {
    private static final String A = "https://test.example/a.mkv", B = "https://test.example/b.mkv";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();

    @Before
    public void start() {
        Startup.finish(app);
        Views.until(() -> app.iptv.parental.profile() != null);
        Remote.pickUp();
    }

    private <T extends Activity> T start(Class<T> type) {
        return Robolectric.buildActivity(type).setup().visible().get();
    }

    @Test
    public void theAppIsOfferedOnTheHomeScreen() throws Exception {
        PackageManager device = app.getPackageManager();
        Intent launcher =
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        ResolveInfo found = device.queryIntentActivities(launcher, 0).get(0);
        assertEquals("dev.kadr.LibraryActivity", found.activityInfo.name);
        assertEquals(R.drawable.banner, app.getApplicationInfo().banner);
        assertNotNull(app.getDrawable(R.drawable.banner));
        FeatureInfo[] features =
                device.getPackageInfo(app.getPackageName(), PackageManager.GET_CONFIGURATIONS)
                        .reqFeatures;
        for (FeatureInfo feature : features)
            assertEquals(feature.name, 0, feature.flags & FeatureInfo.FLAG_REQUIRED);
        assertTrue(
                Arrays.stream(features).anyMatch(f -> "android.hardware.touchscreen".equals(f.name)));
    }

    @Test
    public void nothingIsNearTheEdgeAndLettersAreLarger() throws Exception {
        app.library.add(A, "Alpha");
        LibraryActivity screen = start(LibraryActivity.class);
        View root = ScreenCheck.layout(screen, 960, 540, "tv-library");
        assertEquals(48, root.getPaddingLeft());
        assertEquals(27, root.getPaddingBottom());
        assertEquals(1.2f, screen.getResources().getConfiguration().fontScale, .01f);
        ScreenCheck.layout(start(SettingsActivity.class), 960, 540, "tv-settings");
        ScreenCheck.layout(start(LiveActivity.class), 960, 540, "tv-live");
        PlayerRig rig = new PlayerRig();
        rig.play(A);
        ScreenCheck.layout(rig.screen, 960, 540, "tv-player");
        int[] back = new int[2];
        rig.view(R.string.back).getLocationInWindow(back);
        assertTrue(back[0] >= 48 && back[1] >= 27);
        rig.close();
    }

    /** Keeps the rows of the home screen in memory. */
    public static final class Home extends ContentProvider {
        static final Map<Long, ContentValues> ROWS = new LinkedHashMap<>();
        private long next = 1;

        public boolean onCreate() {
            ROWS.clear();
            return true;
        }

        public Cursor query(Uri uri, String[] columns, String a, String[] b, String c) {
            MatrixCursor rows = new MatrixCursor(columns);
            ROWS.forEach(
                    (id, values) -> {
                        Object[] row = new Object[columns.length];
                        for (int i = 0; i < row.length; i++)
                            row[i] = columns[i].equals("_id") ? id : values.get(columns[i]);
                        rows.addRow(row);
                    });
            return rows;
        }

        public String getType(Uri uri) {
            return null;
        }

        public Uri insert(Uri uri, ContentValues values) {
            assertEquals(WatchNextPrograms.CONTENT_URI, uri);
            ContentValues row = new ContentValues(values);
            row.put(WatchNextPrograms.COLUMN_BROWSABLE, 1);
            ROWS.put(next, row);
            return ContentUris.withAppendedId(uri, next++);
        }

        public int delete(Uri uri, String a, String[] b) {
            return ROWS.remove(ContentUris.parseId(uri)) == null ? 0 : 1;
        }

        public int update(Uri uri, ContentValues values, String a, String[] b) {
            ROWS.get(ContentUris.parseId(uri)).putAll(values);
            return 1;
        }

        static List<String> titles() {
            List<String> result = new ArrayList<>();
            for (ContentValues row : ROWS.values())
                result.add(row.getAsString(WatchNextPrograms.COLUMN_TITLE));
            return result;
        }
    }

    private HomeRow home() {
        return home(app);
    }

    static HomeRow home(Kadr app) {
        Robolectric.buildContentProvider(Home.class).create(TvContract.AUTHORITY);
        app.home.worker = new org.robolectric.android.util.concurrent.InlineExecutorService();
        return app.home;
    }

    @Test
    public void startedVideosContinueFromTheHomeScreen() {
        app.library.add(A, "Alpha");
        app.library.add(B, "Beta");
        app.library.progress(A, 60_000, 600_000);
        HomeRow home = home();
        home.update();
        assertEquals(List.of("Alpha"), Home.titles());
        ContentValues row = Home.ROWS.values().iterator().next();
        assertEquals(60_000, (int) row.getAsInteger("last_playback_position_millis"));
        assertFalse(row.toString(), row.toString().contains("test.example"));

        app.library.progress(A, 120_000, 600_000);
        app.library.progress(B, 1000, 600_000);
        home.update();
        assertEquals(List.of("Alpha", "Beta"), Home.titles());
        row = Home.ROWS.values().iterator().next();
        assertEquals(120_000, (int) row.getAsInteger("last_playback_position_millis"));

        app.library.remove(B);
        home.update();
        assertEquals(List.of("Alpha"), Home.titles());
    }

    @Test
    public void whatIsChosenThereIsPlayed() throws Exception {
        app.library.add(A, "Alpha");
        app.library.progress(A, 60_000, 600_000);
        home().update();
        String link = Home.ROWS.values().iterator().next().getAsString("intent_uri");
        Intent open = Intent.parseUri(link, Intent.URI_INTENT_SCHEME);
        assertEquals("dev.kadr.OpenActivity", open.getComponent().getClassName());
        OpenActivity screen = Robolectric.buildActivity(OpenActivity.class, open).create().get();
        assertEquals(A, shadowOf(screen).getNextStartedActivity().getDataString());
        open.putExtra("id", "unknown");
        screen = Robolectric.buildActivity(OpenActivity.class, open).create().get();
        assertNull(shadowOf(screen).getNextStartedActivity());
        assertTrue(screen.isFinishing());
    }

    @Test
    public void whatTheUserRemovesThereStaysAwayUntilWatchedAgain() {
        app.library.add(A, "Alpha");
        app.library.progress(A, 60_000, 600_000);
        HomeRow home = home();
        home.update();
        Home.ROWS.values().iterator().next().put(WatchNextPrograms.COLUMN_BROWSABLE, 0);
        home.update();
        assertEquals(0, (int) Home.ROWS.values().iterator().next().getAsInteger("browsable"));
        app.library.progress(A, 90_000, 600_000);
        home.update();
        assertEquals(1, Home.ROWS.size());
        assertEquals(1, (int) Home.ROWS.values().iterator().next().getAsInteger("browsable"));
    }

    @Test
    public void theLockAndTheSwitchClearTheHomeScreen() {
        app.library.add(A, "Alpha");
        app.library.progress(A, 60_000, 600_000);
        HomeRow home = home();
        home.update();
        app.settings.set(LockPreferences.APP, true);
        assertEquals(List.of(), Home.titles());
        app.settings.set(LockPreferences.APP, false);
        assertEquals(List.of("Alpha"), Home.titles());
        app.settings.set(TvPreferences.HOME, false);
        assertEquals(List.of(), Home.titles());
    }

    @Test
    public void aPhoneFillsInTheForm() throws Exception {
        var before = PhoneInput.network;
        InetAddress here = InetAddress.getByName("127.0.0.1");
        PhoneInput.network = context -> here;
        try {
            SourcesActivity screen = start(SourcesActivity.class);
            Remote remote = new Remote(screen);
            remote.open(R.string.iptv_source_add).open(R.string.iptv_add_address);
            AlertDialog form = ShadowAlertDialog.getLatestAlertDialog();
            remote.open(R.string.phone_input);
            AlertDialog code = ShadowAlertDialog.getLatestAlertDialog();
            assertNotSame(form, code);
            ScreenCheck.layout(code, 560, 500, "tv-dialog-phone");
            String address = link(code.getWindow().getDecorView());
            int[] status = new int[1];
            Thread phone =
                    new Thread(() -> status[0] = post(address, "f1=https%3A%2F%2Fa.example%2Flist"));
            phone.start();
            Views.until(() -> !code.isShowing());
            phone.join();
            assertEquals(200, status[0]);
            assertTrue(form.isShowing());
            assertTrue(Remote.says(form.getWindow().getDecorView(), "https://a.example/list"));
            assertEquals("Closed", 0, post(address, "f1=x"));
        } finally {
            PhoneInput.network = before;
        }
    }

    private static String link(View view) {
        if (view instanceof TextView text) {
            var found = java.util.regex.Pattern.compile("http://\\S+[a-z0-9]").matcher(text.getText());
            return found.find() ? found.group() : null;
        }
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                String found = link(group.getChildAt(i));
                if (found != null) return found;
            }
        return null;
    }

    private static int post(String address, String body) {
        try {
            HttpURLConnection to =
                    (HttpURLConnection) new URL(address).openConnection(Proxy.NO_PROXY);
            to.setDoOutput(true);
            try (OutputStream out = to.getOutputStream()) {
                out.write(body.getBytes("UTF-8"));
            }
            return to.getResponseCode();
        } catch (IOException refused) {
            return 0;
        }
    }

    @Test
    public void searchingWorksWithTheVoice() {
        ComponentName listener = new ComponentName("speech", "speech.Listen");
        shadowOf(app.getPackageManager()).addActivityIfNotPresent(listener);
        IntentFilter speech = new IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speech.addCategory(Intent.CATEGORY_DEFAULT);
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(listener, speech);
        app.library.add(A, "Alpha");
        app.library.add(B, "Beta");
        LibraryActivity screen = start(LibraryActivity.class);
        new Remote(screen).press(KEYCODE_SEARCH).open(R.string.voice_search);
        Intent asked = shadowOf(screen).getNextStartedActivityForResult().intent;
        Intent answer =
                new Intent()
                        .putStringArrayListExtra(
                                RecognizerIntent.EXTRA_RESULTS, new ArrayList<>(List.of("beta")));
        shadowOf(screen).receiveResult(asked, Activity.RESULT_OK, answer);
        Views.idle();
        View root = screen.getWindow().getDecorView();
        assertTrue(Views.shows(root, "Beta"));
        assertFalse(Views.shows(root, "Alpha"));
    }

    @Test
    @Config(sdk = 28)
    public void olderDevicesOpenItWhenTheyStart() {
        Intent boot = new Intent(Intent.ACTION_BOOT_COMPLETED);
        new LastChannel().onReceive(app, boot);
        assertNull(shadowOf(app).getNextStartedActivity());
        app.settings.set(IptvPreferences.BOOT, true);
        new LastChannel().onReceive(app, boot);
        Intent opened = shadowOf(app).getNextStartedActivity();
        assertEquals("dev.kadr.LibraryActivity", opened.getComponent().getClassName());
    }

    @Test
    public void newerDevicesDoNotEvenTry() {
        app.settings.set(IptvPreferences.BOOT, true);
        new LastChannel().onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(shadowOf(app).getNextStartedActivity());
    }
}

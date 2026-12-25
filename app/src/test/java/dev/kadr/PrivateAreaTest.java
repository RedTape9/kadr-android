package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.WindowManager;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class PrivateAreaTest extends PrivacyTestBase {
    @Before
    public void open() {
        prepare();
    }

    private File[] files() {
        File[] files = new File(app.getNoBackupFilesDir(), "private").listFiles();
        return files == null ? new File[0] : files;
    }

    @Test
    public void sealedCopyIsEncryptedCheckedAndReadable() throws IOException {
        assertEquals(Privacy.Result.DONE, seal());
        assertEquals(1, files().length);
        byte[] stored = Files.readAllBytes(files()[0].toPath());
        byte[] start = Arrays.copyOf(Films.DATA, 16);
        assertEquals(-1, Collections.indexOfSubList(list(stored), list(start)));
        assertFalse("the original is only deleted after asking", films.deleted);
        PrivateVideos.Entry entry = app.privacy.videos.all().get(0);
        SealedProxy proxy = new SealedProxy(app.privacy.open(entry.id()));
        byte[] part = new byte[100_000];
        try {
            assertEquals(Films.DATA.length, proxy.onGetSize());
            assertEquals(part.length, proxy.onRead(50_000, part.length, part));
            assertArrayEquals(Arrays.copyOfRange(Films.DATA, 50_000, 150_000), part);
            assertEquals(10, proxy.onRead(Films.DATA.length - 10, 100, part));
        } catch (android.system.ErrnoException failed) {
            throw new AssertionError(failed);
        }
        proxy.onRelease();
    }

    private static List<Byte> list(byte[] data) {
        List<Byte> result = new ArrayList<>(data.length);
        for (byte value : data) result.add(value);
        return result;
    }

    @Test
    public void nothingAppearsOutsideTheArea() {
        app.playlists.add("Mine", FILM);
        assertEquals(Privacy.Result.DONE, hide());
        assertNull(app.library.get(FILM));
        assertTrue(app.library.list("secret", false).isEmpty());
        assertTrue(app.playlists.names().isEmpty());
        app.library.add(FILM, "Found again by a scan");
        assertNull(app.library.get(FILM));
        String backup = Backup.collect(
                                List.of(
                                        new SettingsBackup(app.settings, new PreferenceStore(app)::all),
                                        new LibraryBackup(app.library, app.files, app.remembered)),
                                1)
                        .write(null);
        assertFalse(backup.contains("film"));
        boolean[] shown = new boolean[1];
        app.privacy.show(app.privacy.videos.all().get(0), worked -> shown[0] = worked);
        await(() -> shown[0]);
        assertEquals("Secret film.mkv", app.library.get(FILM).title());
    }

    @Test
    public void failedImportsLeaveEverythingAsItWas() {
        films.broken = true;
        assertEquals(Privacy.Result.FAILED, seal());
        assertEquals(0, files().length);
        assertTrue(app.privacy.videos.all().isEmpty());
        assertNotNull(app.library.get(FILM));
    }

    @Test
    public void leftoversAreRemovedButNothingIsLostWithoutTheKey() throws IOException {
        seal();
        Files.write(new File(files()[0].getParent(), "x.part").toPath(), new byte[9]);
        app.privacy = new Privacy(app, secrets);
        app.privacy.load();
        assertEquals(1, files().length);
        app.privacy = new Privacy(app, new MemorySecrets());
        app.privacy.load();
        assertFalse(app.privacy.videos.ready());
        assertEquals("kept, the key may come back", 1, files().length);
        assertEquals(Privacy.Result.FAILED, hide());
    }

    @Test
    public void originalsGoOnlyIfAndroidAllows() {
        Boolean[] gone = new Boolean[1];
        films.protectedFile = true;
        app.privacy.deleteOriginals(List.of(FILM), all -> gone[0] = all);
        await(() -> gone[0] != null);
        assertFalse(gone[0]);
    }

    @Test
    public void providerStaysClosedWhileLocked() {
        seal();
        Uri uri = Uri.parse(app.privacy.address(app.privacy.videos.all().get(0)));
        PrivateProvider provider =
                Robolectric.setupContentProvider(PrivateProvider.class, uri.getAuthority());
        assertThrows(FileNotFoundException.class, () -> provider.openFile(uri, "r"));
        app.privacy.unlock();
        assertThrows(FileNotFoundException.class, () -> provider.openFile(uri, "rw"));
        app.privacy.lock();
        assertFalse(app.privacy.unlocked());
    }

    @Test
    public void playingLeavesNoTraceAndStopsOutOfSight() {
        hide();
        app.settings.set(Preferences.BACKGROUND, true);
        PlayerRig rig = new PlayerRig();
        app.privacy.unlock();
        rig.play(FILM);
        rig.close();
        assertNull("only the action of the area may play it", app.library.get(FILM));
        rig.play("content://films/document/other");
        rig.player.pause().stop().destroy();
        app.privacy.unlock();
        app.queue = List.of(FILM);
        rig.open(
                new Intent(app, PlayerActivity.class)
                        .setAction(PlayerActivity.PRIVATE)
                        .setData(Uri.parse(FILM)));
        assertEquals(FILM, rig.service.session.current());
        assertTrue(rig.shows("Secret film.mkv"));
        rig.service.onStartCommand(new Intent(), 0, 1);
        Notification shown = shadowOf(rig.service).getLastForegroundNotification();
        assertFalse(
                String.valueOf(shown.extras.get(Notification.EXTRA_TITLE)).contains("Secret"));
        int flags = rig.screen.getWindow().getAttributes().flags;
        assertNotEquals(0, flags & WindowManager.LayoutParams.FLAG_SECURE);
        assertNull(app.library.get(FILM));
        rig.player.pause().stop();
        assertFalse(rig.engine.playing());
        assertTrue(rig.screen.isFinishing());
    }

    @Test
    public void lockedAreaPlaysNothing() {
        hide();
        PlayerRig rig = new PlayerRig();
        rig.play("content://films/document/other");
        rig.player.pause().stop().destroy();
        app.queue = List.of(FILM);
        rig.open(
                new Intent(app, PlayerActivity.class)
                        .setAction(PlayerActivity.PRIVATE)
                        .setData(Uri.parse(FILM)));
        assertTrue(rig.screen.isFinishing());
        assertNotEquals(FILM, rig.service.session.current());
    }

    @Test
    public void choosingFilesKeepsTheAreaOpenForAMoment() {
        app.privacy.unlock();
        app.privacy.expect();
        app.privacy.lock();
        assertTrue(app.privacy.unlocked());
        app.privacy.returned();
        assertTrue(app.privacy.unlocked());
        app.privacy.expect();
        app.privacy.lock();
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(3));
        app.privacy.returned();
        assertFalse(app.privacy.unlocked());
    }

    private ActivityController<LibraryActivity> library() {
        return Robolectric.buildActivity(LibraryActivity.class).setup();
    }

    private Intent next(Activity activity) {
        return shadowOf(activity).getNextStartedActivity();
    }

    @Test
    public void appIsCoveredUntilUnlocked() {
        app.pin.set("4711");
        app.settings.set(LockPreferences.APP, true);
        app.settings.set(LockPreferences.DELAY, 30);
        app.settings.set(LockPreferences.BIOMETRIC, false);
        app.lock = new AppLock(app);
        app.registerActivityLifecycleCallbacks(app.lock);
        var library = library();
        assertEquals(
                LockActivity.class.getName(), next(library.get()).getComponent().getClassName());
        assertEquals(
                android.view.View.INVISIBLE,
                library.get().findViewById(android.R.id.content).getVisibility());
        LockActivity lock = Robolectric.buildActivity(LockActivity.class).setup().get();
        AlertDialog question = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(question.isShowing());
        lock.onBackPressed();
        assertFalse("back is no way in", lock.isFinishing());
        app.lock.unlock();
        library.pause().stop().start().resume();
        assertEquals(
                android.view.View.VISIBLE,
                library.get().findViewById(android.R.id.content).getVisibility());
    }

    @Test
    public void lockNeedsAPin() {
        app.settings.set(LockPreferences.APP, true);
        assertFalse("nobody may be locked out", app.lock.locked());
        app.pin.set("4711");
        app.lock = new AppLock(app);
        assertTrue(app.lock.locked());
    }

    @Test
    @Config(sdk = 30)
    public void previewCanBeHidden() {
        app.settings.set(LockPreferences.RECENTS, true);
        int flags = library().get().getWindow().getAttributes().flags;
        assertNotEquals(0, flags & WindowManager.LayoutParams.FLAG_SECURE);
        app.settings.set(LockPreferences.RECENTS, false);
        flags = library().get().getWindow().getAttributes().flags;
        assertEquals(0, flags & WindowManager.LayoutParams.FLAG_SECURE);
    }
}

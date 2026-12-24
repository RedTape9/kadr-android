package dev.kadr;

import static dev.kadr.Views.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Looper;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class OpenActivityTest {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private ServerSocket server;
    private OpenActivity screen;

    @Before
    public void prepare() throws IOException {
        Startup.finish(app);
        server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
    }

    @After
    public void close() throws IOException {
        server.close();
    }

    private Intent open(Intent intent) {
        ShadowToast.reset();
        screen = Robolectric.buildActivity(OpenActivity.class, intent).create().get();
        until(screen::isFinishing);
        return shadowOf(screen).getNextStartedActivity();
    }

    private Intent view(String address) {
        return open(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
    }

    private static Intent share(String text) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
    }

    private String serve(String path, String... answers) {
        Thread thread =
                new Thread(
                        () -> {
                            for (String answer : answers)
                                try (Socket client = server.accept()) {
                                    var in =
                                            new BufferedReader(
                                                    new InputStreamReader(client.getInputStream()));
                                    while (!in.readLine().isEmpty()) {}
                                    client.getOutputStream()
                                            .write(answer.getBytes(StandardCharsets.UTF_8));
                                } catch (IOException ignored) {
                                    // The test notices the missing answer.
                                }
                        });
        thread.setDaemon(true);
        thread.start();
        return "http://127.0.0.1:" + server.getLocalPort() + path;
    }

    private static String ok(String text) {
        return "HTTP/1.1 200 OK\r\nContent-Length: "
                + text.getBytes(StandardCharsets.UTF_8).length
                + "\r\nConnection: close\r\n\r\n"
                + text;
    }

    @Test
    public void linksAreCheckedStoredAndPlayed() {
        assertEquals(
                "rtsp://cam.example/1", view("rtsp://cam.example/1").getDataString());
        assertEquals("cam.example/1", app.library.get("rtsp://cam.example/1").title());
        view("https://h.example/a.mp4?token=x");
        assertEquals("h.example/a.mp4", app.library.get("https://h.example/a.mp4?token=x").title());
        int known = app.library.list("", false).size();
        for (String bad :
                List.of(
                        "https://u:p@h.example/a.mp4",
                        "file:///data/data/dev.kadr.player/databases/kadr.db",
                        "content://dev.kadr.player.private/1",
                        "content://10@dev.kadr.player/1",
                        "javascript:alert(1)")) {
            assertNull(bad, view(bad));
            assertEquals(1, ShadowToast.shownToastCount());
        }
        assertEquals(known, app.library.list("", false).size());
    }

    @Test
    public void sharedTextsAndFilesBecomeTheQueue() {
        Intent player = open(share("Neu: https://a.example/1.mp4 und https://a.example/2.mp4!"));
        assertEquals("https://a.example/1.mp4", player.getDataString());
        assertEquals(List.of("https://a.example/1.mp4", "https://a.example/2.mp4"), app.queue);
        assertNull(open(share("only words")));
        ArrayList<Uri> files =
                new ArrayList<>(List.of(Uri.parse("content://o/1"), Uri.parse("content://o/2")));
        player =
                open(
                        new Intent(Intent.ACTION_SEND_MULTIPLE)
                                .setType("video/*")
                                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, files));
        assertEquals("content://o/1", player.getDataString());
        assertEquals(List.of("content://o/1", "content://o/2"), app.queue);
        assertEquals(2, player.getClipData().getItemCount());
        assertTrue((player.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void hlsIsOneVideoAndPlaylistsAreAQueue() {
        String hls = serve("/a.m3u8", ok("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8"));
        assertEquals(hls, view(hls).getDataString());
        assertEquals(List.of(hls), app.queue);
        String moved = "HTTP/1.1 302 Found\r\nLocation: /new/b.m3u\r\nConnection: close\r\n\r\n";
        String list =
                serve(
                        "/b.m3u",
                        moved,
                        ok("#EXTM3U\n#EXTINF:5,Eins\n1.mp4\nfile:///etc/hosts\nhttps://h.example/2\n"));
        String base = list.replace("/b.m3u", "/new/");
        assertEquals(base + "1.mp4", view(list).getDataString());
        assertEquals(List.of(base + "1.mp4", "https://h.example/2"), app.queue);
        assertEquals("Eins", app.library.get(base + "1.mp4").title());
    }

    @Test
    public void redirectsCannotLeaveHttp() {
        String list =
                serve(
                        "/b.m3u",
                        "HTTP/1.1 302 Found\r\nLocation: file:///etc/hosts\r\nConnection: close\r\n\r\n");
        assertEquals(list, view(list).getDataString()); // The player explains the problem.
    }

    private void handed(Intent intent, String address) {
        assertEquals(SourcesActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(address, intent.getDataString());
        assertTrue(app.library.list("", false).isEmpty());
    }

    @Test
    public void channelListsGoToTheTelevisionArea() {
        String list = "#EXTM3U\n#EXTINF:-1 tvg-id=\"1\" group-title=\"N\",Eins\nhttp://h.example/1\n";
        Uri file = Uri.parse("content://files/tv.m3u");
        shadowOf(app.getContentResolver())
                .registerInputStream(
                        file, new ByteArrayInputStream(list.getBytes(StandardCharsets.UTF_8)));
        Intent typed = new Intent(Intent.ACTION_VIEW).setDataAndType(file, "audio/x-mpegurl");
        handed(open(typed), file.toString());
        // Far larger than any playlist would be accepted.
        String huge = serve("/tv.m3u", ok(list + "#\n".repeat(5 << 20)));
        handed(view(huge), huge);
        String shared = serve("/tv.m3u8", ok(list));
        handed(open(share("Liste: " + shared)), shared);
        Intent text = open(share(list));
        handed(text, null);
        assertEquals(list, text.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test
    public void unreachableListWithAKeyIsNotStored() {
        String list = serve("/tv.m3u?token=x", "HTTP/1.1 403 No\r\nConnection: close\r\n\r\n");
        handed(view(list), list);
    }

    private boolean accepts(Intent intent) {
        intent.addCategory(Intent.CATEGORY_DEFAULT).setPackage(app.getPackageName());
        return app.getPackageManager().queryIntentActivities(intent, 0).stream()
                .anyMatch(found -> found.activityInfo.name.endsWith("OpenActivity"));
    }

    @Test
    public void manifestOffersTheAppForVideosLinksAndPlaylists() {
        for (String address :
                List.of("https://h/a/b.m3u8", "http://h/film.mkv", "rtsp://h/1", "mms://h/1", "udp://239.0.0.1:1"))
            assertTrue(address, accepts(new Intent(Intent.ACTION_VIEW, Uri.parse(address))));
        assertFalse(accepts(new Intent(Intent.ACTION_VIEW, Uri.parse("https://h/index.html"))));
        for (String type : List.of("video/mp4", "audio/x-mpegurl", "application/xspf+xml"))
            for (String address : List.of("content://a/1", "https://h/x"))
                assertTrue(
                        type,
                        accepts(
                                new Intent(Intent.ACTION_VIEW)
                                        .setDataAndType(Uri.parse(address), type)));
        assertTrue(accepts(new Intent(Intent.ACTION_SEND).setType("text/plain")));
        assertTrue(accepts(new Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*")));
    }

    @Test
    public void onlyOneScreenAnswersOtherApps() {
        for (Intent intent :
                List.of(
                        share("x"),
                        new Intent(Intent.ACTION_VIEW)
                                .setDataAndType(Uri.parse("content://a/1"), "audio/x-mpegurl")))
            assertEquals(
                    1,
                    app.getPackageManager()
                            .queryIntentActivities(
                                    intent.addCategory(Intent.CATEGORY_DEFAULT)
                                            .setPackage(app.getPackageName()),
                                    0)
                            .size());
    }

    @Test
    public void newVideoReplacesTheRunningOne() {
        app.engines = (context, listener) -> new FakeVideoEngine(listener);
        PlaybackService service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        ActivityController<PlayerActivity> player =
                Robolectric.buildActivity(PlayerActivity.class, view("https://a.example/1.mp4"))
                        .setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
        assertEquals("https://a.example/1.mp4", service.session.current());
        player.newIntent(view("https://a.example/2.mp4"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
        assertEquals("https://a.example/2.mp4", service.session.current());
        assertEquals(List.of("https://a.example/2.mp4"), service.session.policy().queue());
    }
}

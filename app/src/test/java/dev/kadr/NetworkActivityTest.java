package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import dev.kadr.sources.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

public class NetworkActivityTest extends Layouts {
    private NetworkFixture fixture;
    private Kadr app;
    private Runnable discovered;

    public NetworkActivityTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new NetworkFixture(app);
        app.network = fixture.network;
        app.finders =
                (context, changed) ->
                        new ServerFinder(context, changed) {
                            @Override
                            void start() {
                                discovered =
                                        () -> add(new Found(ServerKind.SMB, "FRITZ-NAS", "smb://192.168.178.1"));
                            }
                        };
        fixture.server.files.put("/dav/Ein Film mit etwas längerem Namen.mkv", new byte[4_500_000]);
        fixture.server.files.put("/dav/film.srt", new byte[10]);
        fixture.server.files.put("/dav/Serie/s1.mkv", new byte[20]);
    }

    @After
    public void close() {
        fixture.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static AlertDialog dialog() {
        settle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private ListView list(NetworkActivity screen) {
        return (ListView) find(screen.getWindow().getDecorView(), ListView.class);
    }

    private void tap(NetworkActivity screen, int row) {
        list(screen).performItemClick(null, row, row);
        settle();
    }

    private List<String> rows(NetworkActivity screen) {
        List<String> result = new ArrayList<>();
        NetworkRows rows = (NetworkRows) list(screen).getAdapter();
        for (int i = 0; i < rows.getCount(); i++) result.add(rows.getItem(i).title());
        return result;
    }

    private static List<EditText> fields(View view) {
        List<EditText> result = new ArrayList<>();
        if (view instanceof EditText field) result.add(field);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) result.addAll(fields(group.getChildAt(i)));
        return result;
    }

    private NetworkActivity start() {
        NetworkActivity screen = Robolectric.buildActivity(NetworkActivity.class).setup().get();
        settle();
        return screen;
    }

    @Test
    public void addsServerAndPlaysFromIt() throws Exception {
        Login login = NetworkFixture.LOGIN;
        String expected = login.user() + ":" + login.password();
        fixture.server.authorization =
                "Basic " + Base64.getEncoder().encodeToString(expected.getBytes());
        NetworkActivity screen = start();
        layout(screen, 320, 568, "network-empty");
        discovered.run();
        assertEquals(List.of(app.getString(R.string.network_found), "FRITZ-NAS"), rows(screen));
        click(screen, R.string.network_add);
        layout(dialog(), "dialog-network-kinds");
        dialog().getListView().performItemClick(null, 4, 4);
        AlertDialog form = dialog();
        List<EditText> fields = fields(form.getWindow().getDecorView());
        Button connect = form.getButton(AlertDialog.BUTTON_POSITIVE);
        connect.performClick();
        assertNotNull(fields.get(0).getError());
        fields.get(0).setText(fixture.server.root + "/dav");
        fields.get(0).setError(null);
        fields.get(2).setText(login.user());
        fields.get(3).setText("wrong");
        connect.performClick();
        settle();
        assertTrue("Stays open to correct the login", form.isShowing());
        layout(form, "dialog-network-login");
        fields.get(1).setText("Zuhause");
        fields.get(3).setText(login.password());
        connect.performClick();
        settle();
        assertFalse(form.isShowing());
        assertEquals(List.of("Serie", "Ein Film mit etwas längerem Namen.mkv"), rows(screen));
        tap(screen, 1);
        Intent player = shadowOf(screen).getNextStartedActivity();
        assertEquals(app.queue, List.of(player.getDataString()));
        Video video = app.library.get(player.getDataString());
        assertEquals("Ein Film mit etwas längerem Namen.mkv", video.title());
        screen.onBackPressed();
        settle();
        assertEquals("Zuhause", rows(screen).get(0));
        layout(screen, 320, 568, "network-servers");
    }

    @Test
    public void walksThroughFoldersAndSurvivesRotation() throws Exception {
        oneLanguageIsEnough();
        fixture.save(fixture.draft("Zuhause"));
        var controller = Robolectric.buildActivity(NetworkActivity.class).setup();
        settle();
        tap(controller.get(), 0);
        tap(controller.get(), 0);
        assertEquals(List.of("s1.mkv"), rows(controller.get()));
        controller.recreate();
        settle();
        assertEquals(List.of("s1.mkv"), rows(controller.get()));
        controller.get().onBackPressed();
        settle();
        assertEquals(2, rows(controller.get()).size());
    }

    @Test
    public void showsFolderAndTakesItIntoTheLibrary() throws Exception {
        Server server = fixture.save(fixture.draft("Zuhause"));
        NetworkActivity screen = start();
        tap(screen, 0);
        View root = layout(screen, 320, 568, "network-folder");
        assertTrue(bounds(root, app.getString(R.string.more)).width() >= 48);
        click(screen, R.string.more);
        layout(dialog(), "dialog-network-folder");
        dialog().getListView().performItemClick(null, 0, 0);
        settle();
        assertEquals(2, app.library.list("", false).size());
        screen.onBackPressed();
        settle();
        ((NetworkRows) list(screen).getAdapter()).getItem(0).more().run();
        dialog().getListView().performItemClick(null, 1, 1);
        layout(dialog(), "dialog-network-remove");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        settle();
        assertEquals(List.of(), app.library.list("", false));
        assertEquals(List.of(), fixture.servers());
        assertNotNull(server);
    }

    @Test
    public void explainsWhyAServerIsSilent() throws Exception {
        fixture.save(fixture.draft("Zuhause"));
        NetworkActivity screen = start();
        fixture.server.close();
        tap(screen, 0);
        View root = layout(screen, 320, 568, "network-error");
        bounds(root, app.getString(R.string.network_error_unreachable));
        bounds(root, app.getString(R.string.retry));
    }

    @Test
    public void showsFilmsOfAMediaServer() throws Exception {
        MediaServerFake media = new MediaServerFake(fixture.server);
        media.position = 900_000;
        fixture.server.files.put("/Items/a1/Images/Primary", poster());
        fixture.server.type = "image/png";
        fixture.save(media.draft(fixture.server));
        NetworkActivity screen = start();
        tap(screen, 0);
        tap(screen, 0);
        assertEquals(List.of("Glück (2020)"), rows(screen));
        layout(screen, 320, 568, "network-films");
        settle();
        layout(screen, 320, 568, "network-films");
        assertTrue(
                fixture.server.requests.stream()
                        .anyMatch(request -> request.path().equals("/Items/a1/Images/Primary")));
        media.played = true;
        media.position = 0;
        click(screen, R.string.back);
        settle();
        tap(screen, 0);
        View root = layout(screen, 320, 568, "network-watched");
        ArrayList<View> found = new ArrayList<>();
        root.findViewsWithText(
                found, app.getString(R.string.network_watched), View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
    }

    private static byte[] poster() {
        var picture = android.graphics.Bitmap.createBitmap(400, 600, android.graphics.Bitmap.Config.ARGB_8888);
        picture.eraseColor(0xff5d8f78);
        var out = new java.io.ByteArrayOutputStream();
        picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    @Test
    public void connectsPlexWithACode() throws Exception {
        String root = fixture.server.root;
        String port = root.substring(root.lastIndexOf(':') + 1);
        fixture.network.plex = root;
        Map<String, String> pages = new HashMap<>();
        pages.put("/pins", "{\"id\":1,\"code\":\"FD54\"}");
        pages.put("/pins/1", "{\"id\":1,\"authToken\":\"t\"}");
        pages.put(
                "/resources",
                "[{\"name\":\"Wohnzimmer\",\"provides\":\"server\",\"accessToken\":\"t1\",\"connections\":"
                        + "[{\"address\":\"127.0.0.1\",\"port\":" + port + ",\"local\":true}]}]");
        pages.put("/identity", "{}");
        pages.put(
                "/library/sections",
                "{\"MediaContainer\":{\"Directory\":[{\"key\":\"1\",\"type\":\"movie\",\"title\":\"Filme\"}]}}");
        fixture.server.handler =
                request ->
                        pages.containsKey(request.path())
                                ? FileServer.Answer.text(200, pages.get(request.path()))
                                : null;
        // Everything runs at once here, so the code is only visible while waiting has not begun.
        NetworkActivity screen = start();
        click(screen, R.string.network_add);
        dialog().getListView().performItemClick(null, ServerKind.PLEX.ordinal(), ServerKind.PLEX.ordinal());
        settle();
        assertEquals(List.of("Filme"), rows(screen));
        assertEquals("Wohnzimmer", fixture.servers().get(0).name());
        pages.remove("/pins/1");
        screen.onBackPressed();
        settle();
        click(screen, R.string.network_add);
        dialog().getListView().performItemClick(null, ServerKind.PLEX.ordinal(), ServerKind.PLEX.ordinal());
        layout(dialog(), "dialog-network-plex");
        ArrayList<View> found = new ArrayList<>();
        dialog().getWindow()
                .getDecorView()
                .findViewsWithText(
                        found,
                        app.getString(R.string.network_plex_expired),
                        View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
    }
}

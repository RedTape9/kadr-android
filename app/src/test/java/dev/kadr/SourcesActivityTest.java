package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

public class SourcesActivityTest extends Layouts {
    private IptvFixture fixture;

    public SourcesActivityTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app);
        app.iptv = fixture.iptv;
    }

    @After
    public void close() {
        fixture.close();
    }

    private SourcesActivity start(Intent intent) {
        SourcesActivity screen =
                Robolectric.buildActivity(SourcesActivity.class, intent).setup().get();
        settle();
        return screen;
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static AlertDialog dialog() {
        settle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private static void choose(int index) {
        dialog().getListView().performItemClick(null, index, index);
    }

    private static List<EditText> fields(View view) {
        List<EditText> result = new ArrayList<>();
        if (view instanceof EditText field) result.add(field);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                result.addAll(fields(group.getChildAt(i)));
        return result;
    }

    private static List<EditText> fields() {
        return fields(dialog().getWindow().getDecorView());
    }

    private static void press(int button) {
        dialog().getButton(button).performClick();
        settle();
    }

    private static final String LOGIN = "/get.php?username=bob&password=topsecret";

    private void pages() {
        fixture.page("/tv", "#EXTM3U\n#EXTINF:-1,A\nhttp://h/1\n#EXTINF:-1,B\nfile:///x");
        fixture.page("/get.php", "#EXTM3U\n#EXTINF:-1,A\nhttp://h/live/bob/topsecret/1.ts");
        fixture.pages.put(
                "/player_api.php",
                query ->
                        query.endsWith("get_live_streams")
                                ? "[{\"stream_id\":1,\"name\":\"X\"}]"
                                : query.contains("action")
                                        ? "[]"
                                        : "{\"user_info\":{\"auth\":1,\"status\":\"Active\","
                                                + "\"exp_date\":1798761600,\"max_connections\":2}}");
    }

    private List<IptvSourceInfo> sources() {
        return fixture.<List<IptvSourceInfo>>await(fixture.iptv::sources);
    }

    @Test
    public void addsListByAddressAndShowsEveryDialog() throws Exception {
        pages();
        SourcesActivity screen = start(new Intent());
        layout(screen, 320, 568, "sources-empty");
        click(screen, R.string.iptv_source_add);
        layout(dialog(), "dialog-source-add");
        choose(0);
        List<EditText> fields = fields();
        press(AlertDialog.BUTTON_POSITIVE);
        assertNotNull(fields.get(1).getError());
        fields.get(0).setText("Zuhause");
        fields.get(1).setText(fixture.root + "/tv");
        layout(dialog(), "dialog-source-address");
        press(AlertDialog.BUTTON_POSITIVE);
        layout(dialog(), "dialog-source-added");
        assertEquals("Zuhause", sources().get(0).name());
        View root = layout(screen, 320, 568, "sources");
        bounds(root, "Zuhause");
        click(screen, R.string.more);
        layout(dialog(), "dialog-source-menu");
        choose(2);
        layout(dialog(), "dialog-source-settings");
        assertEquals("30", fields().get(0).getText().toString());
        fields().get(3).setText("nonsense");
        press(AlertDialog.BUTTON_POSITIVE);
        assertNotNull(fields().get(3).getError());
        fields().get(3).setText("");
        fields().get(1).setText("3");
        press(AlertDialog.BUTTON_POSITIVE);
        assertEquals(3, sources().get(0).connections());
    }

    @Test
    public void savedLoginIsNeverShown() throws Exception {
        pages();
        fixture.add(
                IptvDraft.xtream(
                        "X",
                        new XtreamAccess(fixture.root, "bob", "topsecret"),
                        Map.of("Cookie", "topsecret"),
                        XtreamSource.Format.TS));
        SourcesActivity screen = start(new Intent());
        layout(screen, 320, 568, "sources-account");
        click(screen, R.string.more);
        choose(1);
        layout(dialog(), "dialog-source-edit");
        for (EditText field : fields()) {
            String shown = field.getText() + " " + field.getHint();
            assertFalse(shown, shown.contains("topsecret") || shown.contains("bob"));
        }
        fields().get(0).setText("Neu");
        press(AlertDialog.BUTTON_POSITIVE);
        IptvSourceInfo source = sources().get(0);
        assertEquals("Neu", source.name());
        IptvAccess access =
                fixture.<IptvAccess>await(done -> fixture.iptv.access(source.id(), done));
        assertEquals("topsecret", access.password());
        assertEquals(Map.of("Cookie", "topsecret"), access.headers());
    }

    @Test
    public void addressWithLoginIsOfferedAsAccount() throws Exception {
        pages();
        Intent shared =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Meine Liste " + fixture.root + LOGIN);
        SourcesActivity screen = start(shared);
        assertTrue("Nothing happens without consent", sources().isEmpty());
        press(AlertDialog.BUTTON_POSITIVE);
        layout(dialog(), "dialog-source-offer");
        press(AlertDialog.BUTTON_NEGATIVE);
        assertEquals(IptvType.M3U_ADDRESS, sources().get(0).type());

        click(screen, R.string.more);
        choose(4);
        layout(dialog(), "dialog-source-convert");
        press(AlertDialog.BUTTON_POSITIVE);
        settle();
        assertEquals(1, sources().size());
        assertEquals(IptvType.XTREAM, sources().get(0).type());
    }

    @Test
    public void sharedListsAreRecognized() throws Exception {
        String text = "#EXTM3U\n#EXTINF:-1,A\nhttp://h/1";
        start(new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text));
        layout(dialog(), "dialog-source-text");
        press(AlertDialog.BUTTON_POSITIVE);
        assertEquals(IptvType.M3U_TEXT, sources().get(0).type());

        Uri file = Uri.parse("content://files/list.m3u");
        shadowOf(RuntimeEnvironment.getApplication().getContentResolver())
                .registerInputStream(file, new java.io.ByteArrayInputStream(text.getBytes()));
        start(new Intent(Intent.ACTION_VIEW, file));
        layout(dialog(), "dialog-source-file");
        press(AlertDialog.BUTTON_POSITIVE);
        assertEquals(2, sources().size());
    }

    @Test
    public void failuresAndGuidesAreExplained() throws Exception {
        SourcesActivity screen = start(new Intent());
        for (IptvException.Reason reason : IptvException.Reason.values())
            assertFalse(IptvTexts.reason(screen, reason).isBlank());
        click(screen, R.string.iptv_source_add);
        choose(1);
        layout(dialog(), "dialog-source-xtream");
        List<EditText> fields = fields();
        fields.get(1).setText(fixture.root);
        fields.get(2).setText("a");
        fields.get(3).setText("b");
        press(AlertDialog.BUTTON_POSITIVE);
        layout(dialog(), "dialog-source-failed");
        assertTrue(sources().isEmpty());

        click(screen, R.string.iptv_guides);
        layout(dialog(), "dialog-guides-empty");
        press(AlertDialog.BUTTON_POSITIVE);
        layout(dialog(), "dialog-guide-add");
        fixture.page("/g", "<tv></tv>");
        fields().get(0).setText(fixture.root + "/g");
        press(AlertDialog.BUTTON_POSITIVE);
        click(screen, R.string.iptv_guides);
        layout(dialog(), "dialog-guides");
        choose(0);
        choose(1);
        layout(dialog(), "dialog-guide-shift");
        dialog().getListView().performItemClick(null, 7, 7);
        List<GuideInfo> guides =
                fixture.<List<GuideInfo>>await(
                        done -> fixture.iptv.<List<GuideInfo>>guides(IptvGuides::list, null, done));
        assertEquals(30, guides.get(0).shiftMinutes());
    }

    @Test
    public void portalsAndDevicesAreAdded() throws Exception {
        SourcesActivity screen = start(new Intent());
        click(screen, R.string.iptv_source_add);
        choose(4);
        layout(dialog(), "dialog-source-portal");
        List<EditText> fields = fields();
        fields.get(1).setText(fixture.root + "/c/");
        fields.get(2).setText("00:1A:79");
        press(AlertDialog.BUTTON_POSITIVE);
        assertNotNull("Nothing is completed or guessed", fields.get(2).getError());
        AlertDialog form = dialog();
        assertTrue(form.isShowing());
        form.dismiss();

        fixture.page(
                "/lineup.json",
                "[{\"GuideNumber\":\"5\",\"GuideName\":\"KTVU\",\"URL\":\"http://h/5\"}]");
        click(screen, R.string.iptv_source_add);
        choose(5);
        layout(dialog(), "dialog-source-device");
        Spinner device =
                (Spinner) find(dialog().getWindow().getDecorView(), Spinner.class);
        device.setSelection(1);
        settle();
        fields().get(1).setText(fixture.root);
        press(AlertDialog.BUTTON_POSITIVE);
        settle();
        assertEquals(IptvType.HDHOMERUN, sources().get(0).type());
        assertEquals(
                List.of("KTVU"), fixture.names(IptvFilter.of(IptvKind.CHANNEL)));
    }
}

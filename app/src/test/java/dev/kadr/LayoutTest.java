package dev.kadr;

import static org.junit.Assert.*;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.*;
import java.util.*;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayoutTest {
    private final String language;

    public LayoutTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static List<Object[]> languages() {
        return List.of(new Object[] {"en"}, new Object[] {"de"}, new Object[] {"ru"});
    }

    @Before
    public void useLanguage() {
        RuntimeEnvironment.setQualifiers("+" + language);
    }

    private View layout(Activity activity, int w, int h, String name) throws Exception {
        View v = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        return draw(v, name);
    }

    private View layout(AlertDialog dialog, String name) throws Exception {
        View v = dialog.getWindow().getDecorView();
        v.measure(
                View.MeasureSpec.makeMeasureSpec(328, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST));
        return draw(v, name);
    }

    private View draw(View v, String name) throws Exception {
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        v.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(0xff101314);
        v.draw(canvas);
        File out = new File("build/screens");
        out.mkdirs();
        try (FileOutputStream file =
                new FileOutputStream(new File(out, name + "-" + language + ".png"))) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, file));
        }
        assertTextFits(v);
        return v;
    }

    private void assertTextFits(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) assertTextFits(group.getChildAt(i));
        if (!(view instanceof TextView text) || text.getText().length() == 0) return;
        String label = language + ": " + text.getText();
        var lines = text.getLayout();
        assertNotNull(label, lines);
        int width = text.getWidth() - text.getTotalPaddingLeft() - text.getTotalPaddingRight();
        int height = text.getHeight() - text.getTotalPaddingTop() - text.getTotalPaddingBottom();
        assertTrue(label + " is too tall", lines.getHeight() <= height);
        for (int i = 0; i < lines.getLineCount(); i++) {
            assertEquals(label + " is shortened", 0, lines.getEllipsisCount(i));
            assertTrue(label + " is too wide", lines.getLineMax(i) <= width + 1);
            int end = lines.getLineEnd(i);
            assertTrue(
                    label + " breaks inside a word",
                    end == text.length()
                            || !Character.isLetterOrDigit(text.getText().charAt(end - 1))
                            || !Character.isLetterOrDigit(text.getText().charAt(end)));
        }
    }

    private Rect bounds(View root, String label) {
        ArrayList<View> views = new ArrayList<>();
        root.findViewsWithText(
                views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        views.removeIf(v -> !label.contentEquals(name(v)));
        assertFalse(label, views.isEmpty());
        Rect area = new Rect();
        assertTrue(label, views.get(0).getGlobalVisibleRect(area));
        return area;
    }

    private CharSequence name(View view) {
        if (view.getContentDescription() != null) return view.getContentDescription();
        return ((TextView) view).getText();
    }

    private void click(Activity activity, int label) {
        ArrayList<View> views = new ArrayList<>();
        activity.getWindow()
                .getDecorView()
                .findViewsWithText(
                        views,
                        activity.getString(label),
                        View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        views.get(0).performClick();
    }

    private LibraryActivity library() {
        return Robolectric.buildActivity(LibraryActivity.class).setup().get();
    }

    @Test
    public void primaryActionsFitOnSmallPhone() throws Exception {
        LibraryActivity library = library();
        View root = layout(library, 360, 720, "library");
        assertTrue(
                bounds(root, library.getString(R.string.open_video)).right
                        < bounds(root, library.getString(R.string.add_folder)).left);
        assertTrue(bounds(root, library.getString(R.string.open_link)).width() >= 48);
    }

    @Test
    public void libraryStatesFitOnNarrowPhone() throws Exception {
        LibraryActivity library = library();
        layout(library, 320, 568, "library-narrow");
        click(library, R.string.favorites);
        layout(library, 320, 568, "favorites");
        click(library, R.string.search);
        EditText search = (EditText) find(library.getWindow().getDecorView(), EditText.class);
        search.setText("x");
        layout(library, 320, 568, "search");
    }

    private View find(View view, Class<?> type) {
        if (type.isInstance(view)) return view;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), type);
                if (result != null) return result;
            }
        return null;
    }

    @Test
    public void untitledVideosAreListedInTheAppLanguage() throws Exception {
        LibraryActivity library = library();
        library.app().library.add("content://test/1", "");
        library.app().library.add("https://a.example/live", "");
        library.app().library.progress("content://test/1", 65_000, 130_000);
        library.app().library.star("content://test/1");
        click(library, R.string.all_videos);
        View root = layout(library, 360, 720, "videos");
        bounds(root, library.getString(R.string.video));
        bounds(root, library.getString(R.string.stream));
    }

    @Test
    public void dialogsFitOnSmallPhone() throws Exception {
        LibraryActivity library = library();
        click(library, R.string.sort_order);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-sort");
        click(library, R.string.open_link);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-link");
        click(library, R.string.playlists);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-playlists");
        library.app().library.add("content://test/1", "");
        library.getSharedPreferences("playlists", 0)
                .edit()
                .putString("A", "[\"content://test/1\"]")
                .commit();
        LibraryActivity filled = library();
        click(filled, R.string.playlists);
        AlertDialog names = ShadowAlertDialog.getLatestAlertDialog();
        names.getListView().performItemClick(null, 0, 0);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-playlist");
    }

    @Test
    public void timelineDoesNotCoverPlayInLandscape() throws Exception {
        PlayerActivity player = player();
        View root = layout(player, 600, 270, "player");
        assertTrue(
                bounds(root, player.getString(R.string.pause)).bottom
                        <= bounds(root, player.getString(R.string.position)).top);
    }

    @Test
    public void playerMessagesFitOnNarrowPhone() throws Exception {
        PlayerActivity player = player();
        for (int id :
                List.of(
                        R.string.loop_from,
                        R.string.background_off,
                        R.string.sleep_timer_off,
                        R.string.brightness_level)) {
            player.message(player.getString(id, "1:00:00"));
            layout(player, 320, 568, "message-" + player.getResources().getResourceEntryName(id));
        }
    }

    @Test
    public void accessibilityClickTogglesPlaybackControls() throws Exception {
        PlayerActivity player = player();
        String pause = player.getString(R.string.pause);
        View root = layout(player, 360, 720, "portrait");
        assertTrue(root.performClick());
        ArrayList<View> buttons = new ArrayList<>();
        root.findViewsWithText(buttons, pause, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(buttons.isEmpty() || !buttons.get(0).isShown());
        root.performClick();
        assertTrue(bounds(root, pause).width() >= 48);
    }

    private PlayerActivity player() {
        Intent input = new Intent().setData(Uri.parse("content://test/film.mkv"));
        return Robolectric.buildActivity(PlayerActivity.class, input).setup().get();
    }
}

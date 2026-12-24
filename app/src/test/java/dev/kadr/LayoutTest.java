package dev.kadr;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

import java.io.*;
import java.util.ArrayList;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayoutTest {
    @Before
    public void loadLibrary() {
        Startup.finish(RuntimeEnvironment.getApplication());
    }

    private View layout(Activity activity, int w, int h, String name) throws Exception {
        View v = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(0xff101314);
        v.draw(canvas);
        File out = new File("build/screens");
        out.mkdirs();
        try (FileOutputStream file = new FileOutputStream(new File(out, name + ".png"))) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, file));
        }
        return v;
    }

    private Rect bounds(View root, String label) {
        ArrayList<View> views = new ArrayList<>();
        root.findViewsWithText(
                views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        assertFalse(label, views.isEmpty());
        Rect area = new Rect();
        assertTrue(label, views.get(0).getGlobalVisibleRect(area));
        return area;
    }

    @Test
    public void primaryActionsFitOnSmallPhone() throws Exception {
        LibraryActivity library = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        View root = layout(library, 360, 720, "library");
        assertTrue(bounds(root, "Открыть видео").right < bounds(root, "Добавить папку").left);
        assertTrue(bounds(root, "Открыть ссылку").width() >= 48);
    }

    @Test
    public void timelineDoesNotCoverPlayInLandscape() throws Exception {
        Intent input = new Intent().setData(Uri.parse("content://test/film.mkv"));
        PlayerActivity player =
                Robolectric.buildActivity(PlayerActivity.class, input).setup().get();
        View root = layout(player, 600, 270, "player");
        assertTrue(bounds(root, "Пауза").bottom <= bounds(root, "Позиция видео").top);
    }

    @Test
    public void accessibilityClickTogglesPlaybackControls() throws Exception {
        Intent input = new Intent().setData(Uri.parse("content://test/film.mkv"));
        PlayerActivity player =
                Robolectric.buildActivity(PlayerActivity.class, input).setup().get();
        View root = layout(player, 360, 720, "portrait");
        assertTrue(root.performClick());
        ArrayList<View> buttons = new ArrayList<>();
        root.findViewsWithText(buttons, "Пауза", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(buttons.isEmpty() || !buttons.get(0).isShown());
        root.performClick();
        assertTrue(bounds(root, "Пауза").width() >= 48);
    }
}

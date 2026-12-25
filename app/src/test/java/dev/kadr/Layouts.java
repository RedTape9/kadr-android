package dev.kadr;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

import java.io.*;
import java.util.*;

/** Draws screens in every language into build/screens and checks that no text is cut off. */
@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public abstract class Layouts {
    final String language;
    /** With letters twice as large, long words may continue in the next line. */
    boolean large;

    Layouts(String language) {
        this.language = language;
    }

    /** For behaviour that has nothing to do with the language. */
    void oneLanguageIsEnough() {
        assumeTrue(language.equals("en"));
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static List<Object[]> languages() {
        return Preferences.LANGUAGE.options().stream()
                .filter(tag -> !tag.isEmpty())
                .map(tag -> new Object[] {tag})
                .toList();
    }

    @Before
    public void prepare() {
        RuntimeEnvironment.setQualifiers("+" + language);
        Startup.finish(RuntimeEnvironment.getApplication());
    }

    View layout(Activity activity, int w, int h, String name) throws Exception {
        View v = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        return draw(v, name);
    }

    View layout(AlertDialog dialog, String name) throws Exception {
        View v = dialog.getWindow().getDecorView();
        // The window does this when it is shown on a device.
        v.setLayoutDirection(
                dialog.getContext().getResources().getConfiguration().getLayoutDirection());
        v.measure(
                View.MeasureSpec.makeMeasureSpec(328, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST));
        return draw(v, name);
    }

    View draw(View v, String name) throws Exception {
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        v.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Palette.of(v.getContext()).background());
        // Scrolls single-line fields to their start, as on a device.
        v.getViewTreeObserver().dispatchOnPreDraw();
        v.draw(canvas);
        File out = new File("build/screens");
        out.mkdirs();
        try (FileOutputStream file =
                new FileOutputStream(new File(out, name + "-" + language + ".png"))) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, file));
        }
        assertTextFits(v);
        AccessibilityCheck.check(v, bmp);
        return v;
    }

    void assertTextFits(View view) {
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
            if (!large) assertTrue(
                    label + " breaks inside a word",
                    // Buttons turn ß into SS and so become longer than their text.
                    end >= text.length()
                            || !Character.isLetterOrDigit(text.getText().charAt(end - 1))
                            || !Character.isLetterOrDigit(text.getText().charAt(end)));
        }
    }

    Rect bounds(View root, String label) {
        ArrayList<View> views = new ArrayList<>();
        root.findViewsWithText(
                views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        views.removeIf(v -> !label.contentEquals(name(v)));
        assertFalse(label, views.isEmpty());
        Rect area = new Rect();
        assertTrue(label, views.get(0).getGlobalVisibleRect(area));
        return area;
    }

    CharSequence name(View view) {
        if (view.getContentDescription() != null) return view.getContentDescription();
        return ((TextView) view).getText();
    }

    void click(Activity activity, int label) {
        ArrayList<View> views = new ArrayList<>();
        activity.getWindow()
                .getDecorView()
                .findViewsWithText(
                        views,
                        activity.getString(label),
                        View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        views.get(0).performClick();
    }

    boolean rtl() {
        return language.equals("ar");
    }

    View find(View view, Class<?> type) {
        if (type.isInstance(view)) return view;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), type);
                if (result != null) return result;
            }
        return null;
    }
}

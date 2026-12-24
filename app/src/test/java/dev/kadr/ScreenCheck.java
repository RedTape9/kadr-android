package dev.kadr;

import static org.junit.Assert.*;

import android.app.*;
import android.graphics.*;
import android.text.Layout;
import android.view.*;
import android.widget.*;

import java.io.*;

/** Draws screens at a given size, keeps the picture and finds text that does not fit. */
final class ScreenCheck {
    private ScreenCheck() {}

    static View layout(Activity activity, int width, int height, String name) throws IOException {
        View view = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        return draw(view, name);
    }

    static View layout(AlertDialog dialog, int width, int height, String name)
            throws IOException {
        View view = dialog.getWindow().getDecorView();
        view.setLayoutDirection(
                dialog.getContext().getResources().getConfiguration().getLayoutDirection());
        view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
        return draw(view, name);
    }

    private static View draw(View view, String name) throws IOException {
        int width = view.getMeasuredWidth(), height = view.getMeasuredHeight();
        view.layout(0, 0, width, height);
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.drawColor(0xff101314);
        view.getViewTreeObserver().dispatchOnPreDraw();
        view.draw(canvas);
        File folder = new File("build/screens");
        folder.mkdirs();
        String language = view.getResources().getConfiguration().getLocales().get(0).getLanguage();
        try (FileOutputStream file =
                new FileOutputStream(new File(folder, name + "-" + language + ".png"))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, file));
        }
        check(view);
        return view;
    }

    private static void check(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) check(group.getChildAt(i));
        if (view.isClickable() && view.isFocusable() && view.getWidth() > 0)
            assertTouchable(view);
        if (view instanceof TextView text) checkText(text);
    }

    private static void assertTouchable(View view) {
        if (view.getRootView() == view || view instanceof EditText) return;
        String name = view.getClass().getSimpleName() + " " + view.getContentDescription();
        assertTrue(name + " is only " + view.getHeight() + " high", view.getHeight() >= 48);
    }

    private static void checkText(TextView text) {
        Layout lines = text.getLayout();
        if (lines == null || text.length() == 0 || text instanceof EditText) return;
        String label = "\"" + text.getText() + "\"";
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
}

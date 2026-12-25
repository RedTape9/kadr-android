package dev.kadr;

import static org.junit.Assert.*;

import android.graphics.*;
import android.view.*;
import android.widget.*;

import java.util.*;

/** What WCAG AA and Android ask of every screen: size and names of controls, contrast of text. */
final class AccessibilityCheck {
    private static final int SIZE = 48;

    private AccessibilityCheck() {}

    /**
     * @param picture of the whole view, one pixel per dp
     */
    static void check(View root, Bitmap picture) {
        List<String> problems = new ArrayList<>();
        visit(root, root, picture, problems);
        assertEquals("", String.join("\n", problems));
    }

    private static void visit(View root, View view, Bitmap picture, List<String> problems) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0) return;
        Rect area = new Rect(0, 0, view.getWidth(), view.getHeight());
        if (area.isEmpty()) return;
        boolean row =
                view.getParent() instanceof ListView list
                        && list.getOnItemClickListener() != null
                        && list.getPositionForView(view) >= 0
                        && list.getAdapter().isEnabled(list.getPositionForView(view));
        if (view != root && (view.isClickable() && view.isFocusable() || row))
            control(view, problems);
        if (view instanceof TextView text) contrast(root, text, picture, problems);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                visit(root, group.getChildAt(i), picture, problems);
    }

    private static void control(View view, List<String> problems) {
        String name = view.getClass().getSimpleName() + " \"" + name(view) + "\"";
        // Controls of the system inside other rows, such as the arrow of a Spinner, are left out.
        boolean own = !(view instanceof ListView || view instanceof ScrollView);
        if (own && (view.getWidth() < SIZE || view.getHeight() < SIZE))
            problems.add(name + " is only " + view.getWidth() + " × " + view.getHeight());
        if (own && name(view).isEmpty()) problems.add(name + " has no name: " + view);
    }

    static String name(View view) {
        if (view.getContentDescription() != null) return view.getContentDescription().toString();
        StringBuilder result = new StringBuilder();
        if (view instanceof TextView text) {
            result.append(text.getText());
            if (text.getHint() != null) result.append(text.getHint());
        }
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                if (group.getChildAt(i).getVisibility() == View.VISIBLE)
                    result.append(name(group.getChildAt(i)));
        return result.toString().trim();
    }

    private static void contrast(
            View root, TextView text, Bitmap picture, List<String> problems) {
        if (text.length() == 0 || !text.isEnabled()) return;
        Rect area = new Rect(0, 0, text.getWidth(), text.getHeight());
        for (View view = text; view != root; view = (View) view.getParent()) {
            View parent = (View) view.getParent();
            area.offset(view.getLeft() - parent.getScrollX(), view.getTop() - parent.getScrollY());
            // Rows of a list can be partly behind its edge.
            if (!area.intersect(0, 0, parent.getWidth(), parent.getHeight())) return;
        }
        if (area.right > picture.getWidth() || area.bottom > picture.getHeight()) return;
        if (area.width() < 4 || area.height() < 4) return;
        int back = background(picture, area), front = text.getCurrentTextColor();
        float size = text.getTextSize();
        double needed = size >= 24 ? 3 : 4.5;
        double found = contrast(front, back);
        if (found < needed)
            problems.add(
                    String.format(
                            Locale.ROOT,
                            "\"%s\" has a contrast of %.2f (%08x on %08x)",
                            text.getText(), found, front, back));
    }

    /** The commonest colour, because letters cover less than what is behind them. */
    private static int background(Bitmap picture, Rect area) {
        Map<Integer, Integer> count = new HashMap<>();
        for (int x = area.left; x < area.right; x += 2)
            for (int y = area.top; y < area.bottom; y++)
                count.merge(picture.getPixel(x, y), 1, Integer::sum);
        return Collections.max(count.entrySet(), Map.Entry.comparingByValue()).getKey();
    }

    /** As defined by WCAG 2; a translucent front is mixed with the back. */
    static double contrast(int front, int back) {
        double a = luminance(mix(front, back)), b = luminance(back);
        return (Math.max(a, b) + .05) / (Math.min(a, b) + .05);
    }

    static int mix(int front, int back) {
        float share = Color.alpha(front) / 255f;
        return Color.rgb(
                Math.round(Color.red(front) * share + Color.red(back) * (1 - share)),
                Math.round(Color.green(front) * share + Color.green(back) * (1 - share)),
                Math.round(Color.blue(front) * share + Color.blue(back) * (1 - share)));
    }

    private static double luminance(int color) {
        return .2126 * linear(Color.red(color))
                + .7152 * linear(Color.green(color))
                + .0722 * linear(Color.blue(color));
    }

    private static double linear(int channel) {
        double share = channel / 255.0;
        return share <= .04045 ? share / 12.92 : Math.pow((share + .055) / 1.055, 2.4);
    }
}

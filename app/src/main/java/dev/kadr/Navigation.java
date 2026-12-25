package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.content.res.Configuration;
import android.view.View;
import android.widget.*;

/** The bar between the main areas: below the content, or beside it where there is more width. */
final class Navigation {
    private static final int RAIL = 108, NARROW = 320, WIDE = 600;
    private static final int TEXT = 12, SMALLEST_TEXT = 9;

    private Navigation() {}

    static boolean beside(Screen screen) {
        Configuration config = screen.getResources().getConfiguration();
        return config.orientation == Configuration.ORIENTATION_LANDSCAPE
                || config.screenWidthDp >= WIDE;
    }

    /** Width left for the content, in dp. */
    static int contentWidth(Screen screen) {
        int width = screen.getResources().getConfiguration().screenWidthDp;
        return beside(screen) ? width - RAIL : width;
    }

    static View frame(Screen screen, Destination current, View content) {
        boolean beside = beside(screen);
        LinearLayout frame = screen.box(!beside);
        // Screen readers announce it when the screen opens.
        screen.setTitle(current.label);
        LinearLayout bar = screen.box(beside);
        int areas = Destination.values().length;
        // The same size on all phones, down to the narrowest.
        int width = beside ? RAIL : NARROW / areas;
        int size = textSize(screen, width - 4);
        for (Destination target : Destination.values()) {
            View item = item(screen, target, target == current, size, width);
            if (beside) bar.addView(item, MATCH_PARENT, WRAP_CONTENT);
            else screen.flex(bar, item);
        }
        LinearLayout.LayoutParams space =
                beside
                        ? new LinearLayout.LayoutParams(0, MATCH_PARENT, 1)
                        : new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1);
        frame.addView(content, space);
        if (beside) frame.addView(bar, 0, new LinearLayout.LayoutParams(screen.dp(RAIL), MATCH_PARENT));
        else frame.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        screen.safeArea(frame);
        return frame;
    }

    /** The same for all, so that the longest word of some languages fits on narrow phones. */
    private static int textSize(Screen screen, int width) {
        TextView probe = screen.text("", TEXT, Screen.MUTED);
        for (int size = TEXT; size > SMALLEST_TEXT; size--) {
            probe.setTextSize(size);
            boolean fits = true;
            for (Destination target : Destination.values())
                for (String word : screen.getString(target.label).split(" "))
                    fits &= probe.getPaint().measureText(word) <= screen.dp(width) - 1;
            if (fits) return size;
        }
        return SMALLEST_TEXT;
    }

    private static View item(
            Screen screen, Destination target, boolean active, int size, int width) {
        LinearLayout item = screen.box(true);
        screen.pad(item, 2, 6);
        item.setMinimumHeight(screen.dp(56));
        item.setBackground(screen.tile(Screen.INK, 14));
        int color = active ? Screen.MINT : Screen.MUTED;
        ImageView icon = new ImageView(screen);
        icon.setImageResource(target.icon);
        icon.setColorFilter(color);
        item.addView(icon, screen.dp(24), screen.dp(24));
        TextView label = screen.text(screen.getString(target.label), size, color);
        label.setPadding(0, screen.dp(4), 0, 0);
        screen.fit(label, screen.dp(width - 6));
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(label, MATCH_PARENT, WRAP_CONTENT);
        item.setContentDescription(screen.getString(target.label));
        item.setSelected(active);
        item.setFocusable(true);
        item.setOnClickListener(
                v -> {
                    if (!active) open(screen, target);
                });
        return item;
    }

    /** The library stays at the bottom, so that going back always leads there. */
    private static void open(Screen screen, Destination target) {
        screen.startActivity(
                new Intent(screen, target.screen)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        if (!(screen instanceof LibraryActivity)) screen.finish();
    }
}

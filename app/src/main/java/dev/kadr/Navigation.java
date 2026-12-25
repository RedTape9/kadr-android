package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;

/** The bar between the main areas: below the content, or beside it where there is more width. */
final class Navigation {
    private static final int TEXT = 12, SMALLEST_TEXT = 9;

    private Navigation() {}

    static boolean beside(Screen screen) {
        Configuration config = screen.getResources().getConfiguration();
        return config.orientation == Configuration.ORIENTATION_LANDSCAPE
                || config.screenWidthDp >= Panes.size(screen, R.integer.rail_from);
    }

    /** Width left for the content, in dp. */
    static int contentWidth(Screen screen) {
        int width = screen.getResources().getConfiguration().screenWidthDp;
        return beside(screen) ? width - Panes.size(screen, R.integer.rail_width) : width;
    }

    static View frame(Screen screen, Destination current, View content) {
        // Screen readers announce it when the screen opens.
        screen.setTitle(current.label);
        LinearLayout frame = beside(screen) ? beside(screen, current, content) : below(screen, current, content);
        screen.safeArea(frame);
        return frame;
    }

    private static LinearLayout beside(Screen screen, Destination current, View content) {
        int width = Panes.size(screen, R.integer.rail_width);
        LinearLayout bar = screen.box(true);
        int size = textSize(screen, width - 8);
        for (Destination target : Destination.values()) {
            Item item = new Item(screen, target, target == current);
            item.label(Math.max(size, SMALLEST_TEXT), width - 8);
            bar.addView(item.view, MATCH_PARENT, WRAP_CONTENT);
        }
        // Low screens with large letters have no room for all of them.
        Scroller rail = new Scroller(screen);
        rail.setFillViewport(true);
        rail.setVerticalScrollBarEnabled(false);
        rail.addView(bar);
        LinearLayout frame = screen.box(false);
        frame.addView(rail, screen.dp(width), MATCH_PARENT);
        frame.addView(content, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return frame;
    }

    private static LinearLayout below(Screen screen, Destination current, View content) {
        int areas = Destination.values().length;
        int width = screen.getResources().getConfiguration().screenWidthDp / areas;
        int size = textSize(screen, width - 4);
        LinearLayout bar = screen.box(false);
        for (Destination target : Destination.values()) {
            boolean active = target == current;
            Item item = new Item(screen, target, active);
            if (size > 0) {
                item.label(size, width - 4);
                screen.flex(bar, item.view);
            } else if (active) {
                // Very large letters: only the current area has room for its name.
                item.label(TEXT, width * areas - (areas - 1) * 52 - 4);
                screen.flex(bar, item.view);
            } else {
                item.view.setGravity(Gravity.CENTER);
                bar.addView(item.view, screen.dp(52), MATCH_PARENT);
            }
        }
        LinearLayout frame = screen.box(true);
        frame.addView(content, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        frame.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        return frame;
    }

    /** The same for all, so that the longest word fits; 0 if it could no longer be read. */
    private static int textSize(Screen screen, int width) {
        TextView probe = screen.text("", TEXT, 0);
        for (int size = TEXT; size >= SMALLEST_TEXT; size--) {
            probe.setTextSize(size);
            boolean fits = true;
            for (Destination target : Destination.values())
                for (String word : screen.getString(target.label).split(" "))
                    fits &= probe.getPaint().measureText(word) <= screen.dp(width) - 1;
            if (fits) return size;
        }
        return 0;
    }

    private static final class Item {
        final LinearLayout view;
        private final Screen screen;
        private final int color;
        private final String name;

        Item(Screen screen, Destination target, boolean active) {
            this.screen = screen;
            name = screen.getString(target.label);
            view = screen.box(true);
            // Signs stay in one line even if some names need two.
            view.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            screen.pad(view, 2, 8);
            view.setMinimumHeight(screen.dp(60));
            view.setBackground(screen.tile(screen.palette.background(), 12));
            color = active ? screen.palette.accent() : screen.palette.muted();
            ImageView icon = new ImageView(screen);
            icon.setImageResource(target.icon);
            icon.setColorFilter(color);
            view.addView(icon, screen.dp(24), screen.dp(24));
            view.setContentDescription(name);
            view.setTooltipText(name);
            view.setSelected(active);
            view.setFocusable(true);
            view.setOnClickListener(
                    v -> {
                        if (!active) open(screen, target);
                    });
        }

        void label(int size, int width) {
            TextView label = screen.text(name, size, color);
            label.setPadding(0, screen.dp(4), 0, 0);
            screen.fit(label, screen.dp(width) - 1);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.addView(label, MATCH_PARENT, WRAP_CONTENT);
        }
    }

    /** The library stays at the bottom, so that going back always leads there. */
    static void open(Screen screen, Destination target) {
        screen.startActivity(
                new Intent(screen, target.screen)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        if (!(screen instanceof LibraryActivity)) screen.finish();
    }
}

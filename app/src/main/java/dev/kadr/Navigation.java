package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;

import java.util.*;

/** The bar between the main areas: below the content, or beside it where there is more width. */
final class Navigation {
    private static final int TEXT = 12, SMALLEST_TEXT = 9;
    /** Width of an area that only shows its sign, in dp. */
    private static final int SIGN = 52;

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
        LinearLayout frame = screen.box(true);
        frame.addView(content, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        frame.addView(new Bar(screen, current), MATCH_PARENT, WRAP_CONTENT);
        return frame;
    }

    /** Looks for the largest letters that fit whenever its width changes. */
    @SuppressLint("ViewConstructor")
    private static final class Bar extends LinearLayout {
        private final Screen screen;
        private final List<Item> items = new ArrayList<>();
        private int known;

        Bar(Screen screen, Destination current) {
            super(screen);
            this.screen = screen;
            for (Destination target : Destination.values()) {
                Item item = new Item(screen, target, target == current);
                items.add(item);
                addView(item.view, new LayoutParams(0, MATCH_PARENT, 1));
            }
        }

        @Override
        protected void onMeasure(int width, int height) {
            int room = Math.round(
                            MeasureSpec.getSize(width)
                                    / getResources().getDisplayMetrics().density);
            if (room != known) arrange(room);
            known = room;
            super.onMeasure(width, height);
        }

        private void arrange(int room) {
            int each = room / items.size();
            int size = textSize(screen, each - 4);
            for (Item item : items) {
                // Very large letters: only the current area has room for its name.
                boolean named = size > 0 || item.view.isSelected();
                LayoutParams place = (LayoutParams) item.view.getLayoutParams();
                place.weight = named ? 1 : 0;
                place.width = named ? 0 : screen.dp(SIGN);
                item.view.setGravity(
                        named ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.CENTER);
                int own = size > 0 ? each - 4 : room - (items.size() - 1) * SIGN - 4;
                item.label(!named ? 0 : size > 0 ? size : TEXT, own);
            }
        }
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
        private final TextView label;

        Item(Screen screen, Destination target, boolean active) {
            this.screen = screen;
            String name = screen.getString(target.label);
            view = screen.box(true);
            // Signs stay in one line even if some names need two.
            view.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            screen.pad(view, 2, 8);
            view.setMinimumHeight(screen.dp(60));
            view.setBackground(screen.tile(screen.palette.background(), 12));
            int color = active ? screen.palette.accent() : screen.palette.muted();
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
            label = screen.text(name, TEXT, color);
            label.setPadding(0, screen.dp(4), 0, 0);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.addView(label, MATCH_PARENT, WRAP_CONTENT);
        }

        /**
         * @param size 0 for none
         */
        void label(int size, int width) {
            label.setVisibility(size > 0 ? View.VISIBLE : View.GONE);
            if (size == 0) return;
            label.setTextSize(size);
            screen.fit(label, screen.dp(width) - 1);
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

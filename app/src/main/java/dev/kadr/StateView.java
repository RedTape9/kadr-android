package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.graphics.*;
import android.view.*;
import android.widget.*;

/** What a screen shows instead of its content: it is loading, empty, or something went wrong. */
final class StateView extends FrameLayout {
    private static final int WIDTH = 420;
    private final Screen screen;
    private final Scroller scroll;
    private final LinearLayout column;
    private final ImageView sign;
    private final TextView title, hint;
    private final TextView button, other;
    private final Skeleton skeleton;

    StateView(Screen screen) {
        super(screen);
        this.screen = screen;
        skeleton = new Skeleton(screen);
        addView(skeleton, MATCH_PARENT, MATCH_PARENT);
        column = screen.box(true);
        screen.pad(column, 24, 24);
        sign = new ImageView(screen);
        sign.setBackground(screen.tile(screen.palette.surface(), 16));
        sign.setScaleType(ImageView.ScaleType.FIT_CENTER);
        screen.pad(sign, 18, 18);
        sign.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(sign, screen.dp(72), screen.dp(72));
        title = screen.heading("", 20);
        Spoken.heading(title);
        title.setPadding(0, screen.dp(18), 0, 0);
        title.setMaxWidth(screen.dp(WIDTH));
        column.addView(title);
        hint = screen.text("", 15, screen.palette.muted());
        hint.setLineSpacing(screen.dp(4), 1);
        hint.setPadding(0, screen.dp(10), 0, 0);
        hint.setMaxWidth(screen.dp(WIDTH));
        column.addView(hint);
        button = screen.button("");
        button.setTextColor(screen.palette.onAccent());
        button.setBackground(screen.tile(screen.palette.accent(), 12));
        screen.pad(button, 24, 8);
        LinearLayout.LayoutParams place =
                new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        place.topMargin = screen.dp(22);
        column.addView(button, place);
        other = screen.button("");
        screen.pad(other, 24, 8);
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(place);
        below.topMargin = screen.dp(10);
        column.addView(other, below);
        scroll = new Scroller(screen);
        scroll.setFillViewport(true);
        scroll.addView(column);
        addView(scroll, MATCH_PARENT, MATCH_PARENT);
        hide();
    }

    void hide() {
        setVisibility(GONE);
    }

    /** Outlines of what is about to come. */
    void loading() {
        setVisibility(VISIBLE);
        skeleton.setVisibility(VISIBLE);
        scroll.setVisibility(GONE);
    }

    /**
     * @param titleText 0 if the hint says it all
     */
    void show(int icon, int titleText, int hintText) {
        show(icon, titleText, screen.getString(hintText), 0, null);
    }

    void show(int icon, int titleText, int hintText, int label, Runnable action) {
        show(icon, titleText, screen.getString(hintText), label, action);
    }

    /**
     * @param label what the action is called, or 0 if there is none
     */
    void show(int icon, int titleText, CharSequence hintText, int label, Runnable action) {
        show(icon, titleText, hintText, label, action, screen.palette.muted());
    }

    /** Something went wrong. */
    void failed(int titleText, CharSequence reason, int label, Runnable action) {
        show(R.drawable.ic_warning, titleText, reason, label, action, screen.palette.error());
    }

    private void show(
            int icon, int titleText, CharSequence hintText, int label, Runnable action, int color) {
        setVisibility(VISIBLE);
        skeleton.setVisibility(GONE);
        scroll.setVisibility(VISIBLE);
        sign.setImageResource(icon);
        sign.setColorFilter(color);
        title.setVisibility(titleText == 0 ? GONE : VISIBLE);
        if (titleText != 0) title.setText(titleText);
        hint.setText(hintText);
        other.setVisibility(GONE);
        button.setVisibility(action == null ? GONE : VISIBLE);
        if (action == null) return;
        button.setText(label);
        button.setOnClickListener(v -> action.run());
    }

    /** Offers a second way out of what is shown. */
    void also(int label, Runnable action) {
        other.setVisibility(VISIBLE);
        other.setText(label);
        other.setOnClickListener(v -> action.run());
    }

    boolean shown() {
        return getVisibility() == VISIBLE;
    }

    /** Lines like those of a list, without moving. */
    private static final class Skeleton extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Screen screen;

        Skeleton(Screen screen) {
            super(screen);
            this.screen = screen;
            paint.setColor(screen.palette.surface());
            setContentDescription(screen.getString(R.string.state_loading));
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int row = screen.dp(76), edge = screen.dp(16);
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL)
                canvas.scale(-1, 1, getWidth() / 2f, 0);
            for (int y = 0, i = 0; y < getHeight(); y += row, i++) {
                // Fades out, because nobody knows how much will come.
                paint.setAlpha(Math.max(0, 255 - i * 48));
                bar(canvas, edge, y + screen.dp(8), screen.dp(92), screen.dp(60), 10);
                int text = edge + screen.dp(106), room = getWidth() - text - edge;
                bar(canvas, text, y + screen.dp(20), room * (i % 2 == 0 ? 3 : 4) / 5, screen.dp(12), 6);
                bar(canvas, text, y + screen.dp(42), room / 3, screen.dp(10), 5);
            }
        }

        private void bar(Canvas canvas, int x, int y, int width, int height, int radius) {
            canvas.drawRoundRect(
                    x, y, x + width, y + height, screen.dp(radius), screen.dp(radius), paint);
        }
    }
}

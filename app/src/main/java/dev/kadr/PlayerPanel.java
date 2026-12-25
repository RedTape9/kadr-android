package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.view.*;
import android.widget.*;

import java.util.function.*;

/**
 * Settings on top of the running video: at the bottom of an upright screen, at the side of a wide
 * one. Touches beside it still reach the video.
 */
@SuppressLint("ViewConstructor")
final class PlayerPanel extends FrameLayout {
    static final int COLOR = 0xe6202527;
    private final PlayerActivity screen;
    private final LinearLayout card, rows;
    private final ScrollView scroll;
    private final TextView title;
    private Consumer<PlayerPanel> content;

    PlayerPanel(PlayerActivity screen) {
        super(screen);
        this.screen = screen;
        card = screen.box(true);
        card.setBackground(screen.tile(COLOR, 18));
        // Touches between the rows must not reach the video.
        card.setClickable(true);
        card.setFocusable(false);
        LinearLayout header = screen.box(false);
        header.setPaddingRelative(screen.dp(16), screen.dp(4), screen.dp(4), 0);
        title = screen.heading("", 17);
        screen.single(title);
        title.setSingleLine(false);
        title.setMaxLines(4);
        screen.flex(header, title);
        header.addView(screen.icon(R.drawable.ic_close, R.string.close, this::close));
        card.addView(header, MATCH_PARENT, WRAP_CONTENT);
        rows = screen.box(true);
        rows.setGravity(Gravity.TOP);
        screen.pad(rows, 8, 4);
        scroll = new Scroller(screen);
        scroll.addView(rows);
        card.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        addView(card);
        setVisibility(GONE);
        screen.safeArea(this);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        LayoutParams place = (LayoutParams) card.getLayoutParams();
        if (width > height) {
            int half = Math.max(screen.dp(320), Math.min(screen.dp(420), width / 2));
            place.width = Math.min(width, half);
            place.height = MATCH_PARENT;
            place.gravity = Gravity.END;
        } else {
            place.width = MATCH_PARENT;
            card.measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            place.height = Math.min(card.getMeasuredHeight(), height * 11 / 20);
            place.gravity = Gravity.BOTTOM;
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    boolean open() {
        return getVisibility() == VISIBLE;
    }

    /**
     * @param content adds the rows; called again by {@link #refresh}
     */
    void show(String name, Consumer<PlayerPanel> content) {
        this.content = content;
        title.setText(name);
        Spoken.pane(this, name);
        rows.removeAllViews();
        content.accept(this);
        scroll.scrollTo(0, 0);
        setVisibility(VISIBLE);
        screen.panelChanged();
        if (isInTouchMode()) return;
        boolean found = rows.getChildCount() > 0 && rows.getChildAt(0).requestFocus();
        if (!found) requestFocus();
    }

    void refresh() {
        if (!open()) return;
        int focused = rows.indexOfChild(rows.getFocusedChild());
        rows.removeAllViews();
        content.accept(this);
        View next = rows.getChildAt(focused);
        if (next != null) next.requestFocus();
    }

    /** Refreshes only if the panel of this name is still open. */
    void refresh(String name) {
        if (name.contentEquals(title.getText())) refresh();
    }

    void close() {
        if (!open()) return;
        setVisibility(GONE);
        rows.removeAllViews();
        content = null;
        screen.panelChanged();
    }

    /**
     * @param text describes a value
     * @param change gets every value the finger passes
     */
    SeekBar slider(
            String label,
            int min,
            int max,
            int step,
            int value,
            IntFunction<String> text,
            IntConsumer change) {
        return slider(label, min, max, step, value, text, change, () -> {});
    }

    /**
     * @param done runs when the finger leaves the slider or a key has moved it
     */
    SeekBar slider(
            String label,
            int min,
            int max,
            int step,
            int value,
            IntFunction<String> text,
            IntConsumer change,
            Runnable done) {
        LinearLayout row = screen.box(true);
        LinearLayout line = screen.box(false);
        screen.pad(line, 10, 0);
        line.setMinimumHeight(screen.dp(24));
        TextView name = label(label);
        screen.flex(line, name);
        TextView number = screen.text(text.apply(value), 14, screen.palette.accent());
        line.addView(number);
        row.addView(line, MATCH_PARENT, WRAP_CONTENT);
        SeekBar bar = new SeekBar(screen);
        Spoken.value(bar, label, () -> text.apply(min + bar.getProgress() * step));
        bar.setMax((max - min) / step);
        bar.setProgress((value - min) / step);
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    private boolean touched;

                    public void onStartTrackingTouch(SeekBar s) {
                        touched = true;
                    }

                    public void onProgressChanged(SeekBar s, int progress, boolean user) {
                        if (!user) return;
                        int now = min + progress * step;
                        number.setText(text.apply(now));
                        change.accept(now);
                        if (!touched) done.run();
                    }

                    public void onStopTrackingTouch(SeekBar s) {
                        touched = false;
                        done.run();
                    }
                });
        row.addView(bar, MATCH_PARENT, screen.dp(48));
        rows.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return bar;
    }

    /**
     * @param summary may be null
     */
    void toggle(String label, String summary, boolean value, Consumer<Boolean> change) {
        LinearLayout row = row(label, summary);
        Switch mark = new Switch(screen);
        mark.setChecked(value);
        mark.setClickable(false);
        mark.setFocusable(false);
        row.addView(mark);
        Spoken.toggle(row, mark);
        row.setOnClickListener(
                v -> {
                    mark.toggle();
                    change.accept(mark.isChecked());
                });
    }

    /** Returns the view of the value, which may be empty. */
    TextView action(String label, String value, Runnable action) {
        LinearLayout row = row(label, null);
        TextView current = screen.text(value, 14, screen.palette.accent());
        row.addView(current);
        row.setOnClickListener(v -> action.run());
        return current;
    }

    /**
     * Shows a value that cannot be changed.
     *
     * @param label may be null
     */
    void info(String label, String value) {
        LinearLayout row = screen.box(true);
        screen.pad(row, 10, 6);
        if (label != null) {
            TextView name = screen.text(label, 12, screen.palette.muted());
            name.setGravity(Gravity.START);
            name.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
            row.addView(name, MATCH_PARENT, WRAP_CONTENT);
        }
        row.addView(label(value), MATCH_PARENT, WRAP_CONTENT);
        rows.addView(row, MATCH_PARENT, WRAP_CONTENT);
    }

    void note(String text) {
        TextView note = screen.text(text, 13, screen.palette.muted());
        note.setGravity(Gravity.START);
        note.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        screen.pad(note, 10, 8);
        rows.addView(note, MATCH_PARENT, WRAP_CONTENT);
    }

    private LinearLayout row(String label, String summary) {
        LinearLayout row = screen.box(false);
        row.setBackground(screen.tile(0x01000000, 12));
        row.setMinimumHeight(screen.dp(48));
        row.setFocusable(true);
        screen.pad(row, 10, 6);
        LinearLayout texts = screen.box(true);
        texts.addView(label(label), MATCH_PARENT, WRAP_CONTENT);
        if (summary != null) {
            TextView more = screen.text(summary, 12, screen.palette.muted());
            more.setGravity(Gravity.START);
            more.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
            more.setPadding(0, screen.dp(3), 0, 0);
            texts.addView(more, MATCH_PARENT, WRAP_CONTENT);
        }
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        wide.setMarginEnd(screen.dp(10));
        row.addView(texts, wide);
        rows.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return row;
    }

    private TextView label(String text) {
        TextView label = screen.heading(text, 15);
        label.setGravity(Gravity.START);
        label.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        return label;
    }
}

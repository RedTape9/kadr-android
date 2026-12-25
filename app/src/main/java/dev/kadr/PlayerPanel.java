package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.view.*;
import android.widget.*;

import java.util.*;
import java.util.function.*;

/**
 * Menus and settings on top of the running video: at the bottom of an upright screen, at the side
 * of a wide one. Touches beside it still reach the video. Pages opened from a page lead back to it.
 */
@SuppressLint("ViewConstructor")
final class PlayerPanel extends FrameLayout {
    static final int COLOR = 0xe6202527;
    private final PlayerActivity screen;
    private final LinearLayout card, rows;
    private final ScrollView scroll;
    private final TextView title;
    private final ImageButton back;
    private final Deque<Page> below = new ArrayDeque<>();
    private Page page;
    private View body;

    /** Marks the chosen row of a menu in front of its name. */
    static final String CHOSEN = "✓  ";

    /** One row of a menu; the name also says what is chosen, see {@link #CHOSEN}. */
    record Choice(String label, Runnable action) {}

    /**
     * @param menu goes away as soon as something was chosen
     * @param body fills the panel instead of rows, or null
     */
    private static final class Page {
        final String name;
        final boolean menu;
        final View body;
        final Consumer<PlayerPanel> content;
        int focused;

        Page(String name, boolean menu, View body, Consumer<PlayerPanel> content) {
            this.name = name;
            this.menu = menu;
            this.body = body;
            this.content = content;
        }
    }

    PlayerPanel(PlayerActivity screen) {
        super(screen);
        this.screen = screen;
        card = screen.box(true);
        card.setBackground(screen.tile(COLOR, 16));
        // Touches between the rows must not reach the video.
        card.setClickable(true);
        card.setFocusable(false);
        LinearLayout header = screen.box(false);
        header.setPaddingRelative(screen.dp(4), screen.dp(4), screen.dp(4), 0);
        back = screen.icon(R.drawable.ic_back, R.string.back, this::back);
        header.addView(back);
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
            int most = height * 11 / 20;
            place.height =
                    page != null && page.body != null
                            ? most
                            : Math.min(card.getMeasuredHeight(), most);
            place.gravity = Gravity.BOTTOM;
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        screen.lift(card.getWidth() == getWidth() ? card.getHeight() : 0);
    }

    boolean open() {
        return getVisibility() == VISIBLE;
    }

    /**
     * @param content adds the rows; called again by {@link #refresh}
     */
    void show(String name, Consumer<PlayerPanel> content) {
        open(new Page(name, false, null, content));
    }

    /** Fills the panel with a view that scrolls by itself. */
    void show(String name, View body) {
        open(new Page(name, false, body, panel -> {}));
    }

    /** Rows of which one is to be chosen. */
    void choose(String name, List<Choice> choices) {
        open(new Page(name, true, null, panel -> choices.forEach(this::choice)));
    }

    private void open(Page next) {
        if (page != null && !page.name.equals(next.name)) {
            page.focused = focused();
            below.push(page);
            // A page that is opened again from further up does not lead to itself.
            while (below.stream().anyMatch(known -> known.name.equals(next.name))) below.pop();
        }
        show(next);
    }

    private void show(Page next) {
        boolean fresh = page == null;
        page = next;
        title.setText(next.name);
        Spoken.pane(this, next.name);
        back.setVisibility(below.isEmpty() ? GONE : VISIBLE);
        title.setPaddingRelative(screen.dp(below.isEmpty() ? 14 : 4), 0, 0, 0);
        if (body != null) card.removeView(body);
        body = next.body;
        scroll.setVisibility(body == null ? VISIBLE : GONE);
        if (body != null)
            card.addView(body, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        rows.removeAllViews();
        next.content.accept(this);
        scroll.scrollTo(0, 0);
        setVisibility(VISIBLE);
        if (fresh) screen.panelChanged();
        else screen.hideLater();
        if (isInTouchMode()) return;
        View row = rows.getChildAt(next.focused);
        if (row != null && row.requestFocus()) return;
        if (body == null || !body.requestFocus()) requestFocus();
    }

    private int focused() {
        return Math.max(0, rows.indexOfChild(rows.getFocusedChild()));
    }

    /** Leads to the page this one was opened from, or closes the panel. */
    void back() {
        if (below.isEmpty()) {
            close();
            return;
        }
        boolean left = !page.menu;
        show(below.pop());
        if (left) screen.pageLeft();
    }

    /** A row that closes the page once it was chosen. */
    void choice(Choice choice) {
        boolean chosen = choice.label().startsWith(CHOSEN);
        String label = chosen ? choice.label().substring(CHOSEN.length()) : choice.label();
        LinearLayout row = row(label, null);
        // What the row stands for, whatever it looks like.
        row.setTag(choice);
        if (chosen) {
            ImageView mark = new ImageView(screen);
            mark.setImageResource(R.drawable.ic_check);
            mark.setColorFilter(screen.palette.accent());
            row.addView(mark, screen.dp(24), screen.dp(24));
            page.focused = rows.getChildCount() - 1;
        }
        Spoken.current(row, chosen);
        row.setOnClickListener(v -> pick(choice));
    }

    private void pick(Choice choice) {
        if (!screen.ready()) return;
        Page asked = page;
        choice.action().run();
        if (page != asked) return;
        // Settings that asked for the choice show it, menus have done their work.
        while (!below.isEmpty() && below.peek().menu) below.pop();
        back();
    }

    void refresh() {
        if (!open()) return;
        int focused = rows.indexOfChild(rows.getFocusedChild());
        rows.removeAllViews();
        page.content.accept(this);
        View next = rows.getChildAt(focused);
        if (next != null) next.requestFocus();
    }

    /** Refreshes only if the panel of this name is still open. */
    void refresh(String name) {
        if (name.contentEquals(title.getText())) refresh();
    }

    /** Gives a page with a view of its own another name. */
    void rename(String name) {
        title.setText(name);
    }

    void close() {
        if (!open()) return;
        setVisibility(GONE);
        screen.lift(0);
        rows.removeAllViews();
        below.clear();
        page = null;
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

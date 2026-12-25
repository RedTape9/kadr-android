package dev.kadr;

import android.graphics.*;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.*;
import android.widget.OverScroller;

import dev.kadr.iptv.*;

import java.time.ZoneId;
import java.util.*;

/**
 * Channels by time. A single view draws the visible part only, so the number of channels and days
 * does not matter. Time runs in the direction of reading.
 */
@SuppressWarnings("ViewConstructor")
final class GuideGrid extends View {
    interface Listener {
        void open(int row, IptvEntry channel, Slot slot);

        void channel(IptvEntry channel);

        /** Another programme has the focus, or another time is visible. */
        void moved();
    }

    /** Additions to the programmes that can change at any time. */
    interface Marks {
        boolean replayable(IptvEntry channel, Programme programme);

        boolean reminded(IptvEntry channel, Programme programme);

        /** Whether it is going to be recorded. */
        boolean recorded(IptvEntry channel, Programme programme);
    }

    /**
     * A field on the screen.
     *
     * @param slot null for the channel itself
     */
    record Cell(int row, IptvEntry channel, Slot slot, Rect area) {
        boolean known() {
            return slot != null && !slot.empty();
        }
    }

    private static final long MINUTE = 60_000;
    private static final long HOUR = 60 * MINUTE;
    private final int over, running;
    private final Screen screen;
    private final GuideData data;
    private final Listener listener;
    private final Marks marks;
    private final TimeScale scale;
    private final long until;
    private final int column, axis, gap;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF place = new RectF();
    private final Rect cut = new Rect();
    private final OverScroller scroller;
    private final GestureDetector gestures;
    private final GuideNodes nodes;
    private final List<Cell> cells = new ArrayList<>();
    private float left, top;
    private int row;
    private long time;

    /**
     * @param from start of the first day
     * @param until end of the last day
     */
    GuideGrid(
            Screen screen, GuideData data, Listener listener, Marks marks, long from, long until) {
        super(screen);
        this.screen = screen;
        this.data = data;
        this.listener = listener;
        this.marks = marks;
        this.until = until;
        Palette colors = screen.palette;
        over = Palette.mix(colors.surface(), colors.background(), .5f);
        running = Palette.mix(colors.accent(), colors.surface(), .13f);
        boolean wide = screen.getResources().getConfiguration().screenWidthDp >= 600;
        float font = Math.min(1.4f, screen.getResources().getConfiguration().fontScale);
        column = screen.dp(wide ? 150 : 88);
        axis = screen.dp(Math.round(30 * font));
        gap = Math.max(1, screen.dp(1));
        scale = new TimeScale(from, screen.dp(wide ? 260 : 210), screen.dp(Math.round(56 * font)));
        title.setTextSize(screen.dp(14) * font);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        small.setTextSize(screen.dp(12) * font);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(screen.dp(2));
        frame.setColor(screen.palette.accent());
        scroller = new OverScroller(screen);
        gestures = new GestureDetector(screen, new Touch());
        nodes = new GuideNodes(this);
        setFocusable(true);
        // The usual highlight would cover the whole guide.
        // The programmes show the focus themselves.
        FocusRing.none(this);
        setContentDescription(screen.getString(R.string.guide_title));
        time = System.currentTimeMillis();
    }

    private boolean mirrored() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    private int direction() {
        return mirrored() ? -1 : 1;
    }

    private float width() {
        return Math.max(1, getWidth() - column);
    }

    long visibleFrom() {
        return scale.time(left);
    }

    private long visibleUntil() {
        return scale.time(left + width());
    }

    /** Shows a moment near the start of the visible part and puts the focus there. */
    void goTo(long moment) {
        time = Math.max(scale.from(), Math.min(until - 1, moment));
        scroll(scale.x(time) - width() / 5, top);
    }

    void goToRow(int wanted) {
        row = Math.max(0, wanted);
        scroll(left, scale.y(Math.max(0, row - 1)));
    }

    int row() {
        return row;
    }

    /** What has the focus, or null while it is being read. */
    Cell focused() {
        IptvEntry channel = data.channel(row);
        List<Slot> slots = channel == null ? null : data.slots(row, time, time + 1);
        if (slots == null) return null;
        return new Cell(row, channel, slots.get(Timeline.at(slots, time)), null);
    }

    private void scroll(float x, float y) {
        float widest = Math.max(0, scale.x(until) - width());
        float highest = Math.max(0, scale.y(data.size()) - (getHeight() - axis));
        left = Math.max(0, Math.min(widest, x));
        // Until the size is known, the wish is kept.
        top = getHeight() == 0 || data.size() == 0 ? y : Math.max(0, Math.min(highest, y));
        nodes.changed();
        invalidate();
        listener.moved();
    }

    /**
     * @param hours in the direction of time
     */
    void turn(int hours, int pages) {
        scroll(left + hours * scale.hourWidth(), top + pages * rows() * scale.rowHeight());
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (oldWidth == 0) goTo(time);
        else scroll(left, top);
    }

    /** The data has changed. */
    void update() {
        if (data.size() > 0) row = Math.min(row, data.size() - 1);
        scroll(left, top);
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) scroll(scroller.getCurrX(), scroller.getCurrY());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        cells();
        long now = System.currentTimeMillis();
        canvas.save();
        canvas.clipRect(mirror(column, axis, getWidth(), getHeight()));
        for (Cell cell : cells) if (cell.slot() != null) draw(canvas, cell, now);
        float line = column + scale.x(now) - left;
        fill.setColor(screen.palette.accent());
        canvas.drawRect(mirror(line - gap, axis, line + gap, getHeight()), fill);
        canvas.restore();
        canvas.save();
        canvas.clipRect(0, axis, getWidth(), getHeight());
        for (Cell cell : cells) if (cell.slot() == null) drawChannel(canvas, cell);
        canvas.restore();
        drawAxis(canvas, now);
    }

    /** What is visible now. Each channel comes before its programmes. */
    List<Cell> cells() {
        cells.clear();
        int last = Math.min(data.size() - 1, scale.row(top + getHeight() - axis));
        for (int index = scale.row(top); index <= last; index++) {
            IptvEntry channel = data.channel(index);
            if (channel == null) continue;
            int upper = axis + scale.y(index) - Math.round(top);
            int lower = upper + scale.rowHeight();
            cells.add(new Cell(index, channel, null, area(0, upper, column, lower)));
            List<Slot> slots = data.slots(index, visibleFrom(), visibleUntil());
            if (slots == null) continue;
            for (Slot slot : slots) {
                float start = column + scale.x(slot.start()) - left;
                float stop = column + scale.x(slot.stop()) - left;
                if (stop <= column || start >= getWidth()) continue;
                cells.add(new Cell(index, channel, slot, area(start, upper, stop, lower)));
            }
        }
        return cells;
    }

    /** The part of a cell that is not covered by the channels or the times. */
    boolean uncover(Cell cell, Rect bounds) {
        bounds.set(cell.area());
        Rect space = cell.slot() == null ? area(0, axis, column, getHeight())
                : area(column, axis, getWidth(), getHeight());
        return bounds.intersect(space);
    }

    private Rect area(float start, float upper, float stop, float lower) {
        Rect result = new Rect();
        mirror(start, upper, stop, lower).round(result);
        return result;
    }

    /** Places are counted from the side where reading starts. */
    private RectF mirror(float start, float upper, float stop, float lower) {
        if (mirrored()) place.set(getWidth() - stop, upper, getWidth() - start, lower);
        else place.set(start, upper, stop, lower);
        return place;
    }

    private void draw(Canvas canvas, Cell cell, long now) {
        Slot slot = cell.slot();
        boolean past = slot.stop() <= now;
        boolean on = slot.start() <= now && !past;
        place.set(cell.area());
        place.inset(gap, gap);
        fill.setColor(slot.empty() || past ? over : on ? running : screen.palette.surface());
        canvas.drawRoundRect(place, screen.dp(6), screen.dp(6), fill);
        boolean focus = cell.row() == row && slot.start() <= time && time < slot.stop();
        if (focus && isFocused()) {
            place.inset(gap, gap);
            canvas.drawRoundRect(place, screen.dp(6), screen.dp(6), frame);
        }
        // Text stays readable while its programme has started outside of the screen.
        if (!uncover(cell, cut)) return;
        cut.inset(screen.dp(8), screen.dp(7));
        if (cut.width() < screen.dp(14)) return;
        title.setColor(slot.empty() || past ? screen.palette.muted() : screen.palette.text());
        small.setColor(screen.palette.muted());
        float upper = cell.area().top + screen.dp(8) - title.ascent();
        if (slot.empty()) {
            text(canvas, screen.getString(R.string.iptv_no_programme), small, cut, upper);
            return;
        }
        Programme programme = slot.programme();
        text(canvas, programme.title(), title, cut, upper);
        String signs =
                (marks.recorded(cell.channel(), programme) ? "◉ " : "")
                        + (marks.reminded(cell.channel(), programme) ? "● " : "")
                        + (marks.replayable(cell.channel(), programme) ? "↺ " : "");
        String line = signs + Texts.clock(screen, programme.start());
        text(canvas, line, small, cut, cell.area().bottom - screen.dp(9) - small.descent());
    }

    private void text(Canvas canvas, String text, TextPaint paint, Rect space, float base) {
        CharSequence shown =
                TextUtils.ellipsize(text, paint, space.width(), TextUtils.TruncateAt.END);
        paint.setTextAlign(mirrored() ? Paint.Align.RIGHT : Paint.Align.LEFT);
        canvas.drawText(shown.toString(), mirrored() ? space.right : space.left, base, paint);
    }

    private void drawChannel(Canvas canvas, Cell cell) {
        fill.setColor(screen.palette.background());
        canvas.drawRect(cell.area(), fill);
        IptvEntry channel = cell.channel();
        Bitmap logo = screen.app().logos.get(channel.logo(), this::invalidate);
        cut.set(cell.area());
        cut.inset(screen.dp(6), screen.dp(6));
        TextPaint paint = logo == null ? title : small;
        paint.setColor(cell.row() == row && isFocused() ? screen.palette.accent() : screen.palette.text());
        if (logo == null) {
            text(
                    canvas,
                    channel.name(),
                    paint,
                    cut,
                    cut.exactCenterY() - (paint.ascent() + paint.descent()) / 2);
            return;
        }
        text(canvas, channel.name(), paint, cut, cut.bottom - paint.descent());
        cut.bottom -= Math.round(paint.getTextSize() * 1.4f);
        float size =
                Math.min(
                        cut.width() / (float) logo.getWidth(),
                        cut.height() / (float) logo.getHeight());
        float width = logo.getWidth() * size;
        float start = mirrored() ? cut.right - width : cut.left;
        place.set(start, cut.top, start + width, cut.top + logo.getHeight() * size);
        fill.setColor(screen.palette.text());
        canvas.drawBitmap(logo, null, place, fill);
    }

    private void drawAxis(Canvas canvas, long now) {
        fill.setColor(screen.palette.background());
        canvas.drawRect(0, 0, getWidth(), axis, fill);
        small.setColor(screen.palette.muted());
        float base = (axis - small.ascent() - small.descent()) / 2;
        canvas.save();
        canvas.clipRect(mirror(column, 0, getWidth(), axis));
        // From midnight on, so that the times are also round where a zone is half an hour off.
        for (long tick = Timeline.day(visibleFrom(), 0, ZoneId.systemDefault());
                tick < visibleUntil();
                tick += HOUR / 2) {
            if (tick < visibleFrom() - HOUR / 2) continue;
            float x = column + scale.x(tick) - left + screen.dp(8);
            Rect space = area(x, 0, x + scale.hourWidth() / 2, axis);
            text(canvas, Texts.clock(screen, tick), small, space, base);
        }
        canvas.restore();
        Rect corner = area(screen.dp(6), 0, column, axis);
        text(canvas, GuideTexts.day(screen, visibleFrom() + HOUR / 2, now), small, corner, base);
    }

    private final class Touch extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent event) {
            scroller.forceFinished(true);
            return true;
        }

        @Override
        public boolean onScroll(MotionEvent first, MotionEvent now, float x, float y) {
            getParent().requestDisallowInterceptTouchEvent(true);
            boolean sideways = Math.abs(x) > Math.abs(y);
            scroll(left + (sideways ? direction() * x : 0), top + (sideways ? 0 : y));
            return true;
        }

        @Override
        public boolean onFling(MotionEvent first, MotionEvent now, float x, float y) {
            boolean sideways = Math.abs(x) > Math.abs(y);
            scroller.fling(
                    Math.round(left),
                    Math.round(top),
                    sideways ? Math.round(-x * direction()) : 0,
                    sideways ? 0 : Math.round(-y),
                    0,
                    Math.round(scale.x(until)),
                    0,
                    scale.y(data.size()));
            invalidate();
            return true;
        }

        @Override
        public boolean onSingleTapUp(MotionEvent event) {
            Cell cell = cell(event.getX(), event.getY());
            if (cell == null) return false;
            playSoundEffect(SoundEffectConstants.CLICK);
            open(cell);
            return true;
        }
    }

    void open(Cell cell) {
        row = cell.row();
        invalidate();
        if (cell.slot() == null) {
            listener.channel(cell.channel());
            return;
        }
        time = Math.max(cell.slot().start(), Math.min(cell.slot().stop() - 1, visibleFrom()));
        listener.open(cell.row(), cell.channel(), cell.slot());
    }

    /** The cell at a place on the screen, or null. */
    Cell cell(float x, float y) {
        if (y < axis) return null;
        // Channels come before their programmes, which reach below them.
        for (Cell cell : cells) if (cell.area().contains((int) x, (int) y)) return cell;
        return null;
    }

    @Override
    @SuppressWarnings("ClickableViewAccessibility") // The virtual views of the cells are clicked.
    public boolean onTouchEvent(MotionEvent event) {
        return gestures.onTouchEvent(event) || super.onTouchEvent(event);
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        boolean forward = key == KeyEvent.KEYCODE_DPAD_RIGHT != mirrored();
        return switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (forward) later();
                else earlier();
                yield true;
            }
            case KeyEvent.KEYCODE_DPAD_UP -> step(-1);
            case KeyEvent.KEYCODE_DPAD_DOWN -> step(1);
            case KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_CHANNEL_UP -> step(-rows());
            case KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> step(rows());
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> day(1);
            case KeyEvent.KEYCODE_MEDIA_REWIND -> day(-1);
            case KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> confirm();
            default -> super.onKeyDown(key, event);
        };
    }

    private int rows() {
        return Math.max(1, (getHeight() - axis) / scale.rowHeight() - 1);
    }

    private boolean confirm() {
        Cell cell = focused();
        if (cell != null) listener.open(cell.row(), cell.channel(), cell.slot());
        return true;
    }

    private boolean day(int offset) {
        goTo(time + offset * 24 * HOUR);
        return true;
    }

    /** At the first and last channel the focus may leave the guide. */
    private boolean step(int by) {
        int next = Math.max(0, Math.min(data.size() - 1, row + by));
        if (next == row) return false;
        row = next;
        // Not to a programme that has scrolled out of sight.
        time = Math.max(visibleFrom(), Math.min(visibleUntil() - MINUTE, time));
        float below = scale.y(row + 1) - (getHeight() - axis);
        scroll(left, Math.max(below, Math.min(scale.y(row), top)));
        return true;
    }

    private void later() {
        Cell cell = focused();
        if (cell == null || cell.slot().stop() >= until) return;
        long stop = cell.slot().stop();
        if (stop > visibleUntil() + HOUR) {
            // First show more of a long programme.
            time = Math.max(time, visibleFrom() + HOUR);
            scroll(left + scale.hourWidth(), top);
            return;
        }
        time = stop;
        boolean visible = stop < visibleUntil() - HOUR / 3;
        scroll(visible ? left : scale.x(stop) - width() / 5, top);
    }

    private void earlier() {
        Cell cell = focused();
        if (cell == null || cell.slot().start() <= scale.from()) return;
        long start = cell.slot().start();
        if (start < visibleFrom() - HOUR) {
            time = Math.min(time, visibleFrom());
            scroll(left - scale.hourWidth(), top);
            return;
        }
        time = start - 1;
        Cell previous = focused();
        // The start of the programme, unless it is far away.
        if (previous != null) time = Math.max(previous.slot().start(), start - HOUR);
        scroll(time >= visibleFrom() ? left : scale.x(time) - width() / 5, top);
    }

    @Override
    protected void onFocusChanged(boolean gained, int direction, Rect previous) {
        super.onFocusChanged(gained, direction, previous);
        invalidate();
        listener.moved();
    }

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return nodes;
    }

    @Override
    protected boolean dispatchHoverEvent(MotionEvent event) {
        return nodes.hover(event) || super.dispatchHoverEvent(event);
    }

    /** What a screen reader says about a cell. */
    String describe(Cell cell) {
        String channel = cell.channel().name();
        if (cell.slot() == null) return channel;
        if (cell.slot().empty())
            return channel + ", " + screen.getString(R.string.iptv_no_programme);
        Programme programme = cell.slot().programme();
        List<String> parts = new ArrayList<>();
        parts.add(programme.title());
        parts.add(channel);
        parts.add(GuideTexts.period(screen, programme));
        if (marks.replayable(cell.channel(), programme))
            parts.add(screen.getString(R.string.guide_replayable));
        if (marks.reminded(cell.channel(), programme))
            parts.add(screen.getString(R.string.guide_reminded));
        if (marks.recorded(cell.channel(), programme))
            parts.add(screen.getString(R.string.record_marked));
        return String.join(", ", parts);
    }
}

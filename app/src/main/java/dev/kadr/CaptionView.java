package dev.kadr;

import android.graphics.*;
import android.text.*;
import android.text.style.*;
import android.view.*;

import java.util.*;
import java.util.function.IntConsumer;

/** Draws the subtitles the app reads itself above the video, also into its black bars. */
final class CaptionView extends View {
    private static final long FRAME = 33;
    private static final float SHARE = .06f, SECOND = .85f, USUAL = 16 / 9f;
    private static final int SECOND_COLOR = 0xffe9b0;
    private static final List<List<Cue>> NOTHING = List.of(List.of(), List.of());

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint background = new Paint();
    private final Screen screen;
    private final int slop;
    private final Runnable tick = this::update;
    private CaptionControl control;
    private CaptionStyle style;
    private Typeface face = Typeface.DEFAULT;
    private List<List<Cue>> shown = NOTHING;
    private List<Cue> sample = List.of();
    private float ratio;
    private int right, bottom;
    private IntConsumer moved;
    private float down;
    private boolean dragged;

    CaptionView(Screen screen) {
        super(screen);
        this.screen = screen;
        slop = ViewConfiguration.get(screen).getScaledTouchSlop();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        restyle();
    }

    /** Takes over the settings. */
    void restyle() {
        CaptionStyle now = CaptionStyle.of(screen.app().settings);
        if (style == null || !now.font().equals(style.font())) face = face(now.font());
        style = now;
        invalidate();
    }

    private Typeface face(String font) {
        if (!font.startsWith(CaptionStyle.OWN_FONT)) return Typeface.create(font, Typeface.NORMAL);
        Typeface own = CaptionStyles.own(screen, font);
        return own == null ? Typeface.DEFAULT : own;
    }

    /**
     * @param control null to show nothing
     */
    void follow(CaptionControl control) {
        this.control = control;
        removeCallbacks(tick);
        restyle();
        update();
    }

    /** Width through height of the picture, or 0 if unknown. */
    void ratio(float value) {
        if (value == ratio) return;
        ratio = value;
        invalidate();
    }

    /**
     * Keeps text away from something at the lower edge or, if it is as high as the screen, at the
     * side.
     *
     * @param cover may be null
     */
    void free(View cover) {
        int side = 0, below = 0;
        if (cover != null && getHeight() > 0) {
            boolean beside = cover.getHeight() > getHeight() * 3 / 4;
            if (beside) side = cover.getWidth();
            else below = cover.getHeight();
        }
        if (side == right && below == bottom) return;
        right = side;
        bottom = below;
        invalidate();
    }

    /** Is shown whenever there is nothing else, so that a look can be judged. */
    void sample(String text) {
        sample =
                text.isEmpty()
                        ? List.of()
                        : List.of(new Cue(0, 1, List.of(new Cue.Run(text)), Cue.BELOW));
        update();
    }

    /** Lets the finger move the text until {@link #endMoving}. */
    void startMoving(IntConsumer moved) {
        this.moved = moved;
        if (sample.isEmpty()) sample(screen.getString(R.string.captions_sample));
    }

    boolean moving() {
        return moved != null;
    }

    void endMoving() {
        moved = null;
        sample("");
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (moved == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                down = event.getY();
                dragged = false;
            }
            case MotionEvent.ACTION_MOVE -> {
                dragged |= Math.abs(event.getY() - down) > slop;
                if (dragged) move(event.getY());
            }
            case MotionEvent.ACTION_UP -> {
                if (!dragged) performClick();
            }
            default -> {}
        }
        return true;
    }

    private void move(float y) {
        // The finger holds the middle of the text, not its edge.
        float edge = y + textSize(picture()) * .7f;
        moved.accept(Math.max(5, Math.min(100, Math.round(100 * edge / getHeight()))));
    }

    @Override
    public boolean performClick() {
        super.performClick();
        endMoving();
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void update() {
        List<List<Cue>> now =
                control == null
                        ? NOTHING
                        : List.of(
                                control.now(CaptionDeck.FIRST), control.now(CaptionDeck.SECOND));
        if (now.get(0).isEmpty() && !sample.isEmpty()) now = List.of(sample, now.get(1));
        if (!now.equals(shown)) {
            shown = now;
            invalidate();
        }
        if (control != null && isAttachedToWindow()) {
            removeCallbacks(tick);
            postDelayed(tick, FRAME);
        }
    }

    /** What can be read right now. */
    String text() {
        StringJoiner result = new StringJoiner("\n");
        for (List<Cue> cues : shown) for (Cue cue : cues) result.add(cue.text());
        return result.toString();
    }

    /** Where the picture lies if it is shown as a whole. */
    private RectF picture() {
        float width = getWidth(), height = getHeight(), shape = ratio > 0 ? ratio : USUAL;
        float shownWidth = Math.min(width, height * shape), shownHeight = shownWidth / shape;
        float left = (width - shownWidth) / 2, top = (height - shownHeight) / 2;
        return new RectF(left, top, left + shownWidth, top + shownHeight);
    }

    private float textSize(RectF picture) {
        float density = getResources().getDisplayMetrics().density;
        float smallest = Math.min(getHeight() * .1f, 15 * density);
        return Math.max(smallest, picture.height() * SHARE) * style.size() / 100;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        RectF picture = picture();
        float size = textSize(picture), gap = size / 3;
        float edge =
                style.height() == CaptionStyle.AUTO
                        ? picture.bottom - gap
                        : getHeight() * style.height() / 100f;
        float below = Math.min(edge, getHeight() - bottom - gap / 2);
        float above = Math.max(0, picture.top) + gap;
        for (int slot = 0; slot < shown.size(); slot++) {
            boolean second = slot == CaptionDeck.SECOND;
            for (Cue cue : shown.get(slot)) {
                StaticLayout text = layout(cue, second ? size * SECOND : size);
                // The second language stands above, out of the way of the first.
                int row = second ? 2 : (cue.place() - 1) / 3;
                float top;
                if (row == 2) {
                    top = above;
                    above += text.getHeight() + gap / 2;
                } else if (row == 1) top = picture.centerY() - text.getHeight() / 2f;
                else {
                    top = below - text.getHeight();
                    below = top - gap / 2;
                }
                draw(canvas, text, Math.max(0, top), second);
            }
        }
    }

    private StaticLayout layout(Cue cue, float size) {
        paint.setTextSize(size);
        paint.setTypeface(face);
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (Cue.Run run : cue.runs()) {
            int start = text.length();
            text.append(run.text());
            style(text, start, run);
        }
        int width = Math.max(1, (getWidth() - right) * 9 / 10);
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build();
    }

    private void style(SpannableStringBuilder text, int start, Cue.Run run) {
        boolean bold = run.bold() || style.bold();
        int face = (bold ? Typeface.BOLD : 0) | (run.italic() ? Typeface.ITALIC : 0);
        if (face != 0) span(text, start, new StyleSpan(face));
        if (run.underline()) span(text, start, new UnderlineSpan());
        // An own colour of the user is more important than that of the file.
        if (run.color() >= 0 && style.color() == CaptionStyle.DEFAULT.color())
            span(text, start, new RunColor(CaptionStyle.argb(run.color(), style.opacity())));
    }

    /** Leaves the outline alone. */
    private static final class RunColor extends CharacterStyle {
        private final int color;

        RunColor(int color) {
            this.color = color;
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            if (paint.getStyle() == Paint.Style.FILL) paint.setColor(color);
        }
    }

    private static void span(SpannableStringBuilder text, int start, Object what) {
        text.setSpan(what, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void draw(Canvas canvas, StaticLayout text, float top, boolean second) {
        canvas.save();
        canvas.translate((getWidth() - right - text.getWidth()) / 2f, top);
        float size = paint.getTextSize(), offset = size * style.shadow() / 100;
        if (style.backgroundOpacity() > 0) box(canvas, text, size / 5);
        int color = second && style.color() == 0xffffff ? SECOND_COLOR : style.color();
        boolean outlined = style.outline() > 0;
        if (offset > 0)
            paint.setShadowLayer(offset / 2, offset, offset, CaptionStyle.argb(0, style.opacity()));
        if (outlined) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            // Half of it lies behind the letters.
            paint.setStrokeWidth(size * style.outline() / 50);
            paint.setColor(CaptionStyle.argb(style.outlineColor(), style.opacity()));
            text.draw(canvas);
            paint.clearShadowLayer();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CaptionStyle.argb(color, style.opacity()));
        text.draw(canvas);
        paint.clearShadowLayer();
        canvas.restore();
    }

    private void box(Canvas canvas, StaticLayout text, float margin) {
        background.setColor(
                CaptionStyle.argb(style.backgroundColor(), style.backgroundOpacity()));
        for (int i = 0; i < text.getLineCount(); i++) {
            if (text.getLineMax(i) <= 0) continue;
            canvas.drawRect(
                    text.getLineLeft(i) - margin,
                    text.getLineTop(i),
                    text.getLineRight(i) + margin,
                    text.getLineBottom(i),
                    background);
        }
    }
}

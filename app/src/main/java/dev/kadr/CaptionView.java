package dev.kadr;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.text.style.*;
import android.view.View;

import java.util.*;

/** Draws the subtitles the app reads itself above the video, also into its black bars. */
final class CaptionView extends View {
    private static final long FRAME = 33;
    private static final float SHARE = .06f;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Runnable tick = this::update;
    private CaptionControl control;
    private List<List<Cue>> shown = List.of(List.of(), List.of());
    private float ratio;

    CaptionView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
    }

    /**
     * @param control null to show nothing
     */
    void follow(CaptionControl control) {
        this.control = control;
        removeCallbacks(tick);
        update();
    }

    /** Width through height of the picture, or 0 if unknown. */
    void ratio(float value) {
        if (value == ratio) return;
        ratio = value;
        invalidate();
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
                        ? List.of(List.of(), List.of())
                        : List.of(
                                control.now(CaptionDeck.FIRST), control.now(CaptionDeck.SECOND));
        if (!now.equals(shown)) {
            shown = now;
            invalidate();
        }
        if (control != null && isAttachedToWindow()) {
            removeCallbacks(tick);
            postDelayed(tick, FRAME);
        }
    }

    /** What can be read right now, for tests and screen readers. */
    String text() {
        StringJoiner result = new StringJoiner("\n");
        for (List<Cue> cues : shown) for (Cue cue : cues) result.add(cue.text());
        return result.toString();
    }

    /** Where the picture lies if it is shown as a whole. */
    private RectF picture() {
        float width = getWidth(), height = getHeight();
        if (ratio <= 0) return new RectF(0, 0, width, height);
        float shownWidth = Math.min(width, height * ratio), shownHeight = shownWidth / ratio;
        float left = (width - shownWidth) / 2, top = (height - shownHeight) / 2;
        return new RectF(left, top, left + shownWidth, top + shownHeight);
    }

    private float textSize(RectF picture) {
        float smallest = Math.min(getHeight() * .1f, 15 * getResources().getDisplayMetrics().density);
        return Math.max(smallest, picture.height() * SHARE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        RectF picture = picture();
        float size = textSize(picture), gap = size / 3;
        // The second language stands above, where it does not get in the way of the first.
        float[] below = {picture.bottom - gap, picture.bottom - gap};
        float[] above = {picture.top + gap};
        for (int slot = 0; slot < shown.size(); slot++) {
            boolean second = slot == CaptionDeck.SECOND;
            for (Cue cue : shown.get(slot)) {
                StaticLayout text = layout(cue, second ? size * .85f : size);
                int row = second ? 2 : (cue.place() - 1) / 3;
                float top;
                if (row == 2) {
                    top = above[0];
                    above[0] += text.getHeight() + gap / 2;
                } else if (row == 1) top = picture.centerY() - text.getHeight() / 2f;
                else {
                    top = below[0] - text.getHeight();
                    below[0] = top - gap / 2;
                }
                draw(canvas, text, top, second);
            }
        }
    }

    private StaticLayout layout(Cue cue, float size) {
        paint.setTextSize(size);
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (Cue.Run run : cue.runs()) {
            int start = text.length();
            text.append(run.text());
            style(text, start, run);
        }
        return StaticLayout.Builder.obtain(
                        text, 0, text.length(), paint, Math.max(1, getWidth() * 9 / 10))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build();
    }

    private static void style(SpannableStringBuilder text, int start, Cue.Run run) {
        int face = (run.bold() ? Typeface.BOLD : 0) | (run.italic() ? Typeface.ITALIC : 0);
        if (face != 0) span(text, start, new StyleSpan(face));
        if (run.underline()) span(text, start, new UnderlineSpan());
    }

    private static void span(SpannableStringBuilder text, int start, Object what) {
        text.setSpan(what, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void draw(Canvas canvas, StaticLayout text, float top, boolean second) {
        canvas.save();
        canvas.translate((getWidth() - text.getWidth()) / 2f, Math.max(0, top));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(paint.getTextSize() / 9);
        paint.setColor(0xff000000);
        text.draw(canvas);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(second ? 0xffffe9b0 : 0xffffffff);
        text.draw(canvas);
        canvas.restore();
    }
}

package dev.kadr;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

/** Turns, stretches, enlarges and moves the view an engine draws into. */
@SuppressLint("ViewConstructor")
final class PictureView extends FrameLayout {
    private final View video;
    private int rotation;
    private float ratio;
    private Zoom zoom = Zoom.NONE;
    private PictureSize size = PictureSize.UNKNOWN;

    PictureView(Context context, View video) {
        super(context);
        this.video = video;
        addView(video);
    }

    /**
     * @param ratio wanted width through height; 0 if the engine takes care of it
     */
    void show(int rotation, float ratio, Zoom zoom, PictureSize size) {
        boolean turned = sideways(rotation) != sideways(this.rotation);
        this.rotation = rotation;
        this.ratio = ratio;
        this.zoom = zoom;
        this.size = size;
        if (turned) requestLayout();
        transform();
    }

    private static boolean sideways(int rotation) {
        return rotation % 180 != 0;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        boolean sideways = sideways(rotation);
        video.measure(
                MeasureSpec.makeMeasureSpec(sideways ? height : width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(sideways ? width : height, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = video.getMeasuredWidth(), height = video.getMeasuredHeight();
        int x = (right - left - width) / 2, y = (bottom - top - height) / 2;
        video.layout(x, y, x + width, y + height);
        transform();
    }

    private void transform() {
        float[] stretch = size.stretch(video.getWidth(), video.getHeight(), ratio);
        video.setPivotX(video.getWidth() / 2f);
        video.setPivotY(video.getHeight() / 2f);
        video.setRotation(rotation);
        video.setScaleX(stretch[0] * zoom.factor());
        video.setScaleY(stretch[1] * zoom.factor());
        video.setTranslationX(zoom.x() * getWidth());
        video.setTranslationY(zoom.y() * getHeight());
    }
}

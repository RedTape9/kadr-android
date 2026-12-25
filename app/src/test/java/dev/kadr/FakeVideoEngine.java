package dev.kadr;

import android.graphics.Bitmap;
import android.view.ViewGroup;

import java.util.function.Consumer;

class FakeVideoEngine extends FakeEngine implements VideoEngine {
    boolean released;
    ViewGroup container;
    Bitmap frame;
    android.view.Surface surface;

    CaptionStyle captions = CaptionStyle.DEFAULT;
    String encoding = "";

    FakeVideoEngine(Listener listener) {
        super(listener);
    }

    @Override
    public void captions(CaptionStyle style, String encoding) {
        captions = style;
        this.encoding = encoding;
    }

    @Override
    public void attach(ViewGroup container) {
        this.container = container;
    }

    @Override
    public android.view.Surface surface() {
        return surface;
    }

    @Override
    public void detach() {
        container = null;
    }

    @Override
    public void detach(ViewGroup container) {
        if (this.container == container) detach();
    }

    @Override
    public void capture(int width, int height, Consumer<Bitmap> result) {
        result.accept(
                frame == null ? null : Bitmap.createScaledBitmap(frame, width, height, false));
    }

    @Override
    public void resized() {}

    int unloaded;

    @Override
    public void unload() {
        unloaded++;
    }

    @Override
    public void release() {
        released = true;
    }
}

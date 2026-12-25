package dev.kadr;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.FrameLayout;

/**
 * Offers the surface of a TextureView under the interface of a SurfaceView, which itself is never
 * shown. LibVLC 3 can only draw subtitles above a video in a TextureView this way: it takes every
 * TextureView for ready at once and then fails when the second surface really appears. A
 * SurfaceView may appear later, but never before the one of the video.
 */
@SuppressLint("ViewConstructor")
final class TextureSurface extends SurfaceView {
    // Posting to a view only works while it is attached to a window.
    private final Handler main = new Handler(Looper.getMainLooper());
    final TextureView view;
    private final Holder holder = new Holder();
    private TextureView video;
    private Surface surface;

    TextureSurface(Context context) {
        super(context);
        view = new TextureView(context);
        view.setOpaque(false);
        view.setSurfaceTextureListener(
                new TextureView.SurfaceTextureListener() {
                    @Override
                    public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
                        surface = new Surface(texture);
                        announce();
                    }

                    @Override
                    public void onSurfaceTextureSizeChanged(
                            SurfaceTexture texture, int w, int h) {}

                    @Override
                    public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                        surface = null;
                        SurfaceHolder.Callback listener = holder.callback;
                        if (holder.announced && listener != null) listener.surfaceDestroyed(holder);
                        holder.announced = false;
                        return true;
                    }

                    @Override
                    public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
                });
    }

    /** Puts the view above that of the video, always in the same size. */
    void above(TextureView video) {
        this.video = video;
        ((ViewGroup) video.getParent()).addView(view, copy(video.getLayoutParams()));
        video.addOnLayoutChangeListener(
                (v, a, b, c, d, e, f, g, h) -> {
                    ViewGroup.LayoutParams wanted = video.getLayoutParams();
                    ViewGroup.LayoutParams now = view.getLayoutParams();
                    if (now == null || now.width == wanted.width && now.height == wanted.height)
                        return;
                    main.post(() -> view.setLayoutParams(copy(wanted)));
                });
        announce();
    }

    private static ViewGroup.LayoutParams copy(ViewGroup.LayoutParams from) {
        return new FrameLayout.LayoutParams(
                (FrameLayout.LayoutParams) from);
    }

    @Override
    public SurfaceHolder getHolder() {
        // The constructor of SurfaceView may ask for it.
        return holder == null ? super.getHolder() : holder;
    }

    /** Tells about the surface as soon as it and that of the video are there. */
    private void announce() {
        if (surface == null || holder.callback == null || holder.announced) return;
        if (video == null || !video.isAvailable()) {
            main.removeCallbacks(retry);
            main.postDelayed(retry, 16);
            return;
        }
        holder.announced = true;
        holder.callback.surfaceCreated(holder);
    }

    private final Runnable retry = this::announce;

    private final class Holder implements SurfaceHolder {
        private Callback callback;
        private boolean announced;
        private Surface none;

        @Override
        public void addCallback(Callback value) {
            callback = value;
            // LibVLC asks for the surface right after this; the announcement comes later.
            main.post(retry);
        }

        @Override
        public void removeCallback(Callback value) {
            if (callback == value) callback = null;
            announced = false;
        }

        @Override
        public Surface getSurface() {
            if (announced && surface != null) return surface;
            if (none == null) {
                SurfaceTexture texture = new SurfaceTexture(0);
                none = new Surface(texture);
                none.release();
                texture.release();
            }
            return none;
        }

        @Override
        public Rect getSurfaceFrame() {
            return new Rect(0, 0, view.getWidth(), view.getHeight());
        }

        @Override
        public boolean isCreating() {
            return false;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void setType(int type) {}

        @Override
        public void setFixedSize(int width, int height) {}

        @Override
        public void setSizeFromLayout() {}

        @Override
        public void setFormat(int format) {}

        @Override
        public void setKeepScreenOn(boolean on) {}

        @Override
        public Canvas lockCanvas() {
            return null;
        }

        @Override
        public Canvas lockCanvas(Rect dirty) {
            return null;
        }

        @Override
        public void unlockCanvasAndPost(Canvas canvas) {}
    }
}

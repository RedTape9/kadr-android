package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

import java.util.List;

/** Shows scene, time and chapter above the finger on the timeline. */
final class SeekPreview {
    private static final int WIDTH = 176;
    private final PlayerActivity screen;
    private final FrameLayout stage;
    private final LinearLayout box;
    private final ImageView image;
    private final TextView time, chapter;
    private PreviewReader reader;
    private String unreadable;

    SeekPreview(PlayerActivity screen, FrameLayout stage) {
        this.screen = screen;
        this.stage = stage;
        reader = new PreviewReader(screen.getApplicationContext());
        box = screen.box(true);
        box.setBackground(screen.tile(0xdf202527, 12));
        screen.pad(box, 4, 4);
        image = new ImageView(screen);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable black = new GradientDrawable();
        black.setColor(0xff000000);
        black.setCornerRadius(screen.dp(9));
        image.setBackground(black);
        image.setClipToOutline(true);
        box.addView(image, screen.dp(WIDTH), screen.dp(WIDTH * 9 / 16));
        time = screen.heading("", 15);
        screen.pad(time, 8, 4);
        box.addView(time);
        chapter = screen.text("", 12, screen.palette.muted());
        chapter.setMaxWidth(screen.dp(WIDTH));
        chapter.setMaxLines(2);
        chapter.setPadding(0, 0, 0, screen.dp(4));
        box.addView(chapter);
        box.setVisibility(View.GONE);
        // The timeline runs from left to right in every language.
        FrameLayout.LayoutParams place =
                new FrameLayout.LayoutParams(
                        WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
        place.bottomMargin = screen.dp(98);
        stage.addView(box, place);
        // Its width depends on the text, so it is placed after every layout.
        box.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) -> place());
    }

    private int finger;

    void reader(PreviewReader value) {
        reader = value;
    }

    boolean shown() {
        return box.getVisibility() == View.VISIBLE;
    }

    /**
     * @param finger distance from the left edge of the stage
     */
    void show(long position, int finger) {
        this.finger = finger;
        VideoEngine engine = screen.service.engine;
        String uri = screen.service.session.current();
        time.setText(Playback.time(position));
        List<Chapter> chapters = engine.chapters();
        int index = Chapter.at(chapters, position);
        chapter.setVisibility(index < 0 ? View.GONE : View.VISIBLE);
        if (index >= 0) chapter.setText(Texts.chapter(screen, chapters.get(index), index));
        box.setVisibility(View.VISIBLE);
        long length = engine.duration();
        // A TV source may allow only the one connection that is playing.
        boolean alone = screen.live() != null;
        if (alone || uri.equals(unreadable) || !Preview.possible(uri, length, engine.seekable())) {
            image.setVisibility(View.GONE);
            place();
            return;
        }
        PictureSize size = engine.size();
        int width = screen.dp(WIDTH);
        int height = size.known() ? Math.round(width / size.ratio()) : width * 9 / 16;
        reader.read(
                uri,
                Preview.slot(position, length),
                width,
                Math.max(1, Math.min(width, height)),
                screen.service.opened(),
                picture -> show(uri, picture));
        place();
    }

    private void show(String uri, Bitmap picture) {
        if (picture == null) unreadable = uri;
        image.setVisibility(picture == null ? View.GONE : View.VISIBLE);
        image.setImageBitmap(picture);
    }

    private void place() {
        box.setTranslationX(Preview.left(finger, box.getWidth(), stage.getWidth()));
    }

    void hide() {
        box.setVisibility(View.GONE);
        image.setImageBitmap(null);
        image.setVisibility(View.VISIBLE);
        reader.rest();
    }

    void close() {
        reader.close();
    }
}

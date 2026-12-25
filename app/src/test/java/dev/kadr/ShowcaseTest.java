package dev.kadr;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.view.*;
import android.widget.ImageView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

import java.io.*;
import java.util.List;
import java.util.Locale;

/** Draws the pictures for the README into build/showcase, as sharp as on a phone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "de-w360dp-h780dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ShowcaseTest {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private Showroom showroom;

    @Before
    public void fill() throws Exception {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .setInTouchMode(true);
        Startup.finish(app);
        showroom = new Showroom(app);
    }

    @After
    public void close() {
        showroom.close();
    }

    private void look(Appearance appearance, Accent accent) {
        app.settings.set(AppearancePreferences.APPEARANCE, appearance);
        app.settings.set(AppearancePreferences.ACCENT, accent);
    }

    private static <T extends Activity> T start(Class<T> type, Intent intent) {
        T screen = Robolectric.buildActivity(type, intent).setup().get();
        Showroom.settle();
        return screen;
    }

    private static void draw(Activity screen, String name) throws IOException {
        View view = ((ViewGroup) screen.findViewById(android.R.id.content)).getChildAt(0);
        var metrics = screen.getResources().getDisplayMetrics();
        Bitmap image = null;
        // On a phone no field has the focus before it is touched.
        view.setFocusableInTouchMode(true);
        FocusRing.none(view);
        view.requestFocus();
        // Rows ask for their pictures once they are laid out.
        for (int i = 0; i < 3; i++) {
            view.measure(
                    View.MeasureSpec.makeMeasureSpec(
                            metrics.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(
                            metrics.heightPixels, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, metrics.widthPixels, metrics.heightPixels);
            Showroom.settle();
            image =
                    Bitmap.createBitmap(
                            metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(image);
            canvas.drawColor(Palette.of(screen).background());
            view.getViewTreeObserver().dispatchOnPreDraw();
            round(view);
            view.draw(canvas);
        }
        File folder = new File("build/showcase");
        folder.mkdirs();
        String language = screen.getResources().getConfiguration().getLocales().get(0).getLanguage();
        try (FileOutputStream file =
                new FileOutputStream(new File(folder, name + "-" + language + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, file);
        }
    }

    /** Without a graphics card nobody clips pictures to their round corners. */
    private static void round(View view) {
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) round(group.getChildAt(i));
        if (!(view instanceof ImageView image)
                || !view.getClipToOutline()
                || !(view.getBackground() instanceof Screen.Tile tile)
                || image.getScaleType() != ImageView.ScaleType.CENTER_CROP
                || !(image.getDrawable() instanceof BitmapDrawable known)) return;
        int width = view.getWidth(), height = view.getHeight();
        Bitmap from = known.getBitmap();
        Bitmap round = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        BitmapShader shader = new BitmapShader(from, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        float scale = Math.max((float) width / from.getWidth(), (float) height / from.getHeight());
        Matrix place = new Matrix();
        place.setScale(scale, scale);
        place.postTranslate(
                (width - from.getWidth() * scale) / 2, (height - from.getHeight() * scale) / 2);
        shader.setLocalMatrix(place);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setShader(shader);
        new Canvas(round).drawRoundRect(0, 0, width, height, tile.radius, tile.radius, paint);
        image.setImageBitmap(round);
        image.setScaleType(ImageView.ScaleType.FIT_XY);
    }

    private void areas(String name) throws IOException {
        for (Destination area : Destination.values()) {
            // The network only knows what is in the room.
            if (area == Destination.NETWORK) continue;
            draw(start(area.screen, new Intent()), name + "-" + area.name().toLowerCase(Locale.ROOT));
        }
    }

    @Test
    public void phone() throws IOException {
        for (Appearance appearance : List.of(Appearance.DARK, Appearance.LIGHT, Appearance.BLACK)) {
            look(appearance, Accent.MINT);
            areas("phone-" + appearance.name().toLowerCase(Locale.ROOT));
        }
        look(Appearance.DARK, Accent.SAND);
        areas("phone-sand");
    }

    @Test
    public void details() throws IOException {
        app.settings.set(LibraryPreferences.VIEW, LibraryPreferences.View.POSTERS);
        draw(start(LibraryActivity.class, new Intent()), "phone-dark-posters");
        draw(
                start(WorkActivity.class, new Intent().putExtra("video", "content://films/0")),
                "phone-dark-title");
    }

    @Test
    public void otherLanguages() throws IOException {
        for (String language : List.of("en", "ru")) {
            RuntimeEnvironment.setQualifiers("+" + language);
            draw(start(LibraryActivity.class, new Intent()), "phone-dark-library");
        }
    }

    @Test
    @Config(qualifiers = "de-w1000dp-h680dp-land-xhdpi")
    public void tablet() throws IOException {
        areas("tablet-dark");
        look(Appearance.LIGHT, Accent.MINT);
        areas("tablet-light");
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    public void television() throws IOException {
        areas("tv-dark");
    }

    private void player(String name) throws IOException {
        PlayerRig rig = new PlayerRig();
        rig.play("content://films/2");
        try {
            rig.engine.length = 6_780_000;
            rig.engine.time = 2_460_000;
            rig.pass(400);
            ImageView frame = new ImageView(rig.screen);
            frame.setImageBitmap(Showroom.picture(1600, 900, 8, ""));
            rig.screen.videoArea().setBackgroundColor(0xff000000);
            ((ViewGroup) rig.screen.videoArea()).addView(frame);
            rig.screen.reveal();
            draw(rig.screen, name + "-controls");
            rig.click(R.string.more);
            draw(rig.screen, name + "-menu");
            rig.screen.panel.close();
            rig.click(R.string.scale);
            rig.pick(R.string.picture_adjust);
            draw(rig.screen, name + "-picture");
        } finally {
            rig.close();
        }
    }

    @Test
    public void playerUpright() throws IOException {
        player("player-portrait");
    }

    @Test
    @Config(qualifiers = "de-w780dp-h360dp-land-xhdpi")
    public void playerWide() throws IOException {
        player("player-landscape");
    }
}

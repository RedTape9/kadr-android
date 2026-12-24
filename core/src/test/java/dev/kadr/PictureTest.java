package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class PictureTest {
    private static final float E = .01f;

    @Test
    public void readsRatios() {
        assertEquals(16 / 9f, Ratio.parse("16:9"), E);
        assertEquals(2.2f, Ratio.parse(" 2,2 : 1 "), E);
        assertEquals(1.85f, Ratio.parse("1.85"), E);
        assertEquals(21 / 9f, Ratio.parse("21∶9"), E);
        for (String bad : List.of("", "x", "0:1", "1:0", "-1:1", "1:2:3", "90:1", "1:90", "NaN"))
            assertEquals(bad, 0, Ratio.parse(bad), 0);
    }

    @Test
    public void everyFormatKnowsItsRatio() {
        assertEquals(0, Aspect.FIT.ratio(), 0);
        assertEquals(1, Aspect.RATIO_1_1.ratio(), 0);
        assertEquals(2, Aspect.RATIO_2_1.ratio(), 0);
        assertEquals(21 / 9f, Aspect.RATIO_21_9.ratio(), 0);
        assertTrue(
                Preferences.SCALE
                        .options()
                        .containsAll(
                                List.of(
                                        Aspect.RATIO_1_1,
                                        Aspect.RATIO_2_1,
                                        Aspect.RATIO_21_9,
                                        Aspect.CUSTOM)));
    }

    @Test
    public void stretchingReachesTheWantedRatioInsideTheScreen() {
        PictureSize film = new PictureSize(1920, 1080);
        // 16:9 fills this screen; a square may only use its height.
        assertStretch(9 / 16f, 1, film.stretch(1600, 900, 1));
        // Wider than the screen: full width, less height.
        assertStretch(1, .5f, film.stretch(1600, 900, 32 / 9f));
        // Upright screen: the video is limited by the width.
        assertStretch(1, 16 / 9f, film.stretch(900, 1600, 1));
        assertStretch(1, 1, film.stretch(1600, 900, 0));
        assertStretch(1, 1, PictureSize.UNKNOWN.stretch(1600, 900, 1));
        assertStretch(1, 1, film.stretch(0, 0, 1));
    }

    private static void assertStretch(float x, float y, float[] stretch) {
        assertArrayEquals(new float[] {x, y}, stretch, E);
    }

    @Test
    public void smallWindowsFollowTheVideoWithinAndroidsLimits() {
        assertArrayEquals(new int[] {1920, 1080}, new PictureSize(1920, 1080).window());
        assertArrayEquals(new int[] {239, 100}, new PictureSize(3000, 1000).window());
        assertArrayEquals(new int[] {100, 239}, new PictureSize(1000, 3000).window());
        assertArrayEquals(new int[] {16, 9}, PictureSize.UNKNOWN.window());
        assertArrayEquals(
                new int[] {0, 100, 1600, 1000}, new PictureSize(1920, 1080).place(1600, 1100));
        assertArrayEquals(new int[] {0, 0, 9, 8}, PictureSize.UNKNOWN.place(9, 8));
    }

    @Test
    public void turningGoesRound() {
        Look look = Look.PLAIN;
        for (int angle : new int[] {90, 180, 270, 0}) {
            look = look.turned();
            assertEquals(angle, look.rotation());
        }
        assertEquals(Look.PLAIN, look);
        assertTrue(Look.PLAIN.turned().needsTexture());
        assertTrue(Look.PLAIN.withMirrored(true).needsTexture());
        assertFalse(Look.PLAIN.needsTexture());
        assertFalse(Look.PLAIN.coloured());
    }

    private static int[] paint(Look look, int red, int green, int blue) {
        float[] m = look.matrix();
        int[] result = new int[3];
        for (int i = 0; i < 3; i++) {
            float value =
                    m[i * 5] * red + m[i * 5 + 1] * green + m[i * 5 + 2] * blue + m[i * 5 + 4];
            result[i] = Math.round(Math.max(0, Math.min(255, value)));
        }
        return result;
    }

    @Test
    public void coloursFollowTheSliders() {
        assertArrayEquals(new int[] {10, 130, 250}, paint(Look.PLAIN, 10, 130, 250));
        int[] grey = paint(Look.PLAIN.withColours(0, 0, -100, 0), 200, 100, 50);
        assertEquals(grey[0], grey[1]);
        assertEquals(grey[1], grey[2]);
        assertTrue(paint(Look.PLAIN.withColours(50, 0, 0, 0), 100, 100, 100)[0] > 140);
        assertEquals(128, paint(Look.PLAIN.withColours(0, -100, 0, 0), 250, 0, 9)[0], 1);
        assertEquals(128, paint(Look.PLAIN.withColours(0, 60, 0, 0), 128, 128, 128)[0], 1);
        int[] turned = paint(Look.PLAIN.withColours(0, 0, 0, 120), 255, 0, 0);
        assertTrue(Arrays.toString(turned), turned[1] > turned[0]);
        int[] neutral = paint(Look.PLAIN.withColours(0, 0, 0, 77), 90, 90, 90);
        for (int value : neutral) assertEquals("grey has no hue", 90, value, 1);
        assertEquals(new Look(0, false, 100, -100, 100, 180), Look.PLAIN.withColours(900, -900, 900, 900));
    }

    private static int[] frame(int width, int height, int top, int bottom, int left, int right) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                boolean picture =
                        y >= top && y < height - bottom && x >= left && x < width - right;
                pixels[y * width + x] =
                        0xff000000 | (picture ? 0x406080 + (x * 7 + y) % 16 : 0x050505);
            }
        return pixels;
    }

    @Test
    public void findsBlackBars() {
        BlackBars bars = BlackBars.find(frame(160, 90, 12, 12, 0, 0), 160, 90);
        assertEquals(12 / 90f, bars.top(), E);
        assertEquals(12 / 90f, bars.bottom(), E);
        assertEquals(0, bars.left(), 0);
        assertEquals(160 / 66f, bars.ratio(new PictureSize(1920, 1080)), .05);
        assertFalse(bars.none());
        assertTrue(BlackBars.find(frame(160, 90, 0, 0, 0, 0), 160, 90).none());
        assertTrue("a dark scene says nothing", BlackBars.find(frame(160, 90, 90, 0, 0, 0), 160, 90).none());
        assertTrue("one line is noise", BlackBars.find(frame(160, 90, 1, 1, 0, 0), 160, 90).none());
    }

    @Test
    public void severalFramesShareTheirPicture() {
        BlackBars night = BlackBars.find(frame(160, 90, 30, 30, 0, 0), 160, 90);
        BlackBars day = BlackBars.find(frame(160, 90, 12, 12, 0, 0), 160, 90);
        assertEquals(day, night.and(day));
        assertEquals(day, day.and(BlackBars.UNKNOWN));
        assertTrue(BlackBars.UNKNOWN.none());
    }

    @Test
    public void croppingFillsTheScreenWithThePicture() {
        PictureSize film = new PictureSize(1920, 1080);
        BlackBars bars = new BlackBars(.1f, .1f, 0, 0);
        // A wide phone has room at the sides, so the height decides.
        assertEquals(1.25f, bars.zoom(film, 2400, 1080).factor(), E);
        // On a screen like the video the width is full already.
        assertEquals(Zoom.NONE, bars.zoom(film, 1920, 1080));
        BlackBars window = new BlackBars(.2f, 0, .1f, .1f);
        Zoom zoom = window.zoom(film, 1920, 1080);
        assertEquals(1.25f, zoom.factor(), E);
        assertEquals("the picture moves up into the middle", -.1f * 1.25f, zoom.y(), E);
    }

    @Test
    public void picturePreferencesReachTheEngine() {
        Settings settings = new Settings(new MemorySettings(new HashMap<>()));
        FakeEngine engine = new FakeEngine(null);
        Tuning tuning = new Tuning(settings, engine);
        engine.look(Look.PLAIN.turned());
        settings.set(PicturePreferences.SATURATION, -40);
        settings.set(PicturePreferences.RATIO, "3:2");
        assertFalse(tuning.apply());
        assertEquals(Look.PLAIN.turned().withColours(0, 0, -40, 0), engine.look());
        assertEquals(1.5f, engine.ratio(), 0);
        settings.set(PicturePreferences.GAMMA, 130);
        assertTrue(tuning.apply());
        settings.set(PicturePreferences.DEINTERLACE, MediaOptions.Deinterlace.YADIF);
        assertTrue(MediaOptions.Deinterlace.YADIF.needsSoftware());
        assertFalse(MediaOptions.Deinterlace.AUTO.needsSoftware());
    }
}

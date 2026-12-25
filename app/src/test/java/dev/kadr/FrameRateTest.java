package dev.kadr;

import static org.junit.Assert.*;

import android.graphics.SurfaceTexture;
import android.view.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowDisplayManager.ModeBuilder;

import java.util.*;

/** What the player asks the display for; only a real display can show whether it follows. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FrameRateTest {
    private static final String A = "https://test.example/a.mkv", B = "https://test.example/b.mkv";
    private final PlayerRig rig = new PlayerRig();

    /** Remembers what it was asked for. */
    private static final class Recorder extends Surface {
        final List<Float> rates = new ArrayList<>();
        int strategy = -1;
        boolean valid = true;

        Recorder() {
            super(new SurfaceTexture(0));
        }

        @Override
        public boolean isValid() {
            return valid;
        }

        @Override
        public void setFrameRate(float rate, int compatibility, int strategy) {
            rates.add(rate);
            this.strategy = strategy;
        }
    }

    private Recorder play(float frames) {
        rig.play(A, A, B);
        Recorder surface = new Recorder();
        rig.engine.surface = surface;
        rig.engine.frames = frames;
        rig.pass(400);
        return surface;
    }

    @After
    public void close() {
        if (rig.player != null) rig.close();
    }

    @Test
    public void theSurfaceAsksOnceAndResetsAtTheEnd() {
        Recorder surface = play(23.976f);
        rig.pass(2000);
        assertEquals(List.of(23.976f), surface.rates);
        assertEquals(Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS, surface.strategy);
        rig.player.pause().stop();
        assertEquals(List.of(23.976f, 0f), surface.rates);
        rig.player.restart().start().resume();
    }

    @Test
    public void aSurfaceThatAppearsAgainIsAskedAgain() {
        rig.play(A);
        Recorder surface = new Recorder();
        surface.valid = false;
        rig.engine.surface = surface;
        rig.engine.frames = 24;
        rig.pass(400);
        assertEquals(List.of(), surface.rates);
        surface.valid = true;
        rig.pass(400);
        surface.valid = false;
        rig.pass(400);
        surface.valid = true;
        rig.pass(400);
        assertEquals(List.of(24f, 24f), surface.rates);
    }

    @Test
    public void speedAndTheNextVideoCount() {
        Recorder surface = play(25);
        rig.engine.speed(2);
        rig.pass(400);
        rig.engine.speed(1);
        rig.engine.frames = 60;
        rig.service.step(1);
        rig.pass(800);
        assertEquals(60, surface.rates.get(surface.rates.size() - 1), 0);
        assertEquals(List.of(25f, 50f), surface.rates.subList(0, 2));
    }

    @Test
    public void itCanBeTurnedOff() {
        Recorder surface = play(50);
        rig.app.settings.set(PicturePreferences.FRAME_RATE, false);
        rig.pass(400);
        assertEquals(List.of(50f, 0f), surface.rates);
    }

    @Test
    public void unknownRatesChangeNothing() {
        assertEquals(List.of(), play(0).rates.stream().filter(rate -> rate != 0).toList());
    }

    @Test
    @Config(sdk = 34, qualifiers = "television")
    public void televisionsMaySwitchVisibly() {
        assertEquals(Surface.CHANGE_FRAME_RATE_ALWAYS, play(24).strategy);
    }

    private static Display.Mode mode(int id, float rate) {
        return ModeBuilder.modeBuilder(id)
                .setWidth(1920)
                .setHeight(1080)
                .setRefreshRate(rate)
                .build();
    }

    @Test
    @Config(sdk = 28)
    public void olderDevicesGetAModeOfTheDisplay() {
        ShadowDisplayManager.setSupportedModes(
                Display.DEFAULT_DISPLAY, mode(0, 60), mode(2, 50), mode(3, 24));
        rig.play(A);
        Display.Mode now = rig.screen.getWindowManager().getDefaultDisplay().getMode();
        assertEquals(1920, now.getPhysicalWidth());
        rig.engine.frames = 25;
        rig.pass(400);
        assertEquals(2, rig.screen.getWindow().getAttributes().preferredDisplayModeId);
        rig.app.settings.set(PicturePreferences.FRAME_RATE, false);
        rig.pass(400);
        assertEquals(0, rig.screen.getWindow().getAttributes().preferredDisplayModeId);
    }
}

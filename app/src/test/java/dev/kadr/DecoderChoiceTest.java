package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DecoderChoiceTest {
    private static final String A = "content://test/a.mkv", B = "content://test/b.mkv";
    private final PlayerRig rig = new PlayerRig();

    @After
    public void close() {
        rig.close();
    }

    private Decoder used() {
        return rig.engine.options.decoder();
    }

    @Test
    public void aFailureSwitchesToSoftwareAtTheSamePlace() {
        rig.play(A, A, B);
        rig.pass(20_000);
        assertEquals(Decoder.AUTO, used());
        int loads = rig.engine.loaded.size();
        rig.engine.fail(Failure.FORMAT);
        rig.pass(400);
        assertEquals(loads + 1, rig.engine.loaded.size());
        assertEquals(Decoder.SOFTWARE, used());
        assertTrue(rig.engine.offsets.get(loads) >= 19_000);
        assertTrue(rig.engine.playing());
        assertEquals("The choice stays", Decoder.AUTO, rig.service.preferences.decoder());

        rig.engine.fail(Failure.FORMAT);
        rig.pass(400);
        assertEquals("Only once", loads + 1, rig.engine.loaded.size());
        assertEquals(Failure.FORMAT, rig.service.session.failure());

        rig.service.step(1);
        rig.pass(400);
        assertEquals("The next one starts anew", Decoder.AUTO, used());
    }

    @Test
    public void soundWithoutAPictureSwitchesToo() {
        rig.play(A);
        rig.engine.pictures = 0;
        rig.pass(3000);
        assertEquals(Decoder.AUTO, used());
        for (int i = 0; i < 24; i++) rig.pass(250);
        assertEquals(Decoder.SOFTWARE, used());
        int loads = rig.engine.loaded.size();
        for (int i = 0; i < 48; i++) rig.pass(250);
        assertEquals(loads, rig.engine.loaded.size());
    }

    @Test
    public void whoeverWantsHardwareOnlyGetsTheError() {
        Decoder.HARDWARE.save(rig.app.settings);
        rig.play(A);
        assertEquals(Decoder.HARDWARE, used());
        int loads = rig.engine.loaded.size();
        rig.engine.fail(Failure.FORMAT);
        rig.pass(400);
        assertEquals(loads, rig.engine.loaded.size());
        assertEquals(Failure.FORMAT, rig.service.session.failure());
    }

    @Test
    public void theMenuOffersAllThree() {
        rig.play(A);
        for (Decoder decoder : Decoder.values()) {
            rig.click(R.string.more);
            rig.pick(R.string.decoder);
            String name = Texts.decoder(rig.screen, decoder);
            rig.pick((decoder == rig.service.preferences.decoder() ? "✓  " : "") + name);
            rig.pass(400);
            assertEquals(decoder, used());
        }
    }
}

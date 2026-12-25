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
        for (int i = 0; i < 12; i++) rig.pass(250);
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

    @Test
    public void choosingAgainGivesTheHardwareAnotherChance() {
        rig.play(A);
        rig.engine.fail(Failure.FORMAT);
        rig.pass(400);
        assertEquals(Decoder.SOFTWARE, used());
        rig.service.choose(Decoder.AUTO);
        rig.pass(400);
        assertEquals(Decoder.AUTO, used());
    }

    @Test
    public void aLostConnectionIsNotTheDecodersFault() throws Exception {
        java.net.ServerSocket server =
                new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"));
        Thread answers =
                new Thread(
                        () -> {
                            byte[] fine = "HTTP/1.0 200 OK\r\n\r\n".getBytes();
                            while (!server.isClosed())
                                try (java.net.Socket client = server.accept()) {
                                    client.getInputStream().read(new byte[4096]);
                                    client.getOutputStream().write(fine);
                                } catch (java.io.IOException closed) {
                                    // The next one, or the end.
                                }
                        });
        answers.setDaemon(true);
        answers.start();
        try {
            rig.play("http://127.0.0.1:" + server.getLocalPort() + "/a.mkv");
            rig.service.session.reconnect(0, 1000);
            int loads = rig.engine.loaded.size();
            rig.engine.fail(Failure.NETWORK);
            rig.await(() -> rig.service.session.failure() == Failure.FORMAT);
            rig.pass(400);
            assertEquals(loads, rig.engine.loaded.size());
            assertEquals(Decoder.AUTO, used());
        } finally {
            server.close();
        }
    }
}

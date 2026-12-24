package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class SoundTest {
    private final Map<String, String> saved = new HashMap<>();
    private final Settings settings = new Settings(new MemorySettings(saved));
    private final FakeEngine engine = new FakeEngine(null);
    private final SoundControl control = new SoundControl(settings, engine);

    @Test
    public void balanceLowersOnlyTheOtherSide() {
        assertEquals(0, new Sound(false, 0).left(), 0);
        assertEquals(0, new Sound(false, 50).right(), 0);
        assertEquals(-6.02f, new Sound(false, 50).left(), .01);
        assertEquals(-6.02f, new Sound(false, -50).right(), .01);
        assertEquals(Sound.SILENT, new Sound(false, 100).left(), 0);
        assertEquals(new Sound(false, 100), new Sound(false, 900));
        assertTrue(Sound.PLAIN.plain());
        assertFalse(new Sound(true, 0).plain());
    }

    @Test
    public void boostNeedsPermission() {
        settings.set(SoundPreferences.VOLUME, 180);
        control.apply();
        assertEquals(100, engine.volume());
        settings.set(SoundPreferences.BOOST, true);
        control.apply();
        assertEquals(180, engine.volume());
        settings.set(SoundPreferences.VOLUME, 900);
        control.apply();
        assertEquals(MediaEngine.MAX_VOLUME, engine.volume());
    }

    @Test
    public void onlyLoadTimeChangesAskForReloading() {
        assertFalse(control.apply());
        settings.set(SoundPreferences.NIGHT, true);
        settings.set(SoundPreferences.BALANCE, -30);
        assertFalse(control.apply());
        assertEquals(new Sound(true, -30), engine.sound());
        settings.set(SoundPreferences.MONO, true);
        assertTrue(control.apply());
        assertTrue(engine.processing().mono());
        assertFalse(control.apply());
    }

    @Test
    public void equalizerSurvivesARestart() {
        Equalizer loud = Equalizer.flat().withBand(3, 4.5f).withPreamp(-2);
        control.equalizer(loud);
        assertEquals(loud, engine.equalizer());
        FakeEngine next = new FakeEngine(null);
        SoundControl restarted =
                new SoundControl(new Settings(new MemorySettings(saved)), next);
        restarted.apply();
        assertEquals(loud, next.equalizer());
        restarted.equalizer(null);
        assertNull(next.equalizer());
        assertEquals("what was set stays for the next time", loud, restarted.lastEqualizer());
    }

    @Test
    public void damagedEqualizersAreIgnored() {
        for (String broken : List.of("", "1 2 3", "x 0 0 0 0 0 0 0 0 0 0", "1"))
            assertNull(broken, Equalizer.parse(broken));
        assertEquals(
                Equalizer.LIMIT,
                Equalizer.parse("99 0 0 0 0 0 0 0 0 0 NaN").preamp(),
                0);
    }

    @Test
    public void profilesKeepTheirNames() {
        EqualizerProfiles profiles = new EqualizerProfiles(settings);
        Equalizer a = Equalizer.flat().withBand(0, 6), b = Equalizer.flat().withBand(9, -6);
        assertTrue(profiles.save("  Mein\tKopf\nhörer ", a));
        assertTrue(profiles.save("Küche", b));
        assertFalse(profiles.save("  ", b));
        assertEquals(Map.of("Mein Kopf hörer", a, "Küche", b), profiles.all());
        profiles.save("Küche", a);
        profiles.delete("Mein Kopf hörer");
        assertEquals(
                Map.of("Küche", a),
                new EqualizerProfiles(new Settings(new MemorySettings(saved))).all());
    }

    @Test
    public void numberOfProfilesIsLimited() {
        EqualizerProfiles profiles = new EqualizerProfiles(settings);
        for (int i = 0; i < EqualizerProfiles.MOST; i++)
            assertTrue(profiles.save("Name that is not short at all " + i, Equalizer.flat()));
        assertFalse(profiles.save("One more", Equalizer.flat()));
        assertTrue("replacing is fine", profiles.save("Name that is not short at all 0", null));
        assertEquals(EqualizerProfiles.MOST - 1, profiles.all().size());
    }

    @Test
    public void everyDeviceHasItsOwnDelay() {
        DeviceDelays delays = new DeviceDelays(settings);
        delays.set("JBL Flip", 180);
        delays.set("Buds", -40);
        assertEquals(180, delays.get("JBL Flip"));
        assertEquals(-40, delays.get("Buds"));
        assertEquals(0, delays.get("Other"));
        assertEquals("no device", 0, delays.get(null));
        delays.set("Buds", 99_999);
        assertEquals(DeviceDelays.LIMIT, delays.get("Buds"));
    }

    @Test
    public void loudnessContinuesAboveTheSystemVolume() {
        assertEquals(new Loudness(5, 100), Loudness.of(.5f, 10, true));
        assertEquals(new Loudness(10, 100), Loudness.of(1, 10, true));
        assertEquals(new Loudness(10, 150), Loudness.of(1.5f, 10, true));
        assertEquals(new Loudness(10, 200), Loudness.of(7, 10, true));
        assertEquals(new Loudness(10, 100), Loudness.of(1.5f, 10, false));
        assertEquals(new Loudness(0, 100), Loudness.of(-1, 10, true));
        assertEquals(1.5f, new Loudness(10, 150).level(10), .001);
        assertEquals(.3f, new Loudness(3, 150).level(10), .001);
    }
}

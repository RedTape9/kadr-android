package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;

import java.util.*;

public class PlaybackPreferencesTest {
    private final Settings settings = new Settings(new MemorySettings(new HashMap<>()));
    private final Map<String, VideoChoices> saved = new HashMap<>();
    private final Remembered remembered =
            new Remembered(
                    new Remembered.Store() {
                        public void remember(String uri, VideoChoices choices) {
                            if (choices.equals(VideoChoices.NONE)) saved.remove(uri);
                            else saved.put(uri, choices);
                        }

                        public void forgetChoices() {
                            saved.clear();
                        }
                    });
    private final Target target = new Target();
    private PlaybackPreferences preferences;

    private static final class Target implements PlaybackPreferences.Target {
        boolean open = true;
        float speed;
        Aspect scale;
        int audio = 1, subtitle = Track.NONE;
        long audioDelay, subtitleDelay;
        Set<Integer> tracks = new HashSet<>(List.of(1, 2, Track.NONE, 3));

        public void speed(float value) {
            speed = value;
        }

        public void scale(Aspect value) {
            scale = value;
        }

        public boolean audioTrack(int id) {
            if (tracks.contains(id)) audio = id;
            return tracks.contains(id);
        }

        public boolean subtitleTrack(int id) {
            if (tracks.contains(id)) subtitle = id;
            return tracks.contains(id);
        }

        public boolean audioDelay(long millis) {
            audioDelay = millis;
            return open;
        }

        public boolean subtitleDelay(long millis) {
            subtitleDelay = millis;
            return open;
        }
    }

    @Before
    public void restart() {
        preferences = new PlaybackPreferences(settings, remembered, target);
    }

    private void open(String uri) {
        target.audio = 1;
        target.subtitle = Track.NONE;
        target.audioDelay = target.subtitleDelay = 0;
        preferences.opening(uri);
        preferences.playing();
    }

    @Test
    public void newVideosUseTheDefaults() {
        settings.set(Preferences.SPEED, 1.5f);
        settings.set(Preferences.SCALE, Aspect.CROP);
        settings.set(Preferences.HARDWARE, false);
        open("a");
        assertEquals(1.5f, target.speed, 0);
        assertEquals(Aspect.CROP, target.scale);
        assertFalse(preferences.hardware());
        assertTrue(saved.isEmpty());
    }

    @Test
    public void eachVideoKeepsItsOwnChoices() {
        open("a");
        preferences.chooseSpeed(2);
        preferences.chooseScale(Aspect.RATIO_16_9);
        preferences.chooseAudioTrack(2);
        preferences.chooseSubtitleTrack(3);
        preferences.chooseAudioDelay(150);
        preferences.chooseSubtitleDelay(-50);
        assertEquals(new VideoChoices(2, 3, 150, -50, Aspect.RATIO_16_9, 2f), saved.get("a"));
        restart();
        open("b");
        assertEquals(1, target.speed, 0);
        assertEquals(1, target.audio);
        open("a");
        assertEquals(2, target.speed, 0);
        assertEquals(Aspect.RATIO_16_9, target.scale);
        assertEquals(2, target.audio);
        assertEquals(3, target.subtitle);
        assertEquals(150, target.audioDelay);
        assertEquals(-50, target.subtitleDelay);
        assertEquals(Set.of("a"), saved.keySet());
    }

    @Test
    public void choiceContinuesThroughTheQueueWithoutBeingStoredForOthers() {
        open("a");
        preferences.chooseSpeed(1.5f);
        open("b");
        assertEquals(1.5f, target.speed, 0);
        assertEquals(Set.of("a"), saved.keySet());
    }

    @Test
    public void nothingIsRememberedOrRestoredWhenSwitchedOff() {
        open("a");
        preferences.chooseSpeed(2);
        settings.set(Preferences.REMEMBER, false);
        preferences.chooseAudioTrack(2);
        assertNull(saved.get("a").audio());
        restart();
        open("a");
        assertEquals(1, target.speed, 0);
        preferences.chooseSpeed(3);
        open("b");
        assertEquals(3, target.speed, 0);
        assertEquals(2, saved.get("a").speed(), 0);
    }

    @Test
    public void waitsForTracksThatAppearLate() {
        remembered.load(Map.of("a", new VideoChoices(4, 3, 0, 0, null, null)));
        open("a");
        assertEquals(1, target.audio);
        assertEquals(3, target.subtitle);
        target.tracks.add(4);
        preferences.playing();
        assertEquals(4, target.audio);
    }

    @Test
    public void givesUpOnMissingTracksAndNeverOverridesANewChoice() {
        remembered.load(Map.of("a", new VideoChoices(4, 5, 0, 0, null, null)));
        open("a");
        preferences.chooseAudioTrack(2);
        target.tracks.add(4);
        preferences.playing();
        assertEquals(2, target.audio);
        for (int i = 0; i < 100; i++) preferences.playing();
        target.tracks.add(5);
        preferences.playing();
        assertEquals(Track.NONE, target.subtitle);
    }

    @Test
    public void restoresOnlyOncePerOpening() {
        remembered.load(Map.of("a", new VideoChoices(2, null, 70, 0, null, null)));
        open("a");
        target.audio = 1;
        target.audioDelay = 5;
        preferences.playing();
        assertEquals(1, target.audio);
        assertEquals(5, target.audioDelay);
    }

    @Test
    public void decoderChoiceLastsForTheSession() {
        open("a");
        preferences.chooseHardware(false);
        open("b");
        assertFalse(preferences.hardware());
        restart();
        open("b");
        assertTrue(preferences.hardware());
    }

    @Test
    public void reconnectingKeepsTheChoicesEvenIfNothingIsRemembered() {
        settings.set(Preferences.REMEMBER, false);
        open("a");
        preferences.chooseAudioTrack(2);
        preferences.chooseSubtitleDelay(100);
        open("a");
        assertEquals(2, target.audio);
        assertEquals(100, target.subtitleDelay);
        assertTrue(saved.isEmpty());
    }

    @Test
    public void rejectedDelayIsNotRemembered() {
        open("a");
        target.open = false;
        assertFalse(preferences.chooseAudioDelay(50));
        assertTrue(saved.isEmpty());
    }

    @Test
    public void rememberedChoicesCanBeForgotten() {
        open("a");
        preferences.chooseSpeed(2);
        open("b");
        preferences.chooseSpeed(3);
        remembered.forget("a");
        assertEquals(VideoChoices.NONE, remembered.get("a"));
        remembered.forgetAll();
        assertEquals(VideoChoices.NONE, remembered.get("b"));
        assertTrue(saved.isEmpty());
    }

    @Test
    public void delayOfTheDeviceComesOnTop() {
        open("a");
        preferences.deviceDelay(200);
        assertEquals(200, target.audioDelay);
        assertTrue(preferences.chooseAudioDelay(-50));
        assertEquals(150, target.audioDelay);
        assertEquals(-50, preferences.audioDelay());
        open("b");
        assertEquals(200, target.audioDelay);
        open("a");
        assertEquals(150, target.audioDelay);
        preferences.deviceDelay(0);
        assertEquals(-50, target.audioDelay);
    }
}

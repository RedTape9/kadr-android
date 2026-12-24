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
        boolean hardware;
        float speed;
        VideoScale scale;
        String audio = "a1", subtitle = "-1";
        long audioDelay, subtitleDelay;
        Set<String> tracks = new HashSet<>(List.of("a1", "a2", "-1", "s1"));

        public void hardware(boolean value) {
            hardware = value;
        }

        public void speed(float value) {
            speed = value;
        }

        public void scale(VideoScale value) {
            scale = value;
        }

        public boolean audioTrack(String id) {
            if (tracks.contains(id)) audio = id;
            return tracks.contains(id);
        }

        public boolean subtitleTrack(String id) {
            if (tracks.contains(id)) subtitle = id;
            return tracks.contains(id);
        }

        public void audioDelay(long millis) {
            audioDelay = millis;
        }

        public void subtitleDelay(long millis) {
            subtitleDelay = millis;
        }
    }

    @Before
    public void restart() {
        preferences = new PlaybackPreferences(settings, remembered, target);
    }

    private void open(String uri) {
        target.audio = "a1";
        target.subtitle = "-1";
        target.audioDelay = target.subtitleDelay = 0;
        preferences.opening(uri);
        preferences.playing();
    }

    @Test
    public void newVideosUseTheDefaults() {
        settings.set(Preferences.SPEED, 1.5f);
        settings.set(Preferences.SCALE, VideoScale.CROP);
        settings.set(Preferences.HARDWARE, false);
        open("a");
        assertEquals(1.5f, target.speed, 0);
        assertEquals(VideoScale.CROP, target.scale);
        assertFalse(target.hardware);
        assertTrue(saved.isEmpty());
    }

    @Test
    public void eachVideoKeepsItsOwnChoices() {
        open("a");
        preferences.chooseSpeed(2);
        preferences.chooseScale(VideoScale.WIDE);
        preferences.chooseAudioTrack("a2");
        preferences.chooseSubtitleTrack("s1");
        preferences.chooseAudioDelay(150);
        preferences.chooseSubtitleDelay(-50);
        assertEquals(new VideoChoices("a2", "s1", 150, -50, VideoScale.WIDE, 2f), saved.get("a"));
        restart();
        open("b");
        assertEquals(1, target.speed, 0);
        assertEquals("a1", target.audio);
        open("a");
        assertEquals(2, target.speed, 0);
        assertEquals(VideoScale.WIDE, target.scale);
        assertEquals("a2", target.audio);
        assertEquals("s1", target.subtitle);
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
        preferences.chooseAudioTrack("a2");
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
        remembered.load(Map.of("a", new VideoChoices("late", "s1", 0, 0, null, null)));
        open("a");
        assertEquals("a1", target.audio);
        assertEquals("s1", target.subtitle);
        target.tracks.add("late");
        preferences.playing();
        assertEquals("late", target.audio);
    }

    @Test
    public void givesUpOnMissingTracksAndNeverOverridesANewChoice() {
        remembered.load(Map.of("a", new VideoChoices("late", "gone", 0, 0, null, null)));
        open("a");
        preferences.chooseAudioTrack("a2");
        target.tracks.add("late");
        preferences.playing();
        assertEquals("a2", target.audio);
        for (int i = 0; i < 100; i++) preferences.playing();
        target.tracks.add("gone");
        preferences.playing();
        assertEquals("-1", target.subtitle);
    }

    @Test
    public void restoresOnlyOncePerOpening() {
        remembered.load(Map.of("a", new VideoChoices("a2", null, 70, 0, null, null)));
        open("a");
        target.audio = "a1";
        target.audioDelay = 5;
        preferences.playing();
        assertEquals("a1", target.audio);
        assertEquals(5, target.audioDelay);
    }

    @Test
    public void decoderChoiceLastsForTheSession() {
        open("a");
        preferences.chooseHardware(false);
        open("b");
        assertFalse(preferences.hardware());
        assertFalse(target.hardware);
        restart();
        open("b");
        assertTrue(target.hardware);
    }

    @Test
    public void newSurfaceGetsTheCurrentScale() {
        open("a");
        preferences.chooseScale(VideoScale.STRETCH);
        target.scale = null;
        preferences.attached();
        assertEquals(VideoScale.STRETCH, target.scale);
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
}

package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class EpisodeCardsTest {
    private static final String FOLDER =
            "content://files/tree/primary%3AShow/document/primary%3AShow%2F";
    private static final String ONE = FOLDER + "Show%20S01E01.mkv", TWO = FOLDER + "Show%20S01E02.mkv";
    private static final String TEN = FOLDER + "Show%20S01E10.mkv";
    private final PlayerRig rig = new PlayerRig();

    @Before
    public void fill() {
        rig.app.library.add(TEN, "Show S01E10.mkv");
        rig.app.library.add(TWO, "Show S01E02.mkv");
        rig.app.library.add(ONE, "Show S01E01.mkv");
    }

    @After
    public void close() {
        rig.close();
    }

    @Test
    public void folderIsQueuedUnlessItIsAPlaylist() {
        rig.play(ONE);
        assertEquals(List.of(ONE, TWO, TEN), rig.service.session.policy().queue());
        rig.close();
        rig.app.playlists.add("Mine", TEN);
        rig.app.playlists.add("Mine", ONE);
        rig.play(TEN, TEN, ONE);
        assertEquals(List.of(TEN, ONE), rig.service.session.policy().queue());
        rig.close();
        rig.app.settings.set(EpisodePreferences.FOLDER, false);
        rig.play(ONE);
        assertEquals(List.of(ONE), rig.service.session.policy().queue());
    }

    @Test
    public void nextEpisodeCanBeStartedOrCancelled() {
        rig.play(ONE);
        rig.engine.length = 600_000;
        rig.engine.time = 592_000;
        rig.pass(700);
        rig.click(R.string.next_now);
        rig.pass(700);
        assertEquals(TWO, rig.service.session.current());
        rig.engine.time = 592_000;
        rig.pass(700);
        rig.click(R.string.cancel);
        rig.pass(9000);
        assertEquals(TWO, rig.service.session.current());
        assertTrue(rig.service.session.ended());
    }

    @Test
    public void marksSetInOneEpisodeWorkInTheNextAndAreSaved() {
        rig.play(ONE);
        rig.engine.length = 600_000;
        rig.engine.time = 20_000;
        rig.pass(10);
        rig.service.pause();
        rig.click(R.string.more);
        rig.pick(R.string.marks);
        rig.click(R.string.marks_intro_start);
        rig.engine.time = 80_000;
        rig.click(R.string.marks_intro_end);
        assertTrue(rig.shows("01:20"));
        rig.screen.panel.close();
        rig.close();
        rig.play(TWO);
        rig.engine.length = 600_000;
        rig.engine.time = 30_000;
        rig.pass(700);
        rig.click(R.string.skip_intro);
        assertEquals(80_000, rig.engine.time, 1000);
    }

    @Test
    public void asksBeforeGoingOnIfWanted() {
        Resume.ASK.save(rig.app.settings);
        rig.app.library.progress(ONE, 65_000, 600_000);
        rig.play(ONE);
        assertTrue(rig.engine.loaded.isEmpty());
        assertTrue(rig.shows("Continue at 01:05?"));
        rig.click(R.string.resume_start);
        rig.pass(400);
        assertEquals(List.of(0L), rig.engine.offsets);
        assertFalse(rig.shows("Continue at 01:05?"));
    }
}

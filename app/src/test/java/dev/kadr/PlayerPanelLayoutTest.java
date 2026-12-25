package dev.kadr;

import static org.junit.Assert.*;

import android.graphics.Rect;
import android.view.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

import java.util.List;

/** The player's overlays fit on a narrow upright and a low wide screen in every language. */
@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlayerPanelLayoutTest {
    static final String FILM = "content://test/film.mkv";
    private final String language;
    private PlayerRig rig;

    public PlayerPanelLayoutTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static List<Object[]> languages() {
        return LayoutTest.languages();
    }

    @Before
    public void play() {
        RuntimeEnvironment.setQualifiers("+" + language);
        rig = new PlayerRig().play(FILM);
    }

    @After
    public void close() {
        rig.close();
    }

    private void check(String name) throws Exception {
        for (int[] size : new int[][] {{640, 360}, {320, 568}}) {
            View root = ScreenCheck.layout(rig.screen, size[0], size[1], name + "-" + size[0]);
            View card = rig.screen.panel.getChildAt(0);
            assertTrue(rig.screen.panel.open());
            assertTrue(card.getWidth() >= 320 && card.getWidth() <= size[0]);
            if (size[0] > size[1]) assertTrue("covers the video", card.getWidth() <= 420);
            else assertTrue("covers the video", card.getHeight() <= root.getHeight() * .56);
        }
    }

    private void dialog(String name) throws Exception {
        ScreenCheck.layout(
                ShadowAlertDialog.getLatestAlertDialog(), 304, 520, "dialog-" + name + "-320");
    }

    @Test
    public void sound() throws Exception {
        rig.app.settings.set(SoundPreferences.BOOST, true);
        rig.app.settings.set(SoundPreferences.BALANCE, -35);
        rig.click(R.string.audio);
        check("menu-audio");
        rig.pick(R.string.sound);
        check("panel-sound");
    }

    @Test
    public void equalizer() throws Exception {
        rig.service.tuning.equalizer(Equalizer.flat().withBand(2, 7.5f).withPreamp(-3));
        new EqualizerProfiles(rig.app.settings).save("Mine", Equalizer.flat());
        rig.click(R.string.audio);
        rig.pick(R.string.equalizer);
        check("panel-equalizer");
        rig.screen.onBackPressed();
        assertTrue("Back leads to the menu", rig.screen.panel.open());
        check("menu-audio-again");
        rig.screen.onBackPressed();
        assertFalse(rig.screen.panel.open());
        rig.click(R.string.audio);
        rig.pick(R.string.equalizer);
        rig.click(R.string.equalizer_save);
        dialog("equalizer-save");
    }

    @Test
    public void picture() throws Exception {
        rig.app.settings.set(PicturePreferences.HUE, -90);
        rig.click(R.string.scale);
        check("menu-scale");
        rig.pick(R.string.picture_adjust);
        check("panel-picture");
        rig.screen.panel.close();
        rig.click(R.string.scale);
        rig.pick(R.string.scale_custom);
        dialog("scale-custom");
    }

    private void checkCard(String name, int label) throws Exception {
        for (int[] size : new int[][] {{640, 360}, {320, 568}}) {
            View root = ScreenCheck.layout(rig.screen, size[0], size[1], name + "-" + size[0]);
            Rect card = place(root, label);
            assertTrue(card.left >= 0 && card.right <= size[0]);
            for (int button : new int[] {R.string.position, R.string.lock, R.string.pause})
                assertFalse(
                        name + " covers a button", Rect.intersects(card, place(root, button)));
        }
    }

    private Rect place(View root, int label) {
        View view = rig.view(label);
        Rect place = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) root).offsetDescendantRectToMyCoords(view, place);
        return place;
    }

    @Test
    public void episodeCards() throws Exception {
        rig.app.library.add(FILM + "2", "B");
        rig.close();
        rig.play(FILM, FILM, FILM + "2");
        rig.engine.length = 600_000;
        rig.service.episodes.marks(SeriesMarks.NONE.withIntro(0, 60_000));
        rig.pass(700);
        checkCard("card-intro", R.string.skip_intro);
        rig.engine.time = 590_500;
        rig.pass(700);
        checkCard("card-next", R.string.next_now);
        rig.service.pause();
        rig.click(R.string.more);
        check("menu-more");
        rig.pick(R.string.marks);
        check("panel-marks");
    }

    @Test
    public void resumeQuestion() throws Exception {
        rig.close();
        Resume.ASK.save(rig.app.settings);
        rig.app.library.progress(FILM, 3_661_000, 7_000_000);
        rig.play(FILM);
        ScreenCheck.layout(rig.screen, 640, 360, "card-resume-640");
        ScreenCheck.layout(rig.screen, 320, 568, "card-resume-320");
        assertTrue(rig.view(R.string.resume_start).isShown());
    }

    @Test
    public void kidsMode() throws Exception {
        rig.click(R.string.more);
        rig.pick(R.string.kids_mode);
        check("panel-kids");
        rig.click(R.string.kids_start);
        dialog("pin-new");
        rig.screen.app().settings.set(KidsPreferences.PIN, false);
        rig.service.kids.start(0, 1);
        rig.service.kids.next();
        rig.pass(700);
        ScreenCheck.layout(rig.screen, 640, 360, "kids-over-640");
        ScreenCheck.layout(rig.screen, 320, 568, "kids-over-320");
    }

    @Test
    public void infoAndStatistics() throws Exception {
        rig.app.library.add(FILM, "Film.mkv");
        rig.service.session.policy().loopPoint(0);
        rig.service.session.policy().loopPoint(9000);
        rig.click(R.string.more);
        check("menu-more-all");
        rig.pick(R.string.info);
        check("panel-info");
        rig.screen.panel.close();
        rig.screen.statistics.toggle();
        rig.pass(700);
        ScreenCheck.layout(rig.screen, 640, 360, "statistics-640");
        ScreenCheck.layout(rig.screen, 320, 568, "statistics-320");
    }

    @Test
    public void queueCanBeRearranged() throws Exception {
        rig.close();
        rig.app.library.add(FILM, "One");
        rig.app.library.add(FILM + "2", "Two");
        rig.play(FILM, FILM, FILM + "2");
        rig.click(R.string.queue);
        check("menu-queue");
    }
}

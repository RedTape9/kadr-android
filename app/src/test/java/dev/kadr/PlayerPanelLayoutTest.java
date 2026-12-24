package dev.kadr;

import static org.junit.Assert.*;

import android.view.View;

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
        dialog("audio");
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
        rig.click(R.string.equalizer_save);
        dialog("equalizer-save");
    }

    @Test
    public void picture() throws Exception {
        rig.app.settings.set(PicturePreferences.HUE, -90);
        rig.click(R.string.scale);
        dialog("scale");
        rig.pick(R.string.picture_adjust);
        check("panel-picture");
        rig.screen.panel.close();
        rig.click(R.string.scale);
        rig.pick(R.string.scale_custom);
        dialog("scale-custom");
    }
}

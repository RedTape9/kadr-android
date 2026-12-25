package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.media.*;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class SoundMenuTest {
    private static final String FILM = "content://test/film.mkv";
    private final PlayerRig rig = new PlayerRig();

    @Before
    public void play() {
        rig.play(FILM);
    }

    @After
    public void close() {
        rig.close();
    }

    private void open(int row) {
        rig.click(R.string.audio);
        rig.pick(row);
    }

    private void slide(String label, int progress) {
        SeekBar bar = (SeekBar) rig.views(label).stream()
                .filter(SeekBar.class::isInstance).findFirst().orElseThrow();
        KeyEvent right = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT);
        KeyEvent left = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT);
        bar.setKeyProgressIncrement(1);
        while (bar.getProgress() < progress) bar.onKeyDown(right.getKeyCode(), right);
        while (bar.getProgress() > progress) bar.onKeyDown(left.getKeyCode(), left);
    }

    @Test
    public void amplificationNeedsConsent() {
        open(R.string.sound);
        rig.click("Volume up to 200%");
        AlertDialog warning = ShadowAlertDialog.getLatestAlertDialog();
        warning.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        rig.pass(10);
        assertFalse(rig.app.settings.get(SoundPreferences.BOOST));
        rig.click("Volume up to 200%");
        ShadowAlertDialog.getLatestAlertDialog()
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .performClick();
        rig.pass(10);
        slide("Amplification", 10);
        assertEquals(150, rig.engine.volume());
    }

    @Test
    public void soundChangesWhilePlayingAndMonoReloads() {
        rig.engine.time = 20_000;
        open(R.string.sound);
        rig.click(R.string.night_mode);
        slide("Balance", 0);
        assertEquals(new Sound(true, -100), rig.engine.sound());
        assertEquals(1, rig.engine.loaded.size());
        rig.click(R.string.mono);
        assertTrue(rig.engine.processing().mono());
        assertEquals(2, rig.engine.loaded.size());
        assertEquals("keeps its place", 20_000, rig.engine.offsets.get(1), 1000);
    }

    @Test
    public void bandsReachTheEngineAndSurviveTheNextVideo() {
        open(R.string.equalizer);
        rig.click(R.string.equalizer);
        slide("1 kHz", 52);
        assertEquals(6, rig.engine.equalizer().bands().get(5), 0);
        assertTrue(rig.shows("Custom"));
        rig.close();
        rig.play(FILM);
        assertEquals(6, rig.engine.equalizer().bands().get(5), 0);
    }

    @Test
    public void ownProfilesCanBeSavedChosenAndDeleted() {
        rig.service.tuning.equalizer(Equalizer.flat().withBand(0, 9));
        open(R.string.equalizer);
        rig.click(R.string.equalizer_save);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        find((ViewGroup) dialog.getWindow().getDecorView()).setText("Cinema");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        rig.pass(10);
        assertTrue(rig.shows("Cinema"));
        rig.click(R.string.equalizer_delete);
        rig.pick("Cinema");
        rig.pass(10);
        assertTrue(rig.shows("Custom"));
    }

    private static EditText find(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof EditText edit) return edit;
            if (group.getChildAt(i) instanceof ViewGroup inner) {
                EditText edit = find(inner);
                if (edit != null) return edit;
            }
        }
        return null;
    }

    @Test
    public void bluetoothDevicesHaveTheirOwnDelay() {
        AudioDeviceInfo device =
                AudioDeviceInfoBuilder.newBuilder()
                        .setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
                        .build();
        ShadowAudioManager audio = shadowOf(rig.app.getSystemService(AudioManager.class));
        String name = device.getProductName().toString();
        new DeviceDelays(rig.app.settings).set(name, 200);
        audio.addOutputDevice(device, true);
        rig.pass(10);
        assertEquals(200, rig.engine.audioDelay());
        rig.service.preferences.chooseAudioDelay(-50);
        assertEquals(150, rig.engine.audioDelay());
        audio.removeOutputDevice(device, true);
        rig.pass(10);
        assertEquals(-50, rig.engine.audioDelay());
    }

    @Test
    public void backClosesThePanelOnly() {
        open(R.string.sound);
        assertTrue(rig.screen.panel.open());
        rig.screen.onBackPressed();
        assertEquals("The menu it came from", rig.text(R.string.audio), rig.title());
        rig.screen.onBackPressed();
        assertFalse(rig.screen.panel.open());
        assertFalse(rig.screen.isFinishing());
    }

    @Test
    public void tracksTellLanguageFormatAndChannels() {
        assertEquals(
                "German · Commentary · AC-3 · 5.1",
                Texts.track(rig.screen, track("Commentary - [German]", "ger", "A52 Audio", 6), 1)
                        .replaceAll("\\p{Cf}", ""));
        assertEquals(
                "Track 2 · 2.0",
                Texts.track(rig.screen, track("Track 2", "", "", 2), 2)
                        .replaceAll("\\p{Cf}", ""));
    }

    private static Track track(String name, String language, String codec, int channels) {
        return new Track(
                Track.Kind.AUDIO, 1, name, language, codec, 0, channels, 48000, 0, 0, 0);
    }
}

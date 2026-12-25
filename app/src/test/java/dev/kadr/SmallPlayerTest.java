package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.*;
import android.widget.FrameLayout;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SmallPlayerTest {
    private static final String A = "content://test/a.mkv", B = "content://test/b.mkv";
    private final PlayerRig rig = new PlayerRig();
    private ActivityController<LibraryActivity> library;

    @Before
    public void allowPictureInPicture() {
        shadowOf(rig.app.getPackageManager())
                .setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true);
        rig.app.library.add(A, "First");
        rig.app.library.add(B, "Second");
    }

    private List<String> buttons() {
        List<String> titles = new ArrayList<>();
        for (RemoteAction action : new SmallWindow(rig.screen).params().getActions())
            titles.add(action.getTitle().toString());
        return titles;
    }

    @Test
    public void windowHasTheShapeAndButtonsOfTheVideo() {
        rig.play(A);
        rig.engine.size = new PictureSize(1440, 1080);
        var params = new SmallWindow(rig.screen).params();
        assertEquals(4 / 3.0, params.getAspectRatio().doubleValue(), .001);
        assertTrue(params.isAutoEnterEnabled());
        assertTrue(params.isSeamlessResizeEnabled());
        assertEquals(
                List.of("Skip back 10 seconds", "Pause", "Skip forward 10 seconds"), buttons());
        rig.service.pause();
        assertFalse(new SmallWindow(rig.screen).params().isAutoEnterEnabled());
        rig.close();
        rig.play(A, A, B);
        assertEquals(List.of("Previous", "Pause", "Next"), buttons());
        rig.app.settings.set(Preferences.AUTO_PIP, false);
        assertFalse(new SmallWindow(rig.screen).params().isAutoEnterEnabled());
        rig.close();
    }

    @Test
    public void buttonsReachThePlayer() {
        rig.play(A);
        rig.engine.time = 30_000;
        rig.service.onStartCommand(new Intent().setAction("back"), 0, 1);
        assertEquals(20_000, rig.engine.time, 500);
        rig.service.onStartCommand(new Intent().setAction("forward"), 0, 2);
        assertEquals(30_000, rig.engine.time, 500);
        rig.close();
    }

    @Test
    @Config(sdk = 30)
    public void olderDevicesEnterWhenTheUserLeaves() {
        rig.play(A);
        rig.player.userLeaving();
        assertTrue(rig.screen.isInPictureInPictureMode());
        rig.close();
    }

    /** What the system does when the user goes back to the library. */
    private void back() {
        shadowOf(rig.screen).setIsTaskRoot(false);
        rig.player.pause();
        rig.screen.onBackPressed();
        library = Robolectric.buildActivity(LibraryActivity.class).setup();
        rig.player.stop().destroy();
        rig.pass(400);
    }

    private View bar() {
        ViewGroup content = library.get().findViewById(android.R.id.content);
        return content.getChildCount() < 2 ? null : content.getChildAt(1);
    }

    private View button(int label) {
        ArrayList<View> found = new ArrayList<>();
        bar().findViewsWithText(
                        found, rig.app.getString(label), View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return found.get(0);
    }

    @Test
    public void videoGoesOnBelowTheLibrary() throws Exception {
        rig.play(A);
        back();
        assertTrue(rig.engine.playing());
        assertNotNull(rig.engine.container);
        View root = library.get().findViewById(android.R.id.content);
        root.measure(
                View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(568, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 320, 568);
        assertEquals(568 - MiniPlayer.HEIGHT, ((ViewGroup) root).getChildAt(0).getBottom());
        assertEquals(568 - MiniPlayer.HEIGHT, bar().getTop());
        ScreenCheck.draw(bar(), "mini-player");
        button(R.string.pause).performClick();
        assertFalse(rig.engine.playing());
        button(R.string.play).performClick();

        ((ViewGroup) bar()).getChildAt(0).performClick();
        Intent next = shadowOf(library.get()).getNextStartedActivity();
        assertEquals("resume", next.getAction());
        FrameLayout small = (FrameLayout) rig.engine.container;
        library.pause();
        rig.open(next);
        library.stop();
        assertTrue(rig.engine.playing());
        assertNotSame(small, rig.engine.container);
        assertNotNull("the library must not take the picture away", rig.engine.container);
        assertEquals(1, rig.engine.loaded.size());
        rig.close();
    }

    @Test
    public void subtitlesOfFilesAreReadableBesideTheSmallPicture() throws Exception {
        rig.play(A);
        CaptionDeck.Source file =
                CaptionFiles.borrow(
                        rig.app,
                        "a.srt",
                        "",
                        "1\n00:00:00,000 --> 00:00:59,000\nGood morning,\nCaptain".getBytes("UTF-8"));
        rig.service.captions.add(rig.service.captions.video(), file);
        Views.until(() -> !rig.service.captions.text().isEmpty());
        back();
        ArrayList<View> found = new ArrayList<>();
        bar().findViewsWithText(found, "Captain", View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
        View root = library.get().findViewById(android.R.id.content);
        root.measure(
                View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(568, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 320, 568);
        ScreenCheck.draw(bar(), "mini-player-caption");
        rig.service.captions.choose(CaptionDeck.FIRST, null);
        rig.pass(400);
        assertEquals(View.GONE, found.get(0).getVisibility());
    }

    @Test
    public void leavingTheAppPausesUnlessSoundMayGoOn() {
        rig.play(A);
        back();
        library.pause().stop();
        assertFalse(rig.engine.playing());
        library.start().resume();
        rig.pass(400);
        assertNotNull(bar());
        rig.service.toggle();
        rig.app.settings.set(Preferences.BACKGROUND, true);
        library.pause().stop();
        assertTrue(rig.engine.playing());
    }

    @Test
    public void closingItStopsAndGivesTheRoomBack() {
        rig.play(A);
        back();
        button(R.string.close).performClick();
        assertFalse(rig.engine.playing());
        assertNull(bar());
        assertNull(rig.engine.container);
    }

    @Test
    public void switchedOffItStopsAsBefore() {
        rig.app.settings.set(Preferences.MINI_PLAYER, false);
        rig.play(A);
        back();
        assertFalse(rig.engine.playing());
        assertNull(bar());
    }
}

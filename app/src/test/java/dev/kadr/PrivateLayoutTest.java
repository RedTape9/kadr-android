package dev.kadr;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.view.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PrivateLayoutTest extends PrivacyTestBase {
    private final String language;

    public PrivateLayoutTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static List<Object[]> languages() {
        return LayoutTest.languages();
    }

    @Before
    public void open() {
        RuntimeEnvironment.setQualifiers("+" + language);
        prepare();
        app.privacy.unlock();
    }

    private void check(Screen screen, String name) throws Exception {
        ScreenCheck.layout(screen, 640, 360, name + "-640");
        ScreenCheck.layout(screen, 320, 568, name + "-320");
    }

    private AlertDialog dialog(String name) throws Exception {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        ScreenCheck.layout(dialog, 304, 520, "dialog-" + name + "-320");
        return dialog;
    }

    @Test
    public void areaAndItsQuestionsFit() throws Exception {
        PrivateActivity empty =
                Robolectric.buildActivity(PrivateActivity.class).setup().get();
        check(empty, "private-empty");
        app.privacy.videos.add(
                PrivateVideos.Entry.hidden("1", "content://a", "Hidden.mkv", 5_000_000));
        app.privacy.videos.add(
                PrivateVideos.Entry.sealed("2", "content://b", "Sealed.mkv", 9, new byte[32]));
        PrivateActivity screen =
                Robolectric.buildActivity(PrivateActivity.class).setup().get();
        check(screen, "private");
        ArrayList<View> more = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(
                        more,
                        screen.getString(R.string.more),
                        View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertEquals(2, more.size());
        for (int i = 0; i < 2; i++) {
            more.get(i).performClick();
            dialog("private-options-" + i);
        }
        ArrayList<View> add = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(
                        add, screen.getString(R.string.private_add), View.FIND_VIEWS_WITH_TEXT);
        add.get(0).performClick();
        AlertDialog where = dialog("private-add");
        where.getListView().performItemClick(null, 0, 0);
        AlertDialog which = ShadowAlertDialog.getLatestAlertDialog();
        which.getListView().performItemClick(null, 0, 0);
        which.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        await(() -> ShadowAlertDialog.getLatestAlertDialog() != which);
        dialog("private-how");
    }

    @Test
    public void unreadableAreaIsExplained() throws Exception {
        app.privacy.videos.add(PrivateVideos.Entry.hidden("1", "content://a", "A", 5));
        app.privacy = new Privacy(app, new MemorySecrets());
        app.privacy.load();
        app.privacy.unlock();
        check(Robolectric.buildActivity(PrivateActivity.class).setup().get(), "private-unreadable");
    }

    @Test
    public void lockScreenFits() throws Exception {
        app.pin.set("4711");
        app.settings.set(LockPreferences.APP, true);
        app.settings.set(LockPreferences.BIOMETRIC, false);
        app.lock = new AppLock(app);
        check(Robolectric.buildActivity(LockActivity.class).setup().get(), "lock");
        dialog("pin-enter");
    }
}

package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LibraryActivityTest {
    private LibraryActivity activity;

    @Before
    public void launch() {
        Startup.finish(RuntimeEnvironment.getApplication());
        activity = Robolectric.buildActivity(LibraryActivity.class).setup().get();
    }

    private View find(View view, String label) {
        if (label.equals(view.getContentDescription())
                || (view instanceof TextView text && label.contentEquals(text.getText())))
            return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), label);
                if (result != null) return result;
            }
        }
        return null;
    }

    private View button(int id) {
        String label = activity.getString(id);
        View target = find(activity.getWindow().getDecorView(), label);
        assertNotNull(label, target);
        return target;
    }

    @Test
    public void opensMultipleDocumentsWithoutBroadStoragePermission() {
        button(R.string.open_video).performClick();
        Intent picker = shadowOf(activity).getNextStartedActivity();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
        assertTrue(picker.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
        assertEquals("*/*", picker.getType());
    }

    @Test
    public void favoritesHaveTheirOwnEmptyState() {
        button(R.string.favorites).performClick();
        button(R.string.favorites_empty);
    }

    @Test
    public void supportsAddingDirectory() {
        button(R.string.add_folder).performClick();
        assertEquals(
                Intent.ACTION_OPEN_DOCUMENT_TREE,
                shadowOf(activity).getNextStartedActivity().getAction());
    }

    @Test
    public void playlistActionExplainsHowToStart() {
        button(R.string.playlists).performClick();
        assertNotNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
    }
}

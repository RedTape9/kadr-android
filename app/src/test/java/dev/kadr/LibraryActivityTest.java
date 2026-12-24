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

    private View button(String label) {
        View target = find(activity.getWindow().getDecorView(), label);
        assertNotNull(label, target);
        return target;
    }

    @Test
    public void opensMultipleDocumentsWithoutBroadStoragePermission() {
        button("Открыть видео").performClick();
        Intent picker = shadowOf(activity).getNextStartedActivity();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
        assertTrue(picker.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
        assertEquals("*/*", picker.getType());
    }

    @Test
    public void favoritesHaveTheirOwnEmptyState() {
        button("Избранное").performClick();
        button("Пока нет избранного");
    }

    @Test
    public void supportsAddingDirectory() {
        button("Добавить папку").performClick();
        assertEquals(
                Intent.ACTION_OPEN_DOCUMENT_TREE,
                shadowOf(activity).getNextStartedActivity().getAction());
    }

    @Test
    public void playlistActionExplainsHowToStart() {
        button("Плейлисты").performClick();
        assertNotNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
    }
}

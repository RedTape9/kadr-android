package dev.kadr;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class TextsTest {
    private final Context context = RuntimeEnvironment.getApplication();

    private Video video(String uri, String title) {
        return new Video(uri, title, 0, 0, false, List.of(), 1);
    }

    @Test
    public void numbersFollowEnglish() {
        assertEquals("0.25×", Texts.speed(context, .25f));
        assertEquals("1×", Texts.speed(context, 1));
        assertEquals("2.35∶1", Texts.ratio(context, 2.35));
        assertEquals("50%", Texts.percent(context, .5f));
        assertEquals("−1,500\u00a0ms", Texts.milliseconds(context, -1500));
    }

    @Test
    @Config(qualifiers = "de")
    public void numbersFollowGerman() {
        assertEquals("0,25×", Texts.speed(context, .25f));
        assertEquals("2,35∶1", Texts.ratio(context, 2.35));
        assertEquals("50\u00a0%", Texts.percent(context, .5f));
        assertEquals("+1.500\u00a0ms", Texts.milliseconds(context, 1500));
    }

    @Test
    @Config(qualifiers = "ru")
    public void numbersFollowRussian() {
        assertEquals("0,25×", Texts.speed(context, .25f));
        assertEquals("−100\u00a0мс", Texts.milliseconds(context, -100));
        assertEquals("0\u00a0мс", Texts.milliseconds(context, 0));
    }

    @Test
    @Config(qualifiers = "de")
    public void untitledVideosAreNamedWhenShown() {
        assertEquals("Video", Texts.title(context, video("content://a", "")));
        assertEquals("Stream", Texts.title(context, video("https://a.example/", " ")));
        assertEquals("Video", Texts.title(context, null));
        assertEquals("Видео", Texts.title(context, video("content://a", "Видео")));
    }

    @Test
    @Config(qualifiers = "ru")
    public void untitledVideosFollowTheLanguage() {
        assertEquals("Видео", Texts.title(context, video("content://a", "")));
        assertEquals("Поток", Texts.title(context, video("rtsp://a.example/", "")));
    }
}

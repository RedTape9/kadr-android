package dev.kadr;

import java.util.Arrays;

/** Which subtitles appear by themselves. */
public final class CaptionPreferences {
    /** Tags in order, separated by commas; empty leaves the choice to the file. */
    public static final Setting<String> AUDIO_LANGUAGES = Setting.text("audio_languages", "", 60);

    /** The same for subtitles; empty stands for the language of the app. */
    public static final Setting<String> LANGUAGES = Setting.text("subtitle_languages", "", 60);

    public static final Setting.Choice<TrackRule.Mode> MODE =
            Setting.choice(
                    "subtitle_mode", Arrays.asList(TrackRule.Mode.values()), TrackRule.Mode.FOREIGN);

    /** One of {@link TextEncoding#NAMES}. */
    public static final Setting.Choice<String> ENCODING =
            Setting.choice("subtitle_encoding", TextEncoding.NAMES, "");

    /** Whether files with a look of their own keep it. */
    public static final Setting<Boolean> ORIGINAL = Setting.toggle("subtitle_original", true);

    private CaptionPreferences() {}
}

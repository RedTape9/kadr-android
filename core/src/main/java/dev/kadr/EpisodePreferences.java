package dev.kadr;

/** How one episode leads to the next. */
public final class EpisodePreferences {
    private EpisodePreferences() {}

    /** Queues the other videos of the folder. */
    public static final Setting<Boolean> FOLDER = Setting.toggle("queue_folder", true);

    /** Shows a countdown before the next video starts. */
    public static final Setting<Boolean> ANNOUNCE = Setting.toggle("announce_next", true);

    /** Skips intros without being asked. */
    public static final Setting<Boolean> SKIP_INTRO = Setting.toggle("skip_intro", false);

    /** Asks before going on in a video; only matters while {@link Preferences#RESUME} is on. */
    public static final Setting<Boolean> ASK = Setting.toggle("resume_ask", false);
}

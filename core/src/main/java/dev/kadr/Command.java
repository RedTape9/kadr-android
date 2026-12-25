package dev.kadr;

/** What a key can do. The names are stored, so they must not change. */
public enum Command {
    TOGGLE,
    PLAY,
    PAUSE,
    STOP,
    REWIND,
    FORWARD,
    PREVIOUS,
    NEXT,
    SLOWER,
    FASTER,
    CHANNEL_UP,
    CHANNEL_DOWN,
    LAST_CHANNEL,
    /** The channels, or the queue of a video. */
    LIST,
    GUIDE,
    INFO,
    SUBTITLES,
    AUDIO,
    PICTURE,
    MENU,
    SMALL_WINDOW,
    SEARCH,
    HELP;

    /** Whether holding the key repeats it. */
    public boolean repeats() {
        return switch (this) {
            case REWIND, FORWARD, SLOWER, FASTER, CHANNEL_UP, CHANNEL_DOWN -> true;
            default -> false;
        };
    }
}

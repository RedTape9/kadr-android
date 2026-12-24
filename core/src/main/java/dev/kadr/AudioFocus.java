package dev.kadr;

/** Remembers why playback went quiet, so that only the system's own interruptions are undone. */
public final class AudioFocus {
    public enum Change {
        GAINED,
        LOST,
        LOST_BRIEFLY,
        LOST_CAN_DUCK
    }

    public enum Action {
        NOTHING,
        PAUSE,
        RESUME
    }

    private boolean interrupted, ducked;

    /**
     * @param active whether playback is running or about to
     */
    public Action change(Change change, boolean active) {
        ducked = change == Change.LOST_CAN_DUCK;
        switch (change) {
            case LOST_BRIEFLY -> {
                interrupted |= active;
                return active ? Action.PAUSE : Action.NOTHING;
            }
            case LOST -> {
                interrupted = false;
                return active ? Action.PAUSE : Action.NOTHING;
            }
            default -> {
                boolean resume = interrupted && !active;
                interrupted = false;
                return resume ? Action.RESUME : Action.NOTHING;
            }
        }
    }

    /** The person paused, started or changed something, which overrides any interruption. */
    public void clear() {
        interrupted = false;
    }

    /** A new request was granted, so no other app is waiting for silence. */
    public void granted() {
        interrupted = ducked = false;
    }

    public boolean interrupted() {
        return interrupted;
    }

    public boolean ducked() {
        return ducked;
    }
}

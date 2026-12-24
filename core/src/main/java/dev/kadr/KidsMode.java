package dev.kadr;

/** Lets children watch for a while without changing anything. */
public final class KidsMode implements Session.Allowance {
    private boolean active;
    private long left, last;
    private boolean timed, counted, expired;
    private int episodes;

    /**
     * @param minutes of watching, 0 for no limit
     * @param episodes including the current one, 0 for no limit
     */
    public void start(int minutes, int episodes) {
        active = true;
        expired = false;
        timed = minutes > 0;
        left = minutes * 60_000L;
        counted = episodes > 0;
        this.episodes = episodes;
        last = -1;
    }

    public void stop() {
        active = expired = false;
    }

    public boolean active() {
        return active;
    }

    /** Whether the time is up or all episodes are over. */
    @Override
    public boolean expired() {
        return active && expired;
    }

    /** Rounded up; -1 without a limit. */
    public int minutesLeft() {
        return timed ? (int) ((left + 59_999) / 60_000) : -1;
    }

    @Override
    public void tick(boolean playing, long now) {
        if (active && timed && playing && last >= 0) left -= now - last;
        last = playing ? now : -1;
        if (active && timed && left <= 0) expired = true;
    }

    @Override
    public boolean next() {
        if (!active || !counted) return !expired();
        if (--episodes <= 0) expired = true;
        return !expired;
    }
}

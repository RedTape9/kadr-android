package dev.kadr;

import java.util.List;

/**
 * A running or finished recording. It keeps names only, so it outlives its source.
 *
 * @param start of the programme
 * @param begun when recording started
 * @param until when recording stops
 * @param failure name of an {@link dev.kadr.iptv.IptvException.Reason}, or null
 * @param parts addresses of the files in order; more than one if the connection was lost
 */
record Recording(
        long id,
        long source,
        String key,
        String channel,
        String title,
        long start,
        long stop,
        long begun,
        long until,
        RecordingPlan plan,
        State state,
        String failure,
        List<String> parts) {
    /** For {@link Parental#hides}. */
    String name() {
        return "recording:" + id;
    }

    /** Names are stored. */
    enum State {
        RUNNING,
        DONE,
        /** Nothing was recorded. */
        FAILED
    }

    /**
     * A series to record.
     *
     * @param key of the channel, or empty for any
     * @param repeats whether to record episodes again
     */
    record Rule(
            long id,
            long source,
            String key,
            String channel,
            String title,
            boolean repeats,
            RecordingPlan plan) {}
}

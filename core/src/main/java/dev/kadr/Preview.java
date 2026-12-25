package dev.kadr;

import java.util.Locale;

/** Rules for the pictures shown while the timeline is dragged. */
public final class Preview {
    /** Different pictures per video. */
    static final int MOST = 200;
    private static final long FINEST = 1000;

    private Preview() {}

    /** The time whose picture stands for the given one, so that few have to be read. */
    public static long slot(long time, long length) {
        long step = Math.max(FINEST, (length + MOST - 1) / MOST);
        return Playback.clamp(time, length) / step * step;
    }

    /** Whether Android can read single pictures without disturbing the stream. */
    public static boolean possible(String uri, long length, boolean seekable) {
        if (length <= 0 || !seekable) return false;
        String address = uri.toLowerCase(Locale.ROOT);
        if (address.startsWith("content://")) return true;
        boolean web = address.startsWith("http://") || address.startsWith("https://");
        return web && !address.matches("[^?#]*\\.(m3u8?|mpd)([?#].*)?");
    }

    /** The left edge of a preview centred on the finger. */
    public static int left(int finger, int width, int screen) {
        return Math.max(0, Math.min(screen - width, finger - width / 2));
    }
}

package dev.kadr;

import java.io.*;
import java.util.*;

public final class Controls {
    private Controls() {}

    public static void copySubtitle(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int total = 0;
        for (int count; (count = in.read(buffer)) != -1; ) {
            total += count;
            if (total > 8 * 1024 * 1024) throw new IOException("Subtitle exceeds 8 MiB");
            out.write(buffer, 0, count);
        }
    }

    public static String suffix(String name) {
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return Arrays.asList("ass", "ssa", "sub", "vtt", "smi", "srt", "ttml").contains(ext)
                ? "." + ext
                : ".srt";
    }

    public static long scrub(long time, float delta, long duration) {
        return Playback.clamp(time + Math.round(delta * 120000), duration);
    }

    /** Whether a touch keeps clear of the edges, where swipes belong to the system. */
    public static boolean inside(
            float x, float y, int width, int height, int left, int top, int right, int bottom) {
        return x >= left && y >= top && x < width - right && y < height - bottom;
    }

    /** -1 for the left part of the screen, 1 for the right and 0 for the middle. */
    public static int side(float x, int width) {
        return x < width * .35f ? -1 : x > width * .65f ? 1 : 0;
    }

    public static float level(float start, float delta) {
        return Math.max(0, Math.min(1, start + delta));
    }
}

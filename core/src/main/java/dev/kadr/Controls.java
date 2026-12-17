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

    public static float level(float start, float delta) {
        return Math.max(0, Math.min(1, start + delta));
    }
}

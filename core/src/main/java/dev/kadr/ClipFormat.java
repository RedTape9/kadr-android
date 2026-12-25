package dev.kadr;

import java.util.*;

/**
 * What Android can copy into a new file without encoding it again.
 *
 * @param tracks indexes of those that fit
 * @param silent whether sound had to be left out completely
 */
public record ClipFormat(Container container, List<Integer> tracks, boolean silent) {
    public enum Container {
        MP4,
        WEBM
    }

    private static final Set<String> MP4 =
            new HashSet<>(
                    Arrays.asList(
                            "video/avc", "video/hevc", "video/mp4v-es", "video/3gpp",
                            "audio/mp4a-latm", "audio/3gpp", "audio/amr-wb"));
    private static final Set<String> WEBM =
            new HashSet<>(
                    Arrays.asList(
                            "video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9", "audio/vorbis",
                            "audio/opus"));

    /**
     * @param mimes the types of all tracks
     * @return null if the video fits nowhere
     */
    public static ClipFormat of(List<String> mimes) {
        ClipFormat mp4 = of(Container.MP4, MP4, mimes);
        return mp4 != null ? mp4 : of(Container.WEBM, WEBM, mimes);
    }

    private static ClipFormat of(Container container, Set<String> accepted, List<String> mimes) {
        List<Integer> tracks = new ArrayList<>();
        boolean video = false, sound = false, hadSound = false;
        for (int i = 0; i < mimes.size(); i++) {
            String mime = mimes.get(i);
            boolean fits = accepted.contains(mime);
            hadSound |= mime.startsWith("audio/");
            sound |= fits && mime.startsWith("audio/");
            // Android writes one video track per file.
            boolean second = video && mime.startsWith("video/");
            if (!fits || second) continue;
            video |= mime.startsWith("video/");
            tracks.add(i);
        }
        return video
                ? new ClipFormat(container, Collections.unmodifiableList(tracks), hadSound && !sound)
                : null;
    }
}

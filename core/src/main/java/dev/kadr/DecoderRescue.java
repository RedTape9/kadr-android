package dev.kadr;

/** Notices when the hardware cannot cope with a video and has it decoded in software instead. */
public final class DecoderRescue {
    /** So long a working decoder never needs for its first picture. In milliseconds. */
    static final long BLIND = 8000;

    private String rescued;
    private long since = -1;

    /** Whether this video has to be decoded in software. */
    public boolean software(String uri) {
        return uri != null && uri.equals(rescued);
    }

    /** Another video was chosen, or another decoder. */
    public void forget(String uri) {
        if (!software(uri)) rescued = null;
        since = -1;
    }

    /**
     * The video could not be played.
     *
     * @param hardware whether the hardware was used and software is allowed
     * @return whether to try again, which happens once per video
     */
    public boolean failed(String uri, Failure cause, boolean hardware) {
        if (cause != Failure.FORMAT) return false;
        return rescue(uri, hardware);
    }

    /**
     * Call regularly.
     *
     * @param visible whether there should be a picture: a video track is on, it is playing, and
     *     there is somewhere to show it
     * @param pictures shown so far
     * @return whether to open the video again, because there is only sound
     */
    public boolean blind(String uri, boolean visible, int pictures, boolean hardware, long now) {
        if (!visible || pictures > 0 || !hardware) {
            since = -1;
            return false;
        }
        if (since < 0) since = now;
        return now - since >= BLIND && rescue(uri, true);
    }

    private boolean rescue(String uri, boolean hardware) {
        if (!hardware || uri == null || software(uri)) return false;
        rescued = uri;
        since = -1;
        return true;
    }
}

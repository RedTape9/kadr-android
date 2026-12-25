package dev.kadr;

/** Notices when the hardware cannot cope with a video and has it decoded in software instead. */
public final class DecoderRescue {
    /** So long a working decoder never needs for its first picture. In milliseconds. */
    static final long BLIND = 8000;

    /** After standing still for so long the stream is to blame, not the decoder. */
    static final long STILL = 2000;

    private String rescued;
    private long since = -1, position, moved;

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
     * @param position in the video; it only moves on while data arrives
     * @return whether to open the video again, because there is only sound
     */
    public boolean blind(
            String uri, boolean visible, int pictures, long position, boolean hardware, long now) {
        if (!visible || pictures > 0 || !hardware) {
            since = -1;
            return false;
        }
        if (since < 0 || position != this.position) moved = now;
        this.position = position;
        if (since < 0 || now - moved > STILL) since = now;
        return now - since >= BLIND && rescue(uri, true);
    }

    private boolean rescue(String uri, boolean hardware) {
        if (!hardware || uri == null || software(uri)) return false;
        rescued = uri;
        since = -1;
        return true;
    }
}

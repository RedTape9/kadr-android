package dev.kadr;

/** Why a source cannot be played. */
public enum Failure {
    NETWORK,
    DENIED,
    NOT_FOUND,
    FORMAT,
    /** The engine cannot speak the protocol of the address. */
    PROTOCOL,
    AUDIO_BUSY,
    /** Another device does not know the format or cannot get the video. */
    REMOTE_FORMAT,
    /** Another device has stopped or is silent. */
    REMOTE_LOST;

    /** Reads an HTTP status after the engine gave up on the same address. */
    public static Failure fromStatus(int status) {
        return switch (status) {
            case 401, 402, 403, 407, 451 -> DENIED;
            case 404, 410 -> NOT_FOUND;
            default -> status >= 200 && status < 300 ? FORMAT : NETWORK;
        };
    }
}

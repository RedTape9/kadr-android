package dev.kadr.iptv;

import java.io.IOException;

/** A failure with a reason to show. It never contains an address, which may hold credentials. */
public final class IptvException extends IOException {
    public enum Reason {
        CANCELLED,
        /** Not a web address, or with a scheme that is not allowed. */
        INVALID_ADDRESS,
        /** Server not found, connection refused or lost. */
        UNREACHABLE,
        TIMEOUT,
        /** The server answered with an error, see {@link #status}. */
        SERVER_ERROR,
        /** Wrong user name or password, or access denied. */
        UNAUTHORIZED,
        /** The account exists but has expired. */
        EXPIRED,
        /** The account exists but is blocked or disabled. */
        BLOCKED,
        TOO_LARGE,
        /** Not of the expected format, such as an error page instead of a list. */
        WRONG_FORMAT,
        /** An HLS stream rather than a list: play the address itself. */
        SINGLE_STREAM,
        /** Of the right format but without any usable entry. */
        EMPTY,
        /** Cut off or damaged beyond repair. */
        DAMAGED,
        /** Encrypted by a system that only lets licensed players watch. */
        PROTECTED,
        /** Picture and sound come separately, so one file cannot hold both. */
        SEPARATE_SOUND,
        /** The device could not store the data. */
        STORAGE
    }

    private final Reason reason;
    private final int status;

    public IptvException(Reason reason) {
        this(reason, 0);
    }

    public IptvException(Reason reason, int status) {
        super(status == 0 ? reason.name() : reason.name() + " " + status);
        this.reason = reason;
        this.status = status;
    }

    public Reason reason() {
        return reason;
    }

    /** HTTP status, or 0. */
    public int status() {
        return status;
    }
}

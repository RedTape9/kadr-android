package dev.kadr.sources;

import dev.kadr.iptv.IptvException;
import dev.kadr.iptv.Task;

import java.io.IOException;
import java.net.SocketTimeoutException;

import javax.net.ssl.SSLException;

/** A failure with a reason to show. It never contains an address, which may be private. */
public final class SourceException extends IOException {
    public enum Reason {
        CANCELLED,
        INVALID_ADDRESS,
        /** Server not found, connection refused or lost. */
        UNREACHABLE,
        TIMEOUT,
        /** The certificate is not trusted or does not belong to the server. */
        UNTRUSTED,
        UNAUTHORIZED,
        NOT_FOUND,
        SERVER_ERROR,
        /** Not the expected kind of server, or damaged data. */
        WRONG_FORMAT,
        TOO_LARGE,
        /** This kind of server cannot do that. */
        UNSUPPORTED,
        /** Encrypted by its owner, or not one file. */
        PROTECTED,
        NO_SPACE,
        /** The device could not store the data. */
        STORAGE
    }

    private final Reason reason;

    public SourceException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    /** Whether trying again later may help. */
    public boolean temporary() {
        return reason == Reason.UNREACHABLE || reason == Reason.TIMEOUT || reason == Reason.SERVER_ERROR;
    }

    static SourceException status(int status) {
        return new SourceException(
                switch (status) {
                    case 401, 403 -> Reason.UNAUTHORIZED;
                    case 404, 410 -> Reason.NOT_FOUND;
                    default -> Reason.SERVER_ERROR;
                });
    }

    /** Leaves out the message of the original, which often contains the address. */
    public static SourceException of(Exception failure, Task task) {
        if (task.cancelled()) return new SourceException(Reason.CANCELLED);
        if (failure instanceof SourceException known) return known;
        if (failure instanceof IptvException other)
            return new SourceException(
                    switch (other.reason()) {
                        case CANCELLED -> Reason.CANCELLED;
                        case INVALID_ADDRESS -> Reason.INVALID_ADDRESS;
                        case UNREACHABLE -> Reason.UNREACHABLE;
                        case TIMEOUT -> Reason.TIMEOUT;
                        case UNAUTHORIZED, EXPIRED, BLOCKED -> Reason.UNAUTHORIZED;
                        case SERVER_ERROR -> Reason.SERVER_ERROR;
                        case TOO_LARGE -> Reason.TOO_LARGE;
                        case STORAGE -> Reason.STORAGE;
                        default -> Reason.WRONG_FORMAT;
                    });
        if (failure instanceof SocketTimeoutException) return new SourceException(Reason.TIMEOUT);
        if (failure instanceof SSLException) return new SourceException(Reason.UNTRUSTED);
        if (failure instanceof IllegalArgumentException)
            return new SourceException(Reason.INVALID_ADDRESS);
        return new SourceException(Reason.UNREACHABLE);
    }
}

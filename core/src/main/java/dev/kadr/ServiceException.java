package dev.kadr;

import java.io.IOException;

/** An online service refused or could not be understood. Never contains addresses or keys. */
public final class ServiceException extends IOException {
    public enum Reason {
        /** The key of the application is missing or wrong. */
        KEY,
        /** The user has to sign in again. */
        LOGIN,
        /** Too many requests or the daily limit is used up. */
        LIMIT,
        NOT_FOUND,
        SERVER
    }

    public final Reason reason;

    public ServiceException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }
}

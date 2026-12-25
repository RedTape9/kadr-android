package dev.kadr;

/** A backup cannot be read. */
public final class BackupException extends Exception {
    public enum Reason {
        DAMAGED,
        /** Written by a later version of the app. */
        NEWER,
        PASSWORD
    }

    public final Reason reason;

    BackupException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }
}

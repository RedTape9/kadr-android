package dev.kadr;

/**
 * One area of the app that takes part in backups. Data consists of the types {@link Json} knows.
 * Reading has to accept what every earlier version of the part has written.
 */
public interface BackupPart {
    /** Is stored, so it must not change. */
    String name();

    /** Everything that may be written without protection. */
    Object save();

    /** Logins and other secrets, which are only ever written encrypted; null without any. */
    Object saveSecrets();

    /**
     * How many entries a backup contains.
     *
     * @param data from {@link #save}, may be damaged
     * @param secrets from {@link #saveSecrets}; null if there are none or they stay locked
     */
    int count(Object data, Object secrets);

    /**
     * @param replace whether the present entries give way instead of being completed
     */
    void restore(Object data, Object secrets, boolean replace);
}

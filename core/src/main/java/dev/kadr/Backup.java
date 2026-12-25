package dev.kadr;

import java.util.*;

/**
 * A backup file. It holds independent parts, so later versions can add some; a part this version
 * does not know is left out when restoring.
 */
public final class Backup {
    /** Only raised if older versions of the app could misunderstand the file. */
    private static final int VERSION = 1;

    private static final String FORMAT = "kadr-backup";
    private final long created;
    private final Map<?, ?> parts, sealed;
    private Map<?, ?> secrets = Map.of();

    private Backup(long created, Map<?, ?> parts, Map<?, ?> sealed) {
        this.created = created;
        this.parts = parts;
        this.sealed = sealed;
    }

    /** What is taken from the app at once; writing it can happen elsewhere. */
    public record Content(Map<String, Object> parts, Map<String, Object> secrets, long created) {
        /**
         * @param password null leaves out all secrets
         */
        public String write(char[] password) {
            Map<String, Object> file = new LinkedHashMap<>();
            file.put("format", FORMAT);
            file.put("version", (long) VERSION);
            file.put("created", created);
            file.put("parts", parts);
            if (password != null && !secrets.isEmpty())
                file.put("secrets", Sealed.seal(Json.write(secrets), password, FORMAT));
            return Json.write(file);
        }
    }

    public static Content collect(List<BackupPart> parts, long now) {
        Map<String, Object> open = new LinkedHashMap<>(), secret = new LinkedHashMap<>();
        for (BackupPart part : parts) {
            open.put(part.name(), part.save());
            Object hidden = part.saveSecrets();
            if (hidden != null) secret.put(part.name(), hidden);
        }
        return new Content(open, secret, now);
    }

    public static Backup read(String text) throws BackupException {
        try {
            Map<?, ?> file = Json.map(Json.read(text));
            long version = Json.number(file.get("version"));
            if (!FORMAT.equals(file.get("format")) || version < 1)
                throw new BackupException(BackupException.Reason.DAMAGED);
            if (version > VERSION) throw new BackupException(BackupException.Reason.NEWER);
            return new Backup(
                    Json.number(file.get("created")),
                    Json.map(file.get("parts")),
                    Json.map(file.get("secrets")));
        } catch (IllegalArgumentException damaged) {
            throw new BackupException(BackupException.Reason.DAMAGED);
        }
    }

    public long created() {
        return created;
    }

    /** Whether there are secrets that need a password. */
    public boolean locked() {
        return !sealed.isEmpty() && secrets.isEmpty();
    }

    /** Takes a moment, because guessing passwords shall be slow. */
    public void unlock(char[] password) throws BackupException {
        try {
            secrets = Json.map(Json.read(Sealed.open(sealed, password, FORMAT)));
        } catch (IllegalArgumentException damaged) {
            throw new BackupException(BackupException.Reason.DAMAGED);
        }
    }

    public int count(BackupPart part) {
        return part.count(parts.get(part.name()), secrets.get(part.name()));
    }

    public void restore(BackupPart part, boolean replace) {
        part.restore(parts.get(part.name()), secrets.get(part.name()), replace);
    }
}

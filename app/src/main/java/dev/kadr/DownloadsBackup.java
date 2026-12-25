package dev.kadr;

/** The download queue in backups, without the files themselves. */
final class DownloadsBackup implements BackupPart {
    private final Downloads downloads;
    private final NetworkArchive.Content content;

    /**
     * @param content from {@link Network#archive}
     */
    DownloadsBackup(Downloads downloads, NetworkArchive.Content content) {
        this.downloads = downloads;
        this.content = content;
    }

    public String name() {
        return "downloads";
    }

    public Object save() {
        return content.downloads();
    }

    public Object saveSecrets() {
        return null;
    }

    public int count(Object data, Object secrets) {
        return NetworkArchive.downloads(data);
    }

    public void restore(Object data, Object secrets, boolean replace) {
        downloads.restore(data, replace);
    }
}

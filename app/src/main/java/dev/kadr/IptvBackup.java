package dev.kadr;

/** TV sources in backups. The database is read before and written after, off the main thread. */
final class IptvBackup implements BackupPart {
    private final Iptv iptv;
    private final IptvArchive.Content content;

    /**
     * @param content from {@link Iptv#archive}; null if the part is only used for restoring
     */
    IptvBackup(Iptv iptv, IptvArchive.Content content) {
        this.iptv = iptv;
        this.content = content;
    }

    public String name() {
        return "iptv";
    }

    public Object save() {
        return content.open();
    }

    public Object saveSecrets() {
        return content.secrets();
    }

    public int count(Object data, Object secrets) {
        return IptvArchive.count(data);
    }

    public void restore(Object data, Object secrets, boolean replace) {
        iptv.restore(data, secrets, replace);
    }
}

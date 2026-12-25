package dev.kadr;

/** Saved servers in backups; their logins only go into the encrypted part. */
final class ServersBackup implements BackupPart {
    private final Network network;
    private final NetworkArchive.Content content;

    /**
     * @param content from {@link Network#archive}
     */
    ServersBackup(Network network, NetworkArchive.Content content) {
        this.network = network;
        this.content = content;
    }

    public String name() {
        return "servers";
    }

    public Object save() {
        return content.servers();
    }

    public Object saveSecrets() {
        return content.logins().isEmpty() ? null : content.logins();
    }

    public int count(Object data, Object secrets) {
        return NetworkArchive.servers(data).size();
    }

    public void restore(Object data, Object secrets, boolean replace) {
        network.restoreServers(data, secrets, replace);
    }
}

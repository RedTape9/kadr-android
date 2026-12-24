package dev.kadr;

/** Bluetooth devices play late, each by a time of its own. */
public final class DeviceDelays {
    public static final int LIMIT = 2000;
    private final Settings settings;

    public DeviceDelays(Settings settings) {
        this.settings = settings;
    }

    private static Setting.Range setting(String device) {
        // Backups only accept plain keys, so the hash keeps similar names apart.
        String plain = device.replaceAll("[^A-Za-z0-9]", "_");
        if (plain.length() > 30) plain = plain.substring(0, 30);
        String key = "audio_delay." + plain + "." + Integer.toHexString(device.hashCode());
        return Setting.range(key, -LIMIT, LIMIT, 10, 0);
    }

    /**
     * @param device its name, or null if the sound comes from the phone
     * @return milliseconds
     */
    public int get(String device) {
        return device == null ? 0 : settings.get(setting(device));
    }

    public void set(String device, int milliseconds) {
        settings.set(setting(device), milliseconds);
    }
}

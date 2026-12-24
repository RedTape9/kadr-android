package dev.kadr;

/** Bluetooth devices play late, each by a time of its own. */
public final class DeviceDelays {
    public static final int LIMIT = 2000;
    private final Settings settings;

    public DeviceDelays(Settings settings) {
        this.settings = settings;
    }

    private static Setting.Range setting(String device) {
        return Setting.range("audio_delay:" + device, -LIMIT, LIMIT, 10, 0);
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

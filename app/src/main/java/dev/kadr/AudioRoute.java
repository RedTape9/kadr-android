package dev.kadr;

import android.content.Context;
import android.media.*;
import android.os.*;

import java.util.function.Consumer;

/** Tells which Bluetooth device the sound goes to. */
final class AudioRoute extends AudioDeviceCallback {
    private final AudioManager audio;
    private final Consumer<String> changed;

    /**
     * @param changed gets the name of the device or null; also called right away
     */
    AudioRoute(Context context, Handler handler, Consumer<String> changed) {
        audio = context.getSystemService(AudioManager.class);
        this.changed = changed;
        audio.registerAudioDeviceCallback(this, handler);
        changed.accept(device());
    }

    void stop() {
        audio.unregisterAudioDeviceCallback(this);
    }

    @Override
    public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
        changed.accept(device());
    }

    @Override
    public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
        changed.accept(device());
    }

    /** Null unless sound goes to a Bluetooth device. */
    String device() {
        for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            boolean bluetooth =
                    switch (device.getType()) {
                        case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                                        AudioDeviceInfo.TYPE_HEARING_AID,
                                        AudioDeviceInfo.TYPE_BLE_HEADSET,
                                        AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                                true;
                        default -> false;
                    };
            if (bluetooth && device.getProductName().length() > 0)
                return device.getProductName().toString();
        }
        return null;
    }
}

package dev.kadr;

import android.app.ActivityManager;
import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.os.PowerManager;

import java.util.Locale;

/** Asks Android what this device is capable of. */
final class DeviceLimit {
    private DeviceLimit() {}

    /** How many channels can be shown at the same time. */
    static int pictures(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        return MultiLimit.of(
                decoders(),
                Runtime.getRuntime().availableProcessors(),
                memory.totalMem,
                manager.isLowRamDevice());
    }

    /** Hardware decoders for the format nearly every channel uses, or 0 if there is none. */
    private static int decoders() {
        int most = 0;
        for (MediaCodecInfo codec :
                new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (codec.isEncoder() || !hardware(codec)) continue;
            for (String type : codec.getSupportedTypes())
                if (type.equalsIgnoreCase("video/avc"))
                    most =
                            Math.max(
                                    most,
                                    codec.getCapabilitiesForType(type)
                                            .getMaxSupportedInstances());
        }
        return most;
    }

    private static boolean hardware(MediaCodecInfo codec) {
        if (Build.VERSION.SDK_INT >= 29) return codec.isHardwareAccelerated();
        String name = codec.getName().toLowerCase(Locale.ROOT);
        return !name.startsWith("omx.google.") && !name.startsWith("c2.android.");
    }

    /** Whether the device is about to slow down because of its temperature. */
    static boolean hot(Context context) {
        return Build.VERSION.SDK_INT >= 29
                && context.getSystemService(PowerManager.class).getCurrentThermalStatus()
                        >= PowerManager.THERMAL_STATUS_SEVERE;
    }
}

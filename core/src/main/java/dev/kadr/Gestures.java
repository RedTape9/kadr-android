package dev.kadr;

import java.util.Arrays;

/** Which gestures the player understands and how strongly it reacts to them. */
public final class Gestures {
    private Gestures() {}

    public static final int OFF = 0;
    public static final Setting.Choice<Integer> SEEK = strength("gesture_seek");
    public static final Setting.Choice<Integer> BRIGHTNESS = strength("gesture_brightness");
    public static final Setting.Choice<Integer> VOLUME = strength("gesture_volume");
    public static final Setting.Choice<Integer> ZOOM = strength("gesture_zoom");
    public static final Setting<Boolean> DOUBLE_TAP = Setting.toggle("gesture_double_tap", true);

    /** The speed while a finger rests on the screen; 0 turns this off. */
    public static final Setting.Choice<Float> HOLD =
            Setting.choice("gesture_hold", Arrays.asList(0f, .5f, 1.5f, 2f, 2.5f, 3f, 4f), 2f);

    /** In percent. */
    private static Setting.Choice<Integer> strength(String key) {
        return Setting.choice(key, Arrays.asList(OFF, 50, 75, 100, 150, 200), 100);
    }
}

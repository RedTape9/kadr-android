package dev.kadr;

import java.util.Arrays;

/** What the app looks like. */
public final class AppearancePreferences {
    public static final Setting.Choice<Appearance> APPEARANCE =
            Setting.choice("appearance", Arrays.asList(Appearance.values()), Appearance.DARK);
    public static final Setting.Choice<Accent> ACCENT =
            Setting.choice("accent", Arrays.asList(Accent.values()), Accent.MINT);

    private AppearancePreferences() {}
}

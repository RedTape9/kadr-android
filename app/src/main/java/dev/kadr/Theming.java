package dev.kadr;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;

/** Which look a screen has; compared to notice that another one was chosen. */
record Theming(Appearance appearance, Accent accent) {
    static Theming of(Context context, Settings settings) {
        return new Theming(
                settings.get(AppearancePreferences.APPEARANCE).shown(night(context)),
                settings.get(AppearancePreferences.ACCENT));
    }

    /** Over a video everything is dark. */
    Theming dark() {
        return new Theming(Appearance.DARK, accent);
    }

    /** Televisions do not always know about day and night. */
    private static boolean night(Context context) {
        int mode =
                context.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK;
        return mode != Configuration.UI_MODE_NIGHT_NO || Tv.is(context);
    }

    void apply(Screen screen) {
        screen.setTheme(style());
        screen.getTheme().applyStyle(overlay(), true);
    }

    /** What the system shows until the app has started the next time. */
    void remember(Screen screen) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            screen.getSplashScreen().setSplashScreenTheme(style());
    }

    private int style() {
        return switch (appearance) {
            case LIGHT -> R.style.Day;
            case BLACK -> R.style.Kadr_Black;
            default -> R.style.Kadr;
        };
    }

    private int overlay() {
        boolean day = appearance == Appearance.LIGHT;
        return switch (accent) {
            case MINT -> day ? R.style.AccentMintDay : R.style.AccentMint;
            case SKY -> day ? R.style.AccentSkyDay : R.style.AccentSky;
            case LILAC -> day ? R.style.AccentLilacDay : R.style.AccentLilac;
            case SAND -> day ? R.style.AccentSandDay : R.style.AccentSand;
            case SILVER -> day ? R.style.AccentSilverDay : R.style.AccentSilver;
        };
    }

    /** The colour of an accent in the look of a screen. */
    static int color(Screen screen, Accent accent) {
        Resources.Theme theme = screen.getResources().newTheme();
        theme.applyStyle(new Theming(screen.theming().appearance(), accent).overlay(), true);
        android.util.TypedValue value = new android.util.TypedValue();
        theme.resolveAttribute(R.attr.kadrAccent, value, true);
        return value.data;
    }
}

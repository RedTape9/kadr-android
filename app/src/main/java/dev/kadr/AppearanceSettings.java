package dev.kadr;

import static dev.kadr.SettingsEntry.*;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** The page about light, dark and the accent colour. */
final class AppearanceSettings {
    private AppearanceSettings() {}

    static SettingsEntry page() {
        return SettingsEntry.page(
                R.string.look,
                choice(
                        R.string.look_scheme,
                        R.string.look_scheme_summary,
                        AppearancePreferences.APPEARANCE.options(),
                        AppearanceSettings::name,
                        screen -> screen.app().settings.get(AppearancePreferences.APPEARANCE),
                        (screen, value) ->
                                change(screen, AppearancePreferences.APPEARANCE, value)),
                detail(
                        R.string.look_accent,
                        R.string.look_accent_summary,
                        screen ->
                                name(
                                        screen,
                                        screen.app().settings.get(AppearancePreferences.ACCENT)),
                        AppearanceSettings::accent));
    }

    private static <T> void change(SettingsActivity screen, Setting<T> setting, T value) {
        screen.app().settings.set(setting, value);
        screen.wanted().remember(screen);
        screen.adopt();
    }

    private static String name(Context context, Appearance appearance) {
        return context.getString(
                switch (appearance) {
                    case SYSTEM -> R.string.look_system;
                    case LIGHT -> R.string.look_light;
                    case DARK -> R.string.look_dark;
                    case BLACK -> R.string.look_black;
                });
    }

    private static String name(Context context, Accent accent) {
        return context.getString(
                switch (accent) {
                    case MINT -> R.string.look_mint;
                    case SKY -> R.string.look_sky;
                    case LILAC -> R.string.look_lilac;
                    case SAND -> R.string.look_sand;
                    case SILVER -> R.string.look_silver;
                });
    }

    /** Shows the colours themselves, because their names say little. */
    private static void accent(SettingsActivity screen) {
        Accent[] accents = Accent.values();
        ArrayAdapter<Accent> rows =
                new ArrayAdapter<>(
                        screen, android.R.layout.select_dialog_singlechoice, accents) {
                    @Override
                    public View getView(int index, View reused, ViewGroup parent) {
                        TextView row = (TextView) super.getView(index, reused, parent);
                        row.setText(name(screen, accents[index]));
                        Drawable[] known = row.getCompoundDrawablesRelative();
                        row.setCompoundDrawablesRelative(
                                known[0], known[1], swatch(screen, accents[index]), known[3]);
                        return row;
                    }
                };
        new AlertDialog.Builder(screen)
                .setTitle(R.string.look_accent)
                .setSingleChoiceItems(
                        rows,
                        screen.app().settings.get(AppearancePreferences.ACCENT).ordinal(),
                        (dialog, index) -> {
                            dialog.dismiss();
                            change(screen, AppearancePreferences.ACCENT, accents[index]);
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static Drawable swatch(Screen screen, Accent accent) {
        GradientDrawable swatch = new GradientDrawable();
        swatch.setColor(Theming.color(screen, accent));
        swatch.setCornerRadius(screen.dp(6));
        swatch.setBounds(0, 0, screen.dp(36), screen.dp(24));
        return swatch;
    }
}

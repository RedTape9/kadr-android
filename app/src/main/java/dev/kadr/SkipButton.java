package dev.kadr;

import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.TextView;

/** Names and performs a jump by the skip length from the settings. */
@SuppressLint("ViewConstructor")
final class SkipButton extends TextView {
    private final PlayerActivity screen;
    private final int direction;

    SkipButton(PlayerActivity screen, int direction) {
        super(screen);
        this.screen = screen;
        this.direction = direction;
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setTextSize(18);
        setTextColor(screen.palette.text());
        setGravity(Gravity.CENTER);
        setBackground(screen.tile(0x01000000, 12));
        setOnClickListener(
                v -> {
                    screen.jump(direction);
                    screen.hideLater();
                });
        refresh();
    }

    void refresh() {
        int length = screen.app().settings.get(Preferences.SKIP);
        setText(Texts.signed(screen, direction * length));
        setContentDescription(
                getResources()
                        .getQuantityString(
                                direction < 0 ? R.plurals.skip_back : R.plurals.skip_forward,
                                length,
                                length));
    }
}

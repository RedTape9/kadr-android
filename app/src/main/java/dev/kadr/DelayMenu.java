package dev.kadr;

import java.util.*;

/** Moves sound against the picture. */
final class DelayMenu extends PlayerMenu {
    private static final int[] STEPS = {-500, -100, -50, 0, 50, 100, 500};

    DelayMenu(PlayerActivity screen) {
        super(screen);
    }

    void show() {
        PlaybackPreferences preferences = service().preferences;
        long current = preferences.audioDelay();
        List<Row> rows = new ArrayList<>();
        for (int step : STEPS)
            rows.add(
                    new Row(
                            step == 0
                                    ? text(R.string.delay_reset)
                                    : Texts.milliseconds(screen, step),
                            () -> {
                                long target = step == 0 ? 0 : current + step;
                                if (preferences.chooseAudioDelay(target))
                                    screen.message(Texts.milliseconds(screen, target));
                            }));
        choose(text(R.string.delay, Texts.milliseconds(screen, current)), rows);
    }
}

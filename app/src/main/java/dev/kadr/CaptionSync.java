package dev.kadr;

import android.widget.SeekBar;

import java.util.*;

/** Moves subtitles against the video while it runs, to the hundredth of a second. */
final class CaptionSync extends PlayerMenu {
    private static final int COARSE = 60_000, STEP = 500, FINE = 500, EXACT = 10;

    CaptionSync(PlayerActivity screen) {
        super(screen);
    }

    private CaptionControl control() {
        return service().captions;
    }

    void show() {
        if (control().deck.source(CaptionDeck.SECOND) == null) panel(CaptionDeck.FIRST);
        else
            choose(
                    text(R.string.captions_sync),
                    new String[] {text(R.string.captions_first), text(R.string.captions_second)},
                    this::panel);
    }

    private void panel(int slot) {
        String name =
                text(slot == CaptionDeck.FIRST ? R.string.captions_sync : R.string.captions_second);
        screen.panel.show(name, panel -> fill(panel, slot));
    }

    private void fill(PlayerPanel panel, int slot) {
        long delay = control().timing(slot).delay();
        // Split into two sliders, because one of them could not be moved precisely enough.
        int[] parts = {(int) (Math.round((double) delay / STEP) * STEP), 0};
        parts[1] = (int) Math.round((double) (delay - parts[0]) / EXACT) * EXACT;
        Runnable apply =
                () -> {
                    long millis = parts[0] + parts[1];
                    control().timing(slot, control().timing(slot).withDelay(millis));
                    screen.message(Texts.milliseconds(screen, millis));
                };
        parts[0] = Math.max(-COARSE, Math.min(COARSE, parts[0]));
        SeekBar coarse =
                panel.slider(
                        text(R.string.captions_shift),
                        -COARSE,
                        COARSE,
                        STEP,
                        parts[0],
                        value -> Texts.fromMilliseconds(screen, value),
                        value -> {
                            parts[0] = value;
                            apply.run();
                        });
        SeekBar fine =
                panel.slider(
                        text(R.string.captions_shift_fine),
                        -FINE,
                        FINE,
                        EXACT,
                        parts[1],
                        value -> Texts.milliseconds(screen, value),
                        value -> {
                            parts[1] = value;
                            apply.run();
                        });
        coarse.setKeyProgressIncrement(1);
        fine.setKeyProgressIncrement(1);
        if (control().deck.source(slot) != null
                && !(slot == CaptionDeck.FIRST && control().drawn()))
            panel.action(
                    text(R.string.captions_rate),
                    rate(control().timing(slot).rate()),
                    () -> rates(slot));
        panel.action(
                text(R.string.reset),
                "",
                () -> {
                    control().timing(slot, Timing.NONE);
                    panel.refresh();
                });
        panel.note(text(R.string.captions_sync_hint));
    }

    private String rate(Timing.Rate rate) {
        if (rate == Timing.Rate.SAME) return text(R.string.captions_rate_same);
        return Texts.ltr(
                screen, Texts.number(screen, rate.from) + " → " + Texts.number(screen, rate.to));
    }

    private void rates(int slot) {
        List<Timing.Rate> rates = Timing.rates();
        choose(
                text(R.string.captions_rate),
                rates.stream().map(this::rate).toArray(String[]::new),
                index -> {
                    control().timing(slot, control().timing(slot).withRate(rates.get(index)));
                    screen.panel.refresh();
                });
    }
}

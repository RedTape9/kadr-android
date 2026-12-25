package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.View;
import android.widget.*;

/** Moves through the last minutes of a channel and back to what is broadcast now. */
final class ShiftBar {
    static final long STEP = 10_000;
    private static final int PARTS = 1000;
    private static final int NARROW = 480;
    final LinearLayout view;
    private final Screen screen;
    private final SeekBar bar;
    private final TextView time, back;
    private final View forward;
    private LiveTv live;
    private boolean dragging;

    ShiftBar(Screen screen) {
        this.screen = screen;
        // Too little room for everything in one line on an upright phone.
        boolean narrow = screen.getResources().getConfiguration().screenWidthDp < NARROW;
        view = screen.box(narrow);
        view.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout buttons = narrow ? screen.box(false) : view;
        buttons.addView(
                screen.icon(R.drawable.ic_rewind, R.string.shift_back, () -> live.rewind(-STEP)));
        bar = new SeekBar(screen);
        bar.setMax(PARTS);
        bar.setMinimumHeight(screen.dp(48));
        bar.setContentDescription(screen.getString(R.string.shift_position));
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {
                        dragging = true;
                    }

                    public void onProgressChanged(SeekBar s, int part, boolean user) {
                        LiveShift.State state = live == null ? null : live.shifted();
                        if (!user || state == null) return;
                        if (dragging) show(state.end() - moment(state, part));
                        else live.moveTo(moment(state, part));
                    }

                    public void onStopTrackingTouch(SeekBar s) {
                        dragging = false;
                        LiveShift.State state = live.shifted();
                        if (state != null) live.moveTo(moment(state, s.getProgress()));
                    }
                });
        if (narrow) view.addView(bar, MATCH_PARENT, screen.dp(48));
        else screen.flex(view, bar);
        time = screen.text("", 13, screen.palette.text());
        screen.pad(time, 4, 0);
        buttons.addView(time, WRAP_CONTENT, WRAP_CONTENT);
        forward =
                screen.icon(
                        R.drawable.ic_forward, R.string.shift_forward, () -> live.rewind(STEP));
        buttons.addView(forward);
        back = screen.heading(screen.getString(R.string.shift_live_short), 14);
        back.setContentDescription(screen.getString(R.string.shift_live));
        back.setTextColor(screen.palette.accent());
        back.setMinHeight(screen.dp(48));
        back.setMinWidth(screen.dp(48));
        back.setFocusable(true);
        screen.pad(back, 8, 0);
        back.setOnClickListener(v -> live.backToLive());
        buttons.addView(back, WRAP_CONTENT, WRAP_CONTENT);
        if (narrow) view.addView(buttons, MATCH_PARENT, WRAP_CONTENT);
    }

    private static long moment(LiveShift.State state, int part) {
        return state.start() + (state.end() - state.start()) * part / PARTS;
    }

    private void show(long behind) {
        String text = behind <= 0 ? "" : "−" + Playback.time(behind);
        if (!text.contentEquals(time.getText())) time.setText(text);
    }

    boolean busy() {
        return dragging;
    }

    void render(LiveTv live) {
        this.live = live;
        boolean possible = live.rewindable();
        view.setVisibility(possible ? View.VISIBLE : View.GONE);
        if (!possible) return;
        LiveShift.State state = live.shifted();
        // The provider's archive only shows its timeline once it is playing.
        bar.setVisibility(state == null ? View.INVISIBLE : View.VISIBLE);
        int visibility = state != null && state.behind() > 0 ? View.VISIBLE : View.GONE;
        forward.setVisibility(visibility);
        back.setVisibility(visibility);
        if (state == null || dragging) return;
        show(state.behind());
        long length = Math.max(1, state.end() - state.start());
        long place = state.behind() == 0 ? length : state.played() - state.start();
        bar.setProgress((int) (PARTS * place / length));
    }
}

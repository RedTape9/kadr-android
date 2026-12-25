package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

/** Small offers above the controls: skip the intro, start the next episode, go on or start over. */
final class EpisodeCards {
    private static final int COLOR = 0xef202527;
    private final PlayerActivity screen;
    private final LinearLayout next, resume;
    private final TextView countdown, question;
    private final Button skip;

    EpisodeCards(PlayerActivity screen, FrameLayout stage) {
        this.screen = screen;
        skip = button(R.string.skip_intro, () -> episodes().skip());
        skip.setBackground(screen.tile(COLOR, 12));
        screen.pad(skip, 16, 0);
        next = card(screen.large());
        countdown = screen.text("", 15, screen.palette.text());
        countdown.setMaxWidth(screen.dp(240));
        LinearLayout.LayoutParams shrinking =
                new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1);
        next.addView(countdown, shrinking);
        next.addView(button(R.string.next_now, () -> episodes().proceed()));
        next.addView(button(R.string.cancel, () -> episodes().cancel()));
        resume = card(true);
        question = screen.text("", 16, screen.palette.text());
        question.setPadding(0, screen.dp(16), 0, screen.dp(4));
        resume.addView(question);
        LinearLayout answers = screen.box(screen.large());
        answers.addView(button(R.string.resume_start, () -> session().answer(false)));
        answers.addView(button(R.string.resume_continue, () -> session().answer(true)));
        resume.addView(answers);
        stage.addView(skip, corner());
        stage.addView(next, corner());
        FrameLayout.LayoutParams center =
                new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER);
        center.setMargins(screen.dp(12), 0, screen.dp(12), 0);
        stage.addView(resume, center);
        for (View view : new View[] {skip, next, resume}) {
            view.setVisibility(View.GONE);
            view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        // Otherwise a screen reader would read out every second.
        countdown.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
    }

    private LinearLayout card(boolean vertical) {
        LinearLayout card = screen.box(vertical);
        card.setBackground(screen.tile(COLOR, 12));
        screen.pad(card, 14, 0);
        card.setClickable(true);
        card.setFocusable(false);
        return card;
    }

    private FrameLayout.LayoutParams corner() {
        FrameLayout.LayoutParams place =
                new FrameLayout.LayoutParams(
                        WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        place.setMargins(screen.dp(12), 0, screen.dp(12), screen.dp(98));
        return place;
    }

    private Button button(int label, Runnable action) {
        Button button = new Button(screen, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(screen.palette.accent());
        button.setMinHeight(screen.dp(48));
        button.setMinWidth(screen.dp(48));
        button.setMinimumWidth(screen.dp(48));
        screen.pad(button, 10, 0);
        button.setOnClickListener(
                v -> {
                    if (screen.ready()) action.run();
                    render(false);
                });
        return button;
    }

    private Session session() {
        return screen.service.session;
    }

    private Episodes episodes() {
        return screen.service.episodes;
    }

    /** Whether the arrow keys belong to one of the cards. */
    boolean focused() {
        return skip.isFocused() || next.hasFocus() || resume.hasFocus();
    }

    /**
     * @param quiet whether there is no room, or nothing may be touched
     */
    void render(boolean quiet) {
        boolean asks = session().question() > 0;
        if (asks) {
            String time = Playback.time(session().question());
            question.setText(screen.getString(R.string.resume_question, time));
        }
        show(resume, asks && !quiet, resume);
        int seconds = episodes().countdown();
        if (seconds >= 0)
            countdown.setText(
                    screen.getResources()
                            .getQuantityString(R.plurals.next_in, seconds, seconds));
        boolean counting = seconds >= 0 && !quiet && !asks;
        show(next, counting, next);
        ChapterKind kind = episodes().skippable();
        if (kind != null)
            skip.setText(kind == ChapterKind.RECAP ? R.string.skip_recap : R.string.skip_intro);
        show(skip, kind != null && !quiet && !counting && !asks, skip);
    }

    private static void show(View view, boolean visible, View focus) {
        if (view.getVisibility() == (visible ? View.VISIBLE : View.GONE)) return;
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible && !view.isInTouchMode()) focus.requestFocus();
    }
}

package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

/** Tells why nothing is playing: a small line while reconnecting, a panel after giving up. */
final class PlayerNotice {
    private final TextView line, reason;
    private final LinearLayout panel;
    private final Button retry, next;

    PlayerNotice(PlayerActivity screen, FrameLayout stage) {
        line = screen.text("", 14, screen.palette.text());
        screen.pad(line, 14, 8);
        line.setBackground(screen.tile(0xdf202527, 12));
        FrameLayout.LayoutParams top =
                new FrameLayout.LayoutParams(
                        WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        top.setMargins(screen.dp(12), screen.dp(64), screen.dp(12), 0);
        stage.addView(line, top);

        panel = screen.box(true);
        screen.pad(panel, 18, 12);
        panel.setBackground(screen.tile(0xef202527, 12));
        reason = screen.text("", 15, screen.palette.text());
        reason.setMaxWidth(screen.dp(420));
        panel.addView(reason, WRAP_CONTENT, WRAP_CONTENT);
        LinearLayout buttons = screen.box(screen.large());
        retry = button(screen, buttons, R.string.retry, () -> screen.service.toggle());
        next = button(screen, buttons, R.string.next, () -> screen.service.step(1));
        panel.addView(buttons, WRAP_CONTENT, WRAP_CONTENT);
        FrameLayout.LayoutParams center =
                new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER);
        center.setMargins(screen.dp(12), 0, screen.dp(12), 0);
        stage.addView(panel, center);

        for (View view : new View[] {line, panel}) {
            view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            view.setVisibility(View.GONE);
        }
    }

    private Button button(PlayerActivity screen, LinearLayout row, int label, Runnable action) {
        Button button = new Button(screen, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(screen.palette.accent());
        button.setMinHeight(screen.dp(48));
        button.setOnClickListener(
                v -> {
                    if (screen.ready()) action.run();
                });
        row.addView(button, WRAP_CONTENT, WRAP_CONTENT);
        return button;
    }

    /**
     * @param quiet whether there is no room for the panel, or its buttons must not be used
     */
    void render(Session session, String status, boolean quiet) {
        boolean failed = session.failure() != null;
        show(line, line, !failed || quiet ? status : "");
        next.setVisibility(session.policy().queue().size() > 1 ? View.VISIBLE : View.GONE);
        boolean appears = show(panel, reason, failed && !quiet ? status : "");
        if (appears && !panel.isInTouchMode()) retry.requestFocus();
    }

    /** Returns whether the view has just become visible. */
    private static boolean show(View view, TextView label, String text) {
        if (!text.contentEquals(label.getText())) label.setText(text);
        int visibility = text.isEmpty() ? View.GONE : View.VISIBLE;
        if (view.getVisibility() == visibility) return false;
        view.setVisibility(visibility);
        return visibility == View.VISIBLE;
    }
}

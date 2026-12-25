package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.os.Bundle;
import android.widget.*;

/** All there is to see while the app is locked. */
public final class LockActivity extends Screen {
    private boolean asked;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        asked = state != null;
        LinearLayout root = box(true);
        safeArea(root);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.brand);
        root.addView(logo, dp(72), dp(72));
        TextView title = heading(getString(R.string.lock_locked), 22);
        pad(title, 24, 20);
        root.addView(title);
        Button unlock = new Button(this, null, android.R.attr.borderlessButtonStyle);
        unlock.setText(R.string.unlock);
        unlock.setAllCaps(false);
        unlock.setTextColor(palette.onAccent());
        unlock.setBackground(tile(palette.accent(), 12));
        unlock.setMinHeight(dp(54));
        pad(unlock, 28, 0);
        unlock.setOnClickListener(v -> ask());
        root.addView(unlock, WRAP_CONTENT, WRAP_CONTENT);
        setContentView(root);
    }

    protected void onResume() {
        super.onResume();
        if (!app().lock.locked()) finish();
        else if (!asked) {
            asked = true;
            ask();
        }
    }

    private void ask() {
        Unlock.ask(
                this,
                () -> {
                    app().lock.unlock();
                    finish();
                });
    }

    /** Going back must not lead to what is behind. */
    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        moveTaskToBack(true);
    }
}

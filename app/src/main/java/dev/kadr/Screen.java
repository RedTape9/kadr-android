package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.util.List;

abstract class Screen extends Activity {
    static final int MINT = 0xffacf7c5,
            INK = 0xff101314,
            PANEL = 0xff202527,
            WHITE = 0xfff4f6f5,
            MUTED = 0xffa0abaa;

    private String language;

    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        Settings settings = Language.settings(base);
        language = settings.get(Preferences.LANGUAGE);
        Configuration override = Language.override(base, settings);
        if (override != null) applyOverrideConfiguration(override);
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow()
                .getDecorView()
                .setLayoutDirection(getResources().getConfiguration().getLayoutDirection());
    }

    protected void onStart() {
        super.onStart();
        // The language may have changed on a screen above this one.
        adoptLanguage();
    }

    /** Builds the screen again if another language was chosen. */
    void adoptLanguage() {
        if (!language.equals(app().settings.get(Preferences.LANGUAGE))) recreate();
    }

    Kadr app() {
        return (Kadr) getApplication();
    }

    void play(String uri, List<String> queue) {
        app().queue = queue;
        startActivity(new Intent(this, PlayerActivity.class).setData(Uri.parse(uri)));
    }

    /** Shows a page in another app. */
    void browse(String address) {
        try {
            startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(address))
                            .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (android.content.ActivityNotFoundException none) {
            toast(address);
        }
    }

    int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    void toast(int message) {
        toast(getString(message));
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    LinearLayout box(boolean vertical) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        return row;
    }

    void pad(View v, int x, int y) {
        v.setPadding(dp(x), dp(y), dp(x), dp(y));
    }

    void flex(LinearLayout row, View v) {
        row.addView(
                v,
                row.getOrientation() == LinearLayout.HORIZONTAL
                        ? new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1)
                        : new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
    }

    TextView text(String title, int size, int color) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    TextView heading(String title, int size) {
        TextView t = text(title, size, WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(-.025f);
        return t;
    }

    void single(TextView t) {
        t.setSingleLine();
        // Otherwise right-to-left text is laid out far wider than the view and has to scroll.
        t.setHorizontallyScrolling(false);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        // Gravity alone would follow the direction of the text instead of the screen.
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    Drawable tile(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return new RippleDrawable(ColorStateList.valueOf(0x33ffffff), shape, null);
    }

    /** An action with its name; at least as high as a finger needs. */
    TextView button(String label) {
        TextView button = heading(label, 15);
        button.setMinHeight(dp(48));
        button.setFocusable(true);
        button.setBackground(tile(PANEL, 14));
        pad(button, 14, 6);
        return button;
    }

    ImageButton icon(int res, int label, Runnable action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(res);
        button.setContentDescription(getString(label));
        button.setBackground(tile(0x01000000, 32));
        pad(button, 12, 12);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    void safeArea(View view) {
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            view.setOnApplyWindowInsetsListener(
                    (v, insets) -> {
                        var area =
                                insets.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout());
                        v.setPadding(area.left, area.top, area.right, area.bottom);
                        return insets;
                    });
        }
    }
}

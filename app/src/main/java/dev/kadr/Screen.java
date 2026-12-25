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
import android.util.*;
import android.view.*;
import android.widget.*;

import java.util.*;

abstract class Screen extends Activity {
    private final List<Runnable> stopping = new ArrayList<>();
    private String language;
    private Theming theming;
    Palette palette;

    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        Settings settings = Language.settings(base);
        language = settings.get(Preferences.LANGUAGE);
        Configuration override = Tv.enlarge(base, Language.override(base, settings));
        if (override != null) applyOverrideConfiguration(override);
    }

    protected void onCreate(Bundle state) {
        theming = wanted();
        theming.apply(this);
        palette = Palette.of(this);
        super.onCreate(state);
        FocusRing.install(this);
        getWindow()
                .getDecorView()
                .setLayoutDirection(getResources().getConfiguration().getLayoutDirection());
    }

    /** Does something once when this screen goes out of sight. */
    void whenStopped(Runnable action) {
        stopping.add(action);
    }

    protected void onStop() {
        super.onStop();
        List<Runnable> actions = new ArrayList<>(stopping);
        stopping.clear();
        actions.forEach(Runnable::run);
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == VoiceField.REQUEST && result == RESULT_OK) VoiceField.result(this, data);
    }

    protected void onStart() {
        super.onStart();
        // Both may have changed on a screen above this one.
        adopt();
    }

    /** Builds the screen again if another language or look was chosen. */
    void adopt() {
        if (!language.equals(app().settings.get(Preferences.LANGUAGE))
                || !theming.equals(wanted())) recreate();
    }

    Theming theming() {
        return theming;
    }

    /** The look the settings ask for. */
    Theming wanted() {
        return Theming.of(this, app().settings);
    }

    /** Also asked for the layouts of dialogs. */
    @Override
    public View onCreateView(View parent, String name, Context context, AttributeSet attributes) {
        return switch (name) {
            case "ScrollView" -> new Scroller(context, attributes);
            case "com.android.internal.widget.DialogTitle" -> new DialogTitle(context, attributes);
            default -> super.onCreateView(parent, name, context, attributes);
        };
    }

    /** Opens the search of this screen; false if it has none. */
    boolean search() {
        return false;
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        Command command = app().bindings.command(key);
        if (command == Command.HELP) {
            KeyDialogs.help(this);
            return true;
        }
        boolean once = event == null || event.getRepeatCount() == 0;
        if (command == Command.MENU && once && Held.press(getWindow().getCurrentFocus()))
            return true;
        if (RowFocus.move(getWindow().getCurrentFocus(), key)) return true;
        return command == Command.SEARCH && search() || super.onKeyDown(key, event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean onKeyUp(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_ESCAPE) {
            onBackPressed();
            return true;
        }
        return super.onKeyUp(key, event);
    }

    @Override
    public boolean onKeyShortcut(int key, KeyEvent event) {
        boolean find = key == KeyEvent.KEYCODE_F && event.isCtrlPressed();
        return find && search() || super.onKeyShortcut(key, event);
    }

    /** A right click does the same as a long press. Lists already see to that themselves. */
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return Held.click(getWindow().getDecorView(), event) || super.onGenericMotionEvent(event);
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
        TextView t = text(title, size, palette.text());
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(-.025f);
        return t;
    }

    /** Whether the user has asked for much larger text than usual. */
    boolean large() {
        return getResources().getConfiguration().fontScale >= 1.3f;
    }

    /** One line, or more of them where large letters leave no room for the words. */
    void single(TextView t) {
        if (large()) t.setMaxLines(4);
        else t.setSingleLine();
        // Otherwise right-to-left text is laid out far wider than the view and has to scroll.
        t.setHorizontallyScrolling(false);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        // Gravity alone would follow the direction of the text instead of the screen.
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    /** Makes text smaller until its longest word fits into the width. */
    void fit(TextView text, int width) {
        float longest = 0;
        for (String word : text.getText().toString().split("\\s+"))
            longest = Math.max(longest, text.getPaint().measureText(word));
        if (longest > width)
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX, text.getTextSize() * width / longest);
    }

    Drawable tile(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return new Tile(palette.touch(), shape, dp(radius));
    }

    /** Remembers how round it is for {@link FocusRing}. */
    static final class Tile extends RippleDrawable {
        final int radius;

        Tile(int touch, Drawable shape, int radius) {
            super(ColorStateList.valueOf(touch), shape, null);
            this.radius = radius;
        }
    }

    /** An action with its name; at least as high as a finger needs. */
    TextView button(String label) {
        TextView button = heading(label, 15);
        button.setMinHeight(dp(48));
        button.setFocusable(true);
        button.setBackground(tile(palette.surface(), 12));
        pad(button, 14, 6);
        return button;
    }

    ImageButton icon(int res, int label, Runnable action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(res);
        button.setColorFilter(palette.text());
        button.setContentDescription(getString(label));
        button.setBackground(tile(0x01000000, 32));
        pad(button, 12, 12);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    void safeArea(View view) {
        boolean tv = Tv.is(this);
        if (tv) Tv.pad(view, 0, 0, 0, 0);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            view.setOnApplyWindowInsetsListener(
                    (v, insets) -> {
                        var area =
                                insets.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout());
                        if (tv) Tv.pad(v, area.left, area.top, area.right, area.bottom);
                        else v.setPadding(area.left, area.top, area.right, area.bottom);
                        return insets;
                    });
        }
    }

    /** Lets the user choose a file; some televisions have nothing for that. */
    void pick(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (android.content.ActivityNotFoundException none) {
            toast(R.string.files_unreadable);
        }
    }
}

package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

/** Fills a scrolling column with headings, notes and rows of two lines. */
final class Rows {
    final ScrollView view;
    private final Screen screen;
    private final LinearLayout content;

    Rows(Screen screen) {
        this.screen = screen;
        content = screen.box(true);
        content.setGravity(Gravity.TOP);
        screen.pad(content, 16, 0);
        view = new ScrollView(screen);
        view.addView(content);
    }

    void clear() {
        content.removeAllViews();
    }

    void heading(int text) {
        TextView title = screen.heading(screen.getString(text), 17);
        screen.single(title);
        title.setPadding(0, screen.dp(20), 0, screen.dp(4));
        content.addView(title, MATCH_PARENT, WRAP_CONTENT);
    }

    /**
     * @param action null for a plain text
     */
    TextView note(int text, Runnable action) {
        TextView note =
                screen.text(screen.getString(text), 14, action == null ? screen.palette.muted() : screen.palette.accent());
        note.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        note.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        note.setLineSpacing(screen.dp(3), 1);
        screen.pad(note, 0, 8);
        if (action != null) {
            note.setMinHeight(screen.dp(48));
            note.setFocusable(true);
            note.setOnClickListener(v -> action.run());
        }
        content.addView(note, MATCH_PARENT, WRAP_CONTENT);
        return note;
    }

    void button(int label, Runnable action) {
        TextView button = screen.button(screen.getString(label));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        place.setMargins(0, screen.dp(10), 0, screen.dp(4));
        content.addView(button, place);
    }

    /** A row whose second line can be changed later. */
    record Row(LinearLayout view, TextView more) {}

    /**
     * @param open null if there is nothing to open
     */
    Row row(String title, String more, Runnable open) {
        LinearLayout row = screen.box(false);
        row.setMinimumHeight(screen.dp(56));
        LinearLayout texts = screen.box(true);
        screen.pad(texts, 0, 6);
        TextView name = screen.heading(title, 16);
        screen.single(name);
        texts.addView(name, MATCH_PARENT, WRAP_CONTENT);
        TextView facts = screen.text(more, 13, screen.palette.muted());
        facts.setGravity(Gravity.START);
        facts.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        facts.setPadding(0, screen.dp(4), 0, 0);
        texts.addView(facts, MATCH_PARENT, WRAP_CONTENT);
        if (open != null) {
            texts.setMinimumHeight(screen.dp(48));
            texts.setFocusable(true);
            texts.setBackground(screen.tile(screen.palette.background(), 10));
            texts.setOnClickListener(v -> open.run());
        }
        screen.flex(row, texts);
        content.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return new Row(row, facts);
    }
}

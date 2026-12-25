package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;

import java.util.*;

/** Shows the pages of {@link SettingsCatalog} and searches through all of them. */
public final class SettingsActivity extends Screen {
    private static final String PATH = "path";
    private final Deque<SettingsEntry> path = new ArrayDeque<>();
    private TextView title;
    private EditText search;
    private LinearLayout rows;
    private ScrollView scroll;
    final Backups backups = new Backups(this);
    final FolderChoice recordings = new FolderChoice(this, IptvPreferences.RECORD_FOLDER);

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = box(true);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::onBackPressed));
        title = heading("", 22);
        single(title);
        Spoken.heading(title);
        pad(title, 10, 0);
        flex(header, title);
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        search = new EditText(this);
        search.setHint(R.string.settings_search);
        search.setSingleLine();
        search.setId(R.id.settings_search);
        pad(search, 20, 12);
        root.addView(search, MATCH_PARENT, WRAP_CONTENT);
        rows = box(true);
        rows.setGravity(Gravity.TOP);
        pad(rows, 8, 8);
        scroll = new Scroller(this);
        scroll.addView(rows);
        flex(root, scroll);
        setContentView(Navigation.frame(this, Destination.SETTINGS, root));
        restore(state == null ? null : state.getIntArray(PATH));
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        refresh();
                    }
                });
        refresh();
    }

    private void restore(int[] titles) {
        SettingsEntry page = SettingsCatalog.root();
        path.push(page);
        if (titles == null) return;
        for (int title : titles)
            for (SettingsEntry child : page.children)
                if (child.title == title) {
                    path.push(page = child);
                    break;
                }
    }

    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        int[] titles = new int[path.size() - 1];
        int i = titles.length;
        for (SettingsEntry page : path) if (--i >= 0) titles[i] = page.title;
        state.putIntArray(PATH, titles);
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        backups.result(request, result, data);
        recordings.result(request, result, data);
        SyncSettings.result(this, request, result, data);
    }

    protected void onStart() {
        super.onStart();
        app().iptv.parental.guard(this);
    }

    protected void onDestroy() {
        backups.close();
        super.onDestroy();
    }

    @Override
    boolean search() {
        if (search.getVisibility() != View.VISIBLE) return false;
        search.requestFocus();
        return true;
    }

    void enter(SettingsEntry page) {
        path.push(page);
        change();
    }

    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (path.size() == 1 && search.length() > 0) search.setText("");
        else if (path.size() > 1) {
            path.pop();
            change();
        } else super.onBackPressed();
    }

    private void change() {
        refresh();
        scroll.scrollTo(0, 0);
        if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
    }

    /** Shows the current values again. */
    void refresh() {
        int focused = rows.indexOfChild(rows.getFocusedChild());
        SettingsEntry page = path.element();
        boolean home = path.size() == 1;
        String query = home ? search.getText().toString().trim() : "";
        title.setText(page.title);
        setTitle(page.title);
        search.setVisibility(home ? View.VISIBLE : View.GONE);
        rows.removeAllViews();
        if (query.isEmpty())
            for (SettingsEntry entry : page.children) add(entry, home ? contents(entry) : null);
        else find(page, query, null);
        if (rows.getChildCount() == 0) {
            TextView nothing = text(getString(R.string.settings_nothing), 15, MUTED);
            pad(nothing, 18, 32);
            rows.addView(nothing, MATCH_PARENT, WRAP_CONTENT);
        }
        View next = rows.getChildAt(Math.min(focused, rows.getChildCount() - 1));
        if (next != null) next.requestFocus();
    }

    private void find(SettingsEntry page, String query, String location) {
        for (SettingsEntry entry : page.children) {
            String name = getString(entry.title);
            String place = location == null ? name : location + " · " + name;
            if (!entry.children.isEmpty()) find(entry, query, place);
            else if (SearchText.matches(query, place, summary(entry))) add(entry, location);
        }
    }

    private String summary(SettingsEntry entry) {
        return entry.summary == 0 ? "" : getString(entry.summary);
    }

    private String contents(SettingsEntry page) {
        StringJoiner names = new StringJoiner(" · ");
        for (SettingsEntry child : page.children)
            if (child.shown(this)) names.add(getString(child.title));
        return names.toString();
    }

    /**
     * @param note replaces the summary if not null
     */
    private void add(SettingsEntry entry, String note) {
        if (!entry.shown(this)) return;
        LinearLayout row = box(false);
        pad(row, 14, 12);
        row.setMinimumHeight(dp(56));
        LinearLayout texts = box(true);
        line(texts, heading(getString(entry.title), 16));
        String below = note != null ? note : summary(entry);
        if (!below.isEmpty()) line(texts, text(below, 13, MUTED));
        String value = entry.value(this);
        if (value != null && !value.isEmpty()) line(texts, text(value, 14, MINT));
        flex(row, texts);
        Boolean checked = entry.checked(this);
        if (checked != null) {
            Switch toggle = new Switch(this);
            toggle.setChecked(checked);
            toggle.setClickable(false);
            toggle.setFocusable(false);
            row.addView(toggle);
            Spoken.toggle(row, toggle);
        }
        if (entry.opens()) {
            row.setBackground(tile(INK, 14));
            row.setFocusable(true);
            row.setOnClickListener(
                    v -> {
                        entry.open(this);
                        if (checked != null) refresh();
                    });
        }
        rows.addView(row, MATCH_PARENT, WRAP_CONTENT);
    }

    private void line(LinearLayout texts, TextView line) {
        line.setGravity(Gravity.START);
        line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        line.setPadding(0, dp(2), 0, dp(2));
        texts.addView(line, MATCH_PARENT, WRAP_CONTENT);
    }
}

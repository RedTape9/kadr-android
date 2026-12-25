package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;

import java.util.*;

/**
 * Shows the pages of {@link SettingsCatalog} and searches through all of them. Where there is room
 * the areas stay beside the page.
 */
public final class SettingsActivity extends Screen {
    private static final String PATH = "path";
    /** How many settings of an area are named below it. */
    private static final int EXAMPLES = 3;
    private final Deque<SettingsEntry> path = new ArrayDeque<>();
    private TextView title;
    private EditText search;
    private LinearLayout rows;
    private ScrollView scroll;
    /** Null if there is no room for them. */
    private LinearLayout areas;
    private View back;
    final Backups backups = new Backups(this);
    final FolderChoice recordings = new FolderChoice(this, IptvPreferences.RECORD_FOLDER);

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(back = icon(R.drawable.ic_back, R.string.back, this::onBackPressed));
        title = heading("", 22);
        single(title);
        Spoken.heading(title);
        pad(title, 10, 0);
        title.setMinHeight(dp(48));
        flex(header, title);
        search = new EditText(this);
        search.setHint(R.string.settings_search);
        search.setSingleLine();
        search.setId(R.id.settings_search);
        pad(search, 20, 12);
        rows = column();
        scroll = new Scroller(this);
        scroll.addView(rows);
        LinearLayout root = box(true);
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        if (!Panes.two(this)) root.addView(search, MATCH_PARENT, WRAP_CONTENT);
        flex(root, scroll);
        setContentView(
                Navigation.frame(
                        this, Destination.SETTINGS, Panes.two(this) ? withAreas(root) : root));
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

    private LinearLayout column() {
        LinearLayout column = box(true);
        column.setGravity(Gravity.TOP);
        pad(column, 8, 8);
        return column;
    }

    private View withAreas(View page) {
        LinearLayout side = box(true);
        side.setGravity(Gravity.TOP);
        TextView name = heading(getString(R.string.settings), 24);
        single(name);
        pad(name, 22, 0);
        name.setMinHeight(dp(68));
        side.addView(name, MATCH_PARENT, WRAP_CONTENT);
        side.addView(search, MATCH_PARENT, WRAP_CONTENT);
        areas = column();
        ScrollView all = new Scroller(this);
        all.addView(areas);
        flex(side, all);
        LinearLayout both = box(false);
        both.addView(side, dp(Panes.width(this, .36f)), MATCH_PARENT);
        both.addView(page, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return both;
    }

    private void showAreas(SettingsEntry current) {
        int focused = areas.indexOfChild(areas.getFocusedChild());
        areas.removeAllViews();
        for (SettingsEntry area : path.getLast().children) {
            if (!area.shown(this)) continue;
            boolean active = area == current;
            TextView row = heading(getString(area.title), 16);
            single(row);
            row.setMinHeight(dp(48));
            pad(row, 14, 8);
            row.setTextColor(active ? palette.accent() : palette.text());
            row.setBackground(tile(active ? palette.surface() : palette.background(), 12));
            row.setSelected(active);
            row.setFocusable(true);
            row.setOnClickListener(
                    v -> {
                        while (path.size() > 1) path.pop();
                        path.push(area);
                        if (search.length() > 0) search.setText("");
                        refresh();
                        scroll.scrollTo(0, 0);
                    });
            areas.addView(row, MATCH_PARENT, WRAP_CONTENT);
        }
        View next = areas.getChildAt(focused);
        if (next != null) next.requestFocus();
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
        if (path.size() <= home() && search.length() > 0) search.setText("");
        else if (areas != null && !rows.isInTouchMode() && rows.hasFocus() && path.size() == home())
            // Back to the area this page belongs to.
            current().requestFocus();
        else if (path.size() > home()) {
            path.pop();
            change();
        } else super.onBackPressed();
    }

    private View current() {
        for (int i = 0; i < areas.getChildCount(); i++)
            if (areas.getChildAt(i).isSelected()) return areas.getChildAt(i);
        return areas;
    }

    /** How many pages there are at the start: beside the areas one of them is always open. */
    private int home() {
        return areas == null ? 1 : 2;
    }

    private void change() {
        refresh();
        scroll.scrollTo(0, 0);
        if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
    }

    /** Shows the current values again. */
    void refresh() {
        int focused = rows.indexOfChild(rows.getFocusedChild());
        if (areas != null && path.size() == 1) path.push(path.element().children.get(0));
        SettingsEntry page = path.element();
        boolean home = path.size() == 1;
        String query = home || areas != null ? search.getText().toString().trim() : "";
        title.setText(query.isEmpty() || areas == null ? page.title : R.string.search);
        setTitle(page.title);
        back.setVisibility(path.size() > home() ? View.VISIBLE : View.GONE);
        title.setPaddingRelative(dp(path.size() > home() ? 10 : 14), 0, dp(10), 0);
        title.setTextSize(home ? 24 : 22);
        if (areas == null) search.setVisibility(home ? View.VISIBLE : View.GONE);
        else {
            Iterator<SettingsEntry> pages = path.descendingIterator();
            pages.next();
            showAreas(query.isEmpty() ? pages.next() : null);
        }
        rows.removeAllViews();
        if (query.isEmpty())
            for (SettingsEntry entry : page.children) add(entry, home ? contents(entry) : null);
        else find(path.getLast(), query, null);
        if (rows.getChildCount() == 0) {
            StateView nothing = new StateView(this);
            nothing.show(
                    R.drawable.ic_search,
                    R.string.settings_nothing,
                    getString(R.string.search_hint),
                    R.string.live_show_all,
                    () -> search.setText(""));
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
        int more = 0;
        for (SettingsEntry child : page.children)
            if (child.shown(this) && more++ < EXAMPLES) names.add(getString(child.title));
        return more > EXAMPLES ? names + " …" : names.toString();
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
        if (!below.isEmpty()) line(texts, text(below, 13, palette.muted()));
        String value = entry.value(this);
        if (value != null && !value.isEmpty()) line(texts, text(value, 14, palette.accent()));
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
            row.setBackground(tile(palette.background(), 12));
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

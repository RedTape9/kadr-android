package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.text.*;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.util.Locale;

/** Title, search, filter and tabs, or the actions for selected videos. */
final class LibraryHeader {
    interface Actions {
        void playlists();

        void filter();

        void sort();

        void view();

        void favorites(boolean only);

        void search(String query);

        void endSelection();

        void selectAll();

        void selectionToPlaylist();

        void starSelection();

        void removeSelection();

        void restartSelected();
    }

    private final Screen screen;
    private final Actions actions;
    private final LinearLayout normal, selecting, tabs;
    private final TextView all, stars, count;
    private final ImageButton filter, view, restart;
    final EditText search;

    LibraryHeader(Screen screen, LinearLayout root, Actions actions) {
        this.screen = screen;
        this.actions = actions;
        normal = screen.box(false);
        normal.setPaddingRelative(screen.dp(16), screen.dp(13), screen.dp(4), screen.dp(10));
        ImageView logo = new ImageView(screen);
        logo.setImageResource(R.drawable.brand);
        normal.addView(logo, screen.dp(35), screen.dp(35));
        TextView word = screen.heading(screen.getString(R.string.app_name), 24);
        screen.single(word);
        // The sign says the same where very large letters leave no room.
        if (screen.large()) word.setVisibility(View.INVISIBLE);
        logo.setContentDescription(screen.large() ? word.getText() : null);
        word.setPaddingRelative(screen.dp(8), 0, 0, 0);
        screen.flex(normal, word);
        normal.addView(screen.icon(R.drawable.ic_queue, R.string.playlists, actions::playlists));
        normal.addView(screen.icon(R.drawable.ic_search, R.string.search, this::toggleSearch));
        filter = screen.icon(R.drawable.ic_filter, R.string.filter, actions::filter);
        normal.addView(filter);
        normal.addView(screen.icon(R.drawable.ic_sort, R.string.sort_order, actions::sort));
        root.addView(normal, MATCH_PARENT, WRAP_CONTENT);

        selecting = screen.box(false);
        selecting.setPaddingRelative(screen.dp(4), screen.dp(12), screen.dp(4), screen.dp(9));
        selecting.addView(
                screen.icon(R.drawable.ic_close, R.string.selection_end, actions::endSelection));
        count = screen.heading("", 17);
        screen.single(count);
        screen.flex(selecting, count);
        restart = screen.icon(R.drawable.ic_restart, R.string.watch_from_start, actions::restartSelected);
        selecting.addView(restart);
        selecting.addView(
                screen.icon(R.drawable.ic_select_all, R.string.select_all, actions::selectAll));
        selecting.addView(
                screen.icon(R.drawable.ic_playlist_add, R.string.playlist_add, actions::selectionToPlaylist));
        selecting.addView(
                screen.icon(R.drawable.ic_heart, R.string.favorite_add, actions::starSelection));
        selecting.addView(
                screen.icon(R.drawable.ic_delete, R.string.remove_from_library, actions::removeSelection));
        root.addView(selecting, MATCH_PARENT, WRAP_CONTENT);

        search = new EditText(screen);
        search.setHint(R.string.video_title_hint);
        search.setSingleLine();
        search.setId(R.id.library_search);
        search.setVisibility(View.GONE);
        screen.pad(search, 20, 12);
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        actions.search(s.toString());
                    }
                });
        root.addView(new VoiceField(screen, search), MATCH_PARENT, WRAP_CONTENT);

        tabs = screen.box(false);
        tabs.setPaddingRelative(screen.dp(18), screen.dp(8), screen.dp(4), screen.dp(8));
        all = tab(R.string.all_videos, false);
        stars = tab(R.string.favorites, true);
        view = screen.icon(R.drawable.ic_grid, R.string.view, actions::view);
        tabs.addView(view);
        root.addView(tabs, MATCH_PARENT, WRAP_CONTENT);
    }

    private TextView tab(int label, boolean favorites) {
        TextView tab = screen.heading(screen.getString(label), 15);
        tab.setMinHeight(screen.dp(48));
        tab.setOnClickListener(v -> actions.favorites(favorites));
        screen.flex(tabs, tab);
        return tab;
    }

    /** Null while the search is closed. */
    String query() {
        return search.getVisibility() == View.VISIBLE ? search.getText().toString() : null;
    }

    void restore(String query) {
        if (query == null) return;
        search.setVisibility(View.VISIBLE);
        search.setText(query);
    }

    void openSearch() {
        search.setVisibility(View.VISIBLE);
        search.requestFocus();
    }

    private void toggleSearch() {
        boolean show = search.getVisibility() != View.VISIBLE;
        search.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) search.requestFocus();
        else {
            search.setText("");
            screen.getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
    }

    /** Returns false if the search was not open. */
    boolean closeSearch() {
        if (search.getVisibility() != View.VISIBLE) return false;
        toggleSearch();
        return true;
    }

    void show(Filter filter, LibraryPreferences.View mode, int selected, boolean starred) {
        normal.setVisibility(selected == 0 ? View.VISIBLE : View.GONE);
        selecting.setVisibility(selected == 0 ? View.GONE : View.VISIBLE);
        count.setText(String.format(Locale.ROOT, "%d", selected));
        count.setContentDescription(
                screen.getResources().getQuantityString(R.plurals.selected, selected, selected));
        restart.setVisibility(selected == 1 ? View.VISIBLE : View.GONE);
        heart().setContentDescription(
                screen.getString(starred ? R.string.favorite_remove : R.string.favorite_add));
        heart().setColorFilter(starred ? screen.palette.accent() : screen.palette.text());
        for (TextView tab : new TextView[] {all, stars}) {
            boolean active = (tab == stars) == filter.favorites();
            tab.setBackground(screen.tile(active ? screen.palette.surface() : screen.palette.background(), 12));
            tab.setTextColor(active ? screen.palette.accent() : screen.palette.muted());
            tab.setSelected(active);
        }
        this.filter.setColorFilter(filter.active() ? screen.palette.accent() : screen.palette.text());
        this.filter.setContentDescription(
                screen.getString(filter.active() ? R.string.filter_active : R.string.filter));
        view.setImageResource(
                switch (mode) {
                    case LIST -> R.drawable.ic_list;
                    case GRID -> R.drawable.ic_grid;
                    case FOLDERS -> R.drawable.ic_folders;
                    case POSTERS -> R.drawable.ic_library;
                });
    }

    private ImageButton heart() {
        return (ImageButton) selecting.getChildAt(selecting.getChildCount() - 2);
    }
}

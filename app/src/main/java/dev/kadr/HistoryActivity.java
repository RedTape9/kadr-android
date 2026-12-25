package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import java.util.*;

/** What was watched, by day. */
public final class HistoryActivity extends Screen {
    private static final long WEEK = 7 * 24 * 3_600_000L;
    private final List<Object> rows = new ArrayList<>();
    private final Rows adapter = new Rows();
    private TextView summary;
    private StateView empty;
    private ImageButton clear;
    private Switch incognito;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = box(true);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.history), 22);
        single(title);
        pad(title, 10, 0);
        flex(header, title);
        clear = icon(R.drawable.ic_delete, R.string.history_clear, this::askToClear);
        header.addView(clear);
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        root.addView(incognitoRow(), MATCH_PARENT, WRAP_CONTENT);
        summary = text("", 13, palette.muted());
        summary.setGravity(Gravity.START);
        summary.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        pad(summary, 18, 8);
        root.addView(summary, MATCH_PARENT, WRAP_CONTENT);
        FrameLayout body = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setItemsCanFocus(true);
        // Only what is in it can be chosen.
        list.setFocusable(false);
        list.setAdapter(adapter);
        body.addView(list, MATCH_PARENT, MATCH_PARENT);
        empty = new StateView(this);
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
        empty.loading();
        flex(root, body);
        safeArea(root);
        setContentView(root);
    }

    private View incognitoRow() {
        LinearLayout row = box(false);
        pad(row, 18, 8);
        row.setMinimumHeight(dp(56));
        row.setBackground(tile(palette.background(), 12));
        row.setFocusable(true);
        LinearLayout texts = box(true);
        for (TextView line :
                new TextView[] {
                    heading(getString(R.string.incognito), 16),
                    text(getString(R.string.incognito_summary), 13, palette.muted())
                }) {
            line.setGravity(Gravity.START);
            line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            line.setPadding(0, dp(2), dp(8), dp(2));
            texts.addView(line, MATCH_PARENT, WRAP_CONTENT);
        }
        flex(row, texts);
        incognito = new Switch(this);
        incognito.setClickable(false);
        incognito.setFocusable(false);
        Spoken.toggle(row, incognito);
        row.addView(incognito);
        row.setOnClickListener(
                v -> {
                    Settings settings = app().settings;
                    settings.set(
                            HistoryPreferences.INCOGNITO,
                            !settings.get(HistoryPreferences.INCOGNITO));
                    refresh();
                });
        return row;
    }

    protected void onResume() {
        super.onResume();
        app().library.whenReady(this::refresh);
    }

    private void refresh() {
        incognito.setChecked(app().settings.get(HistoryPreferences.INCOGNITO));
        rows.clear();
        String day = "";
        for (History.Entry entry : app().history.entries()) {
            if (app().iptv.parental.hides(entry.name())) continue;
            String its = Texts.date(this, entry.started());
            if (!its.equals(day)) rows.add(its);
            day = its;
            rows.add(entry);
        }
        long minutes = app().history.watched(System.currentTimeMillis() - WEEK) / 60_000;
        summary.setText(
                getString(
                        R.string.history_week,
                        Texts.number(this, minutes / 60),
                        Texts.number(this, minutes % 60)));
        summary.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setVisibility(rows.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        if (!rows.isEmpty()) empty.hide();
        else
            empty.show(
                    R.drawable.ic_restart,
                    R.string.history_empty,
                    R.string.state_history_hint,
                    R.string.films_to_library,
                    () -> Navigation.open(this, Destination.LIBRARY));
        adapter.notifyDataSetChanged();
    }

    private void askToClear() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.history_clear)
                .setMessage(R.string.history_clear_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.remove,
                        (dialog, button) -> {
                            app().history.clear();
                            refresh();
                        })
                .show();
    }

    private void open(History.Entry entry) {
        if (app().library.get(entry.name()) == null || app().files.get(entry.name()).missing())
            toast(R.string.file_missing);
        else play(entry.name(), List.of(entry.name()));
    }

    /** The recognized name where there is one. */
    private String name(History.Entry entry) {
        Video video = app().library.get(entry.name());
        if (video == null)
            return entry.title().isEmpty() ? getString(R.string.video) : entry.title();
        if (app().metadata.work(entry.name()) == null) return Texts.title(this, video);
        Titles.Title title = app().metadata.titles().group(List.of(video)).get(0);
        Titles.Part part = title.parts().get(0);
        return part.episode() == null
                ? title.name()
                : title.name()
                        + "  ·  "
                        + TitleTexts.season(this, part.season())
                        + "  ·  "
                        + TitleTexts.episode(this, part);
    }

    private String status(History.Entry entry) {
        String time = Texts.clock(this, entry.started());
        if (entry.finished()) return time + "  ·  " + getString(R.string.filter_finished);
        if (entry.duration() <= 0) return time;
        return time
                + "  ·  "
                + Texts.ltr(
                        this,
                        Playback.time(entry.position())
                                + "  /  "
                                + Playback.time(entry.duration()));
    }

    private final class Rows extends BaseAdapter {
        public int getCount() {
            return rows.size();
        }

        public Object getItem(int index) {
            return rows.get(index);
        }

        public long getItemId(int index) {
            return index;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int index) {
            return rows.get(index) instanceof History.Entry ? 1 : 0;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int index) {
            return false; // The parts of a row react by themselves.
        }

        public View getView(int index, View reused, ViewGroup parent) {
            if (!(rows.get(index) instanceof History.Entry entry)) {
                TextView day = reused instanceof TextView known ? known : heading("", 14);
                day.setTextColor(palette.accent());
                Spoken.heading(day);
                single(day);
                pad(day, 18, 10);
                day.setText(rows.get(index).toString());
                return day;
            }
            LinearLayout row = box(false);
            row.setPaddingRelative(dp(18), dp(4), dp(6), dp(4));
            LinearLayout texts = box(true);
            texts.setMinimumHeight(dp(52));
            texts.setFocusable(true);
            texts.setBackground(tile(palette.background(), 12));
            TextView name = heading(name(entry), 15);
            TextView status = text(status(entry), 13, palette.muted());
            for (TextView line : new TextView[] {name, status}) {
                line.setGravity(Gravity.START);
                line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                line.setPadding(0, dp(3), 0, dp(3));
                texts.addView(line, MATCH_PARENT, WRAP_CONTENT);
            }
            texts.setOnClickListener(v -> open(entry));
            flex(row, texts);
            ImageButton remove =
                    icon(
                            R.drawable.ic_close,
                            R.string.history_remove,
                            () -> {
                                app().history.remove(entry.id());
                                refresh();
                            });
            remove.setContentDescription(
                    getString(R.string.history_remove) + ": " + name.getText());
            row.addView(remove, dp(48), dp(48));
            return row;
        }
    }
}

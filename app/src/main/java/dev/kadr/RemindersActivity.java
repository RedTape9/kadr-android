package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Programme;

import java.util.*;

/** All reminders and keywords. */
public final class RemindersActivity extends Screen {
    private Reminders reminders;
    private LinearLayout content;
    private int generation;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        reminders = app().reminders;
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        pad(header, 6, 4);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.remind_title), 20);
        single(title);
        pad(title, 6, 0);
        flex(header, title);
        root.addView(header, MATCH_PARENT, dp(56));
        ScrollView scroll = new Scroller(this);
        content = box(true);
        content.setGravity(Gravity.TOP);
        pad(content, 16, 0);
        scroll.addView(content);
        flex(root, scroll);
        setContentView(root);
    }

    /** What is needed may have been allowed meanwhile. */
    protected void onResume() {
        super.onResume();
        reload();
    }

    /** Everything found for one keyword. */
    private record Found(Keywords.Keyword keyword, List<IptvGuides.Hit> hits) {}

    private void reload() {
        int current = ++generation;
        long now = System.currentTimeMillis();
        reminders.list(
                planned ->
                        app()
                                .iptv
                                .<List<Found>>keywords(
                                        keywords -> {
                                            List<Found> found = new ArrayList<>();
                                            for (Keywords.Keyword each : keywords.list())
                                                found.add(new Found(each, keywords.hits(each, now)));
                                            return found;
                                        },
                                        List.of(),
                                        found -> {
                                            if (current != generation || isDestroyed()) return;
                                            show(planned, found, now);
                                        }));
    }

    private void show(List<Appointment> planned, List<Found> keywords, long now) {
        content.removeAllViews();
        if (!planned.isEmpty() || !keywords.isEmpty()) permissions();
        for (Appointment each : planned) {
            String when =
                    GuideTexts.longDay(this, each.start(), now)
                            + "  ·  "
                            + getString(
                                    R.string.remind_starts,
                                    Texts.clock(this, each.start()),
                                    each.channel());
            LinearLayout row = row(each.title(), when, null);
            row.addView(
                    icon(
                            R.drawable.ic_delete,
                            R.string.remind_remove,
                            () -> reminders.remove(each, this::reload)));
        }
        if (planned.isEmpty()) note(getString(R.string.remind_none), null);
        TextView title = heading(getString(R.string.keywords), 17);
        single(title);
        title.setPadding(0, dp(22), 0, dp(4));
        content.addView(title, MATCH_PARENT, WRAP_CONTENT);
        note(getString(R.string.keyword_hint), null);
        for (Found each : keywords) {
            int count = each.hits().size();
            LinearLayout row =
                    row(
                            each.keyword().text(),
                            getResources().getQuantityString(R.plurals.keyword_hits, count, count),
                            count == 0 ? null : () -> hits(each));
            row.addView(
                    icon(
                            R.drawable.ic_delete,
                            R.string.keyword_remove,
                            () -> remove(each.keyword())));
        }
        TextView add = button(getString(R.string.keyword_add));
        add.setOnClickListener(v -> add());
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        place.setMargins(0, dp(12), 0, dp(20));
        content.addView(add, place);
    }

    /** Both can be missing without the user having noticed. */
    private void permissions() {
        if (!reminders.allowed()) note(getString(R.string.remind_notifications), this::allow);
        if (Build.VERSION.SDK_INT >= 31 && !new Alarms(this).exact())
            note(
                    getString(R.string.remind_exact),
                    () ->
                            startActivity(
                                    new Intent(
                                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            Uri.fromParts("package", getPackageName(), null))));
    }

    private void allow() {
        startActivity(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    /** Asks once the first reminder shows what it is for. */
    static void ask(Screen screen) {
        if (Build.VERSION.SDK_INT >= 33 && !screen.app().reminders.allowed())
            screen.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 0);
    }

    private void note(String text, Runnable action) {
        TextView note = text(text, 14, action == null ? palette.muted() : palette.accent());
        note.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        note.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        note.setLineSpacing(dp(3), 1);
        pad(note, 0, 8);
        if (action != null) {
            note.setMinHeight(dp(48));
            note.setFocusable(true);
            note.setOnClickListener(v -> action.run());
        }
        content.addView(note, MATCH_PARENT, WRAP_CONTENT);
    }

    private LinearLayout row(String title, String more, Runnable open) {
        LinearLayout row = box(false);
        row.setMinimumHeight(dp(56));
        LinearLayout texts = box(true);
        pad(texts, 0, 6);
        TextView name = heading(title, 16);
        single(name);
        texts.addView(name, MATCH_PARENT, WRAP_CONTENT);
        TextView facts = text(more, 13, palette.muted());
        facts.setGravity(Gravity.START);
        facts.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        facts.setPadding(0, dp(4), 0, 0);
        texts.addView(facts, MATCH_PARENT, WRAP_CONTENT);
        if (open != null) {
            texts.setFocusable(true);
            texts.setBackground(tile(palette.background(), 10));
            texts.setOnClickListener(v -> open.run());
        }
        flex(row, texts);
        content.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return row;
    }

    private void hits(Found found) {
        long now = System.currentTimeMillis();
        String[] labels = new String[found.hits().size()];
        for (int i = 0; i < labels.length; i++) {
            IptvGuides.Hit hit = found.hits().get(i);
            Programme programme = hit.programme();
            labels[i] =
                    GuideTexts.longDay(this, programme.start(), now)
                            + "  ·  "
                            + Texts.clock(this, programme.start())
                            + "\n"
                            + programme.title()
                            + "  ·  "
                            + hit.channel().name();
        }
        new AlertDialog.Builder(this)
                .setTitle(found.keyword().text())
                .setItems(
                        labels,
                        (dialog, index) -> {
                            IptvGuides.Hit hit = found.hits().get(index);
                            ProgrammeDetails.show(
                                    new ScreenHost(this, this::reload),
                                    new Broadcast(hit.channel(), hit.programme()),
                                    ScreenHost.live(hit.channel()));
                        })
                .show();
    }

    private void add() {
        Form form = new Form(this, getString(R.string.keyword_add));
        EditText text = form.field(R.string.keywords, "", Form.NAME);
        form.show(
                R.string.iptv_add,
                () -> {
                    String wanted = Form.text(text);
                    if (wanted.isEmpty()) return form.invalid(text, R.string.iptv_missing);
                    ask(this);
                    long now = System.currentTimeMillis();
                    app().iptv
                            .keywords(
                                    keywords -> {
                                        keywords.add(wanted, now);
                                        return true;
                                    },
                                    false,
                                    done -> reload());
                    return true;
                });
    }

    private void remove(Keywords.Keyword keyword) {
        app().iptv
                .keywords(
                        keywords -> {
                            keywords.remove(keyword.id());
                            return true;
                        },
                        false,
                        done -> reload());
    }
}

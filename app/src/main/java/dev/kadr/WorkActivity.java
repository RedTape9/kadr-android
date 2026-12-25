package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import java.util.*;

/** Shows a film, or a series with its seasons. */
public final class WorkActivity extends Screen {
    private static final String VIDEO = "video";
    private final Runnable changed = this::refresh;
    private LinearLayout content;
    private String video;
    private Titles.Title title;

    static void open(Screen screen, Titles.Title title) {
        // The key of a title changes when it is recognized, its videos stay.
        screen.startActivity(
                new Intent(screen, WorkActivity.class)
                        .putExtra(VIDEO, title.parts().get(0).video().uri()));
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        video = getIntent().getStringExtra(VIDEO);
        LinearLayout root = box(true);
        LinearLayout header = box(false);
        pad(header, 6, 6);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        flex(header, text("", 15, WHITE));
        header.addView(icon(R.drawable.ic_more, R.string.more, this::menu));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        content = box(true);
        content.setGravity(Gravity.TOP);
        content.setPaddingRelative(dp(18), 0, dp(18), dp(24));
        ScrollView scroll = new Scroller(this);
        scroll.addView(content);
        flex(root, scroll);
        safeArea(root);
        setContentView(root);
        app().metadata.listen(changed);
    }

    protected void onResume() {
        super.onResume();
        app().library.whenReady(this::refresh);
    }

    protected void onDestroy() {
        app().metadata.unlisten(changed);
        super.onDestroy();
    }

    private void refresh() {
        Video known = video == null ? null : app().library.get(video);
        if (known == null) {
            finish();
            return;
        }
        Titles titles = app().metadata.titles();
        title = titles.find(titles.key(known), app().library.list("", false));
        content.removeAllViews();
        setTitle(TitleTexts.name(this, title));
        head();
        MediaWork work = title.work();
        if (work != null) {
            if (!work.plot().isEmpty()) paragraph(work.plot(), 15, WHITE);
            if (!work.cast().isEmpty())
                paragraph(
                        getString(R.string.title_cast, String.join(", ", work.cast())), 13, MUTED);
            if (work.trailer().startsWith("https://")) trailer(work.trailer());
        }
        if (title.series()) title.seasons().forEach(this::season);
        else if (title.parts().size() > 1)
            for (Titles.Part part : title.parts())
                row(part, Texts.title(this, part.video()), "");
        if (work != null)
            paragraph(
                    getString(
                            work.ref().origin() == MediaWork.Origin.TMDB
                                    ? R.string.title_from_tmdb
                                    : R.string.title_from_file),
                    12,
                    MUTED);
        ServiceException.Reason problem = app().metadata.problem();
        if (work == null && problem != null)
            paragraph(TitleTexts.problem(this, problem), 13, MUTED);
    }

    private void head() {
        LinearLayout head = box(false);
        head.setGravity(Gravity.TOP);
        ImageView poster = new ImageView(this);
        poster.setBackground(tile(PANEL, 11));
        poster.setClipToOutline(true);
        app().workPosters.show(poster, title);
        head.addView(poster, dp(116), dp(172));
        LinearLayout texts = box(true);
        texts.setGravity(Gravity.TOP);
        texts.setPaddingRelative(dp(16), 0, 0, 0);
        line(texts, heading(TitleTexts.name(this, title), 21));
        String facts = TitleTexts.facts(this, title);
        if (!facts.isEmpty()) line(texts, text(facts, 13, MUTED));
        Titles.Part next = next();
        TextView play =
                heading(
                        next.video().position() > 0
                                ? getString(
                                        R.string.title_continue,
                                        Playback.time(next.video().position()))
                                : getString(R.string.play),
                        15);
        play.setTextColor(INK);
        play.setMinHeight(dp(48));
        play.setBackground(tile(MINT, 16));
        pad(play, 12, 6);
        play.setOnClickListener(v -> play(next));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        size.topMargin = dp(10);
        texts.addView(play, size);
        if (title.series()) {
            String place =
                    TitleTexts.season(this, next.season())
                            + "  ·  "
                            + TitleTexts.episode(this, next);
            line(texts, text(place, 13, MUTED));
        }
        flex(head, texts);
        content.addView(head, MATCH_PARENT, WRAP_CONTENT);
    }

    private void line(LinearLayout to, TextView line) {
        line.setGravity(Gravity.START);
        line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        line.setPadding(0, dp(5), 0, dp(3));
        to.addView(line, MATCH_PARENT, WRAP_CONTENT);
    }

    private void paragraph(String text, int size, int color) {
        TextView view = text(text, size, color);
        view.setLineSpacing(dp(3), 1);
        view.setGravity(Gravity.START);
        view.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        view.setPadding(0, dp(12), 0, 0);
        content.addView(view, MATCH_PARENT, WRAP_CONTENT);
    }

    private void trailer(String address) {
        TextView link = heading(getString(R.string.title_trailer), 15);
        link.setTextColor(MINT);
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setMinHeight(dp(48));
        link.setFocusable(true);
        link.setOnClickListener(v -> browse(address));
        content.addView(link, WRAP_CONTENT, WRAP_CONTENT);
    }

    private void season(int number, List<Titles.Part> parts) {
        TextView heading = heading(TitleTexts.season(this, number), 17);
        Spoken.heading(heading);
        heading.setGravity(Gravity.START);
        heading.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        heading.setPadding(0, dp(20), 0, dp(6));
        content.addView(heading, MATCH_PARENT, WRAP_CONTENT);
        for (Titles.Part part : parts)
            row(part, TitleTexts.episode(this, part), part.episode().plot());
    }

    private void row(Titles.Part part, String name, String plot) {
        Video entry = part.video();
        LinearLayout row = box(false);
        row.setMinimumHeight(dp(56));
        row.setBackground(tile(INK, 14));
        row.setFocusable(true);
        row.setPadding(0, dp(8), 0, dp(8));
        LinearLayout texts = box(true);
        line(texts, heading(name, 15));
        String status = status(entry);
        if (!status.isEmpty()) line(texts, text(status, 12, MUTED));
        if (!plot.isEmpty()) {
            TextView more = text(plot, 13, MUTED);
            line(texts, more);
        }
        flex(row, texts);
        if (app().files.get(entry.uri()).watched()) {
            ImageView mark = new ImageView(this);
            mark.setImageResource(R.drawable.ic_check);
            mark.setColorFilter(MINT);
            mark.setContentDescription(getString(R.string.filter_finished));
            row.addView(mark, dp(24), dp(24));
        }
        row.setOnClickListener(v -> play(part));
        content.addView(row, MATCH_PARENT, WRAP_CONTENT);
    }

    private String status(Video entry) {
        if (app().files.get(entry.uri()).missing()) return getString(R.string.file_missing);
        String length = entry.duration() > 0 ? Playback.time(entry.duration()) : "";
        return entry.position() > 0
                ? Playback.time(entry.position()) + "  /  " + length
                : length;
    }

    /** The started episode, or the first one after the last that was watched. */
    private Titles.Part next() {
        Titles.Part started = null;
        int after = 0;
        for (int i = 0; i < title.parts().size(); i++) {
            Titles.Part part = title.parts().get(i);
            if (part.video().position() > 0
                    && (started == null || part.video().seen() > started.video().seen()))
                started = part;
            if (app().files.get(part.video().uri()).watched()) after = i + 1;
        }
        if (started != null) return started;
        return title.parts().get(after < title.parts().size() ? after : 0);
    }

    /** Further episodes follow by themselves; other files of a film do not. */
    private void play(Titles.Part part) {
        String uri = part.video().uri();
        if (app().files.get(uri).missing()) {
            toast(R.string.file_missing);
            return;
        }
        List<String> queue = new ArrayList<>();
        for (Titles.Part each : title.series() ? title.parts() : List.of(part))
            if (!app().files.get(each.video().uri()).missing()) queue.add(each.video().uri());
        play(uri, queue);
    }

    private void menu() {
        if (title != null) new CorrectionDialog(this, title).menu();
    }
}

package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import java.util.*;

/** What is known about a film, or a series with its seasons, and how to play it. */
final class WorkPane {
    final ScrollView view;
    private final Screen screen;
    private final LinearLayout content;
    private Titles.Title title;
    private boolean offering;

    /**
     * @param room for the pane in dp
     */
    WorkPane(Screen screen, int room) {
        this.screen = screen;
        content = screen.box(true);
        content.setGravity(Gravity.TOP);
        int edge = Math.max(18, (room - Panes.size(screen, R.integer.text_most)) / 2);
        content.setPaddingRelative(screen.dp(edge), 0, screen.dp(edge), screen.dp(24));
        view = new Scroller(screen);
        view.addView(content);
    }

    /** Null while nothing is shown. */
    String name() {
        return title == null ? null : TitleTexts.name(screen, title);
    }

    /** For screens without a header that has it. */
    void offerMenu() {
        offering = true;
    }

    void menu() {
        if (title != null) new CorrectionDialog(screen, title).menu();
    }

    /** Goes on where it was left. */
    void play() {
        if (title != null) play(next());
    }

    /**
     * @param video of the title; it stays when the title is recognized as something else
     * @return false if it is no longer there
     */
    boolean show(String video) {
        Video known = video == null ? null : screen.app().library.get(video);
        if (known == null) return false;
        Titles titles = screen.app().metadata.titles();
        title = titles.find(titles.key(known), screen.app().library.list("", false));
        content.removeAllViews();
        head();
        MediaWork work = title.work();
        if (work != null) {
            if (!work.plot().isEmpty()) paragraph(work.plot(), 15, screen.palette.text());
            if (!work.cast().isEmpty())
                paragraph(
                        screen.getString(R.string.title_cast, String.join(", ", work.cast())), 13, screen.palette.muted());
            if (work.trailer().startsWith("https://")) trailer(work.trailer());
        }
        if (title.series()) title.seasons().forEach(this::season);
        else if (title.parts().size() > 1)
            for (Titles.Part part : title.parts())
                row(part, Texts.title(screen, part.video()), "");
        if (work != null)
            paragraph(
                    screen.getString(
                            work.ref().origin() == MediaWork.Origin.TMDB
                                    ? R.string.title_from_tmdb
                                    : R.string.title_from_file),
                    12,
                    screen.palette.muted());
        ServiceException.Reason problem = screen.app().metadata.problem();
        if (work == null && problem != null)
            paragraph(TitleTexts.problem(screen, problem), 13, screen.palette.muted());
        return true;
    }

    private void head() {
        LinearLayout head = screen.box(false);
        head.setGravity(Gravity.TOP);
        ImageView poster = new ImageView(screen);
        poster.setBackground(screen.tile(screen.palette.surface(), 12));
        poster.setClipToOutline(true);
        screen.app().workPosters.show(poster, title);
        LinearLayout texts = screen.box(true);
        texts.setGravity(Gravity.TOP);
        if (screen.app().metadata.poster(title).isEmpty()) {
            // A picture of the video itself is wide.
            content.addView(poster, MATCH_PARENT, screen.dp(190));
            texts.setPadding(0, screen.dp(12), 0, 0);
        } else {
            head.addView(poster, screen.dp(116), screen.dp(172));
            texts.setPaddingRelative(screen.dp(16), 0, 0, 0);
        }
        line(texts, screen.heading(TitleTexts.name(screen, title), 21));
        String facts = TitleTexts.facts(screen, title);
        if (!facts.isEmpty()) line(texts, screen.text(facts, 13, screen.palette.muted()));
        Titles.Part next = next();
        TextView play =
                screen.heading(
                        next.video().position() > 0
                                ? screen.getString(
                                        R.string.title_continue,
                                        Playback.time(next.video().position()))
                                : screen.getString(R.string.play),
                        15);
        play.setTextColor(screen.palette.onAccent());
        play.setMinHeight(screen.dp(48));
        play.setBackground(screen.tile(screen.palette.accent(), 12));
        screen.pad(play, 12, 6);
        play.setOnClickListener(v -> play(next));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        size.topMargin = screen.dp(10);
        LinearLayout row = null;
        if (offering) {
            LinearLayout actions = screen.box(false);
            screen.flex(actions, play);
            ImageButton more = screen.icon(R.drawable.ic_more, R.string.more, this::menu);
            more.setBackground(screen.tile(screen.palette.surface(), 12));
            LinearLayout.LayoutParams place =
                    new LinearLayout.LayoutParams(screen.dp(48), screen.dp(48));
            place.setMarginStart(screen.dp(8));
            actions.addView(more, place);
            row = actions;
        } else texts.addView(play, size);
        if (title.series()) {
            String place =
                    TitleTexts.season(screen, next.season())
                            + "  ·  "
                            + TitleTexts.episode(screen, next);
            line(texts, screen.text(place, 13, screen.palette.muted()));
        }
        screen.flex(head, texts);
        content.addView(head, MATCH_PARENT, WRAP_CONTENT);
        // Beside a poster there is hardly room for two buttons.
        if (row != null) content.addView(row, size);
    }

    private void line(LinearLayout to, TextView line) {
        line.setGravity(Gravity.START);
        line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        line.setPadding(0, screen.dp(5), 0, screen.dp(3));
        to.addView(line, MATCH_PARENT, WRAP_CONTENT);
    }

    private void paragraph(String text, int size, int color) {
        TextView view = screen.text(text, size, color);
        view.setLineSpacing(screen.dp(3), 1);
        view.setGravity(Gravity.START);
        view.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        view.setPadding(0, screen.dp(12), 0, 0);
        content.addView(view, MATCH_PARENT, WRAP_CONTENT);
    }

    private void trailer(String address) {
        TextView link = screen.heading(screen.getString(R.string.title_trailer), 15);
        link.setTextColor(screen.palette.accent());
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setMinHeight(screen.dp(48));
        link.setFocusable(true);
        link.setOnClickListener(v -> screen.browse(address));
        content.addView(link, WRAP_CONTENT, WRAP_CONTENT);
    }

    private void season(int number, List<Titles.Part> parts) {
        TextView heading = screen.heading(TitleTexts.season(screen, number), 17);
        Spoken.heading(heading);
        heading.setGravity(Gravity.START);
        heading.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        heading.setPadding(0, screen.dp(20), 0, screen.dp(6));
        content.addView(heading, MATCH_PARENT, WRAP_CONTENT);
        for (Titles.Part part : parts)
            row(part, TitleTexts.episode(screen, part), part.episode().plot());
    }

    private void row(Titles.Part part, String name, String plot) {
        Video entry = part.video();
        LinearLayout row = screen.box(false);
        row.setMinimumHeight(screen.dp(56));
        row.setBackground(screen.tile(screen.palette.background(), 12));
        row.setFocusable(true);
        row.setPadding(0, screen.dp(8), 0, screen.dp(8));
        LinearLayout texts = screen.box(true);
        line(texts, screen.heading(name, 15));
        String status = status(entry);
        if (!status.isEmpty()) line(texts, screen.text(status, 12, screen.palette.muted()));
        if (!plot.isEmpty()) {
            TextView more = screen.text(plot, 13, screen.palette.muted());
            line(texts, more);
        }
        screen.flex(row, texts);
        if (screen.app().files.get(entry.uri()).watched()) {
            ImageView mark = new ImageView(screen);
            mark.setImageResource(R.drawable.ic_check);
            mark.setColorFilter(screen.palette.accent());
            mark.setContentDescription(screen.getString(R.string.filter_finished));
            row.addView(mark, screen.dp(24), screen.dp(24));
        }
        row.setOnClickListener(v -> play(part));
        content.addView(row, MATCH_PARENT, WRAP_CONTENT);
    }

    private String status(Video entry) {
        if (screen.app().files.get(entry.uri()).missing()) return screen.getString(R.string.file_missing);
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
            if (screen.app().files.get(part.video().uri()).watched()) after = i + 1;
        }
        if (started != null) return started;
        return title.parts().get(after < title.parts().size() ? after : 0);
    }

    /** Further episodes follow by themselves; other files of a film do not. */
    private void play(Titles.Part part) {
        String uri = part.video().uri();
        if (screen.app().files.get(uri).missing()) {
            screen.toast(R.string.file_missing);
            return;
        }
        List<String> queue = new ArrayList<>();
        for (Titles.Part each : title.series() ? title.parts() : List.of(part))
            if (!screen.app().files.get(each.video().uri()).missing()) queue.add(each.video().uri());
        screen.play(uri, queue);
    }
}

package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

/** A film or series of the library or of a TV source: its picture with the name below. */
final class PosterCard {
    /** Width of a poster in a shelf, in dp. */
    static final int POSTER = 116, WIDE = 212;

    interface Actions {
        void open(Titles.Title title);

        void open(IptvEntry entry);

        void hold(Titles.Title title);

        void hold(IptvEntry entry);
    }

    final LinearLayout view;
    private final Screen screen;
    private final Actions actions;
    private final boolean wide;
    private final ImageView picture;
    private final TextView name, note;
    private final ProgressBar progress;

    /**
     * @param width of the picture in dp
     */
    PosterCard(Screen screen, Actions actions, int width, boolean wide) {
        this.screen = screen;
        this.actions = actions;
        this.wide = wide;
        view = screen.box(true);
        view.setGravity(Gravity.TOP);
        screen.pad(view, 6, 6);
        view.setBackground(screen.tile(screen.palette.background(), 12));
        view.setFocusable(true);
        picture = new ImageView(screen);
        picture.setBackground(screen.tile(screen.palette.surface(), 10));
        picture.setClipToOutline(true);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.addView(picture, MATCH_PARENT, screen.dp(wide ? width * 9 / 16 : width * 3 / 2));
        progress = new ProgressBar(screen, null, android.R.attr.progressBarStyleHorizontal);
        progress.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams line =
                new LinearLayout.LayoutParams(MATCH_PARENT, screen.dp(4));
        line.topMargin = screen.dp(6);
        if (wide) view.addView(progress, line);
        name = screen.heading("", 14);
        screen.single(name);
        if (!wide) {
            // Posters are narrow, and names are what people look for.
            name.setSingleLine(false);
            name.setMaxLines(screen.large() ? 4 : 2);
        }
        name.setPadding(0, screen.dp(8), 0, 0);
        view.addView(name, MATCH_PARENT, WRAP_CONTENT);
        note = screen.text("", 12, screen.palette.muted());
        screen.single(note);
        note.setPadding(0, screen.dp(4), 0, screen.dp(2));
        view.addView(note, MATCH_PARENT, WRAP_CONTENT);
    }

    /** Not read yet. */
    void clear() {
        show("", "");
        picture.setTag(null);
        picture.setImageDrawable(null);
        view.setClickable(false);
        view.setLongClickable(false);
    }

    void show(Titles.Title title) {
        Video latest = TitleShelves.latest(title);
        show(TitleTexts.name(screen, title), note(title, latest));
        if (wide) {
            screen.app().thumbnails.show(picture, latest.uri());
            progress.setProgress(
                    latest.duration() > 0
                            ? (int) (100 * latest.position() / latest.duration())
                            : 0);
        } else screen.app().workPosters.show(picture, title);
        view.setOnClickListener(v -> actions.open(title));
        view.setOnLongClickListener(
                v -> {
                    actions.hold(title);
                    return true;
                });
    }

    private String note(Titles.Title title, Video latest) {
        if (!wide || !title.series()) return TitleTexts.note(screen, title);
        for (Titles.Part part : title.parts())
            if (part.video().uri().equals(latest.uri()))
                return TitleTexts.season(screen, part.season())
                        + " · "
                        + TitleTexts.episode(screen, part);
        return "";
    }

    void show(IptvEntry entry) {
        // The picture could be what must not be seen.
        boolean locked = entry.locked() && !screen.app().iptv.parental.unlocked();
        show(entry.name(), locked ? screen.getString(R.string.profile_locked) : "");
        screen.app()
                .covers
                .show(
                        picture,
                        locked ? "" : entry.logo(),
                        locked ? R.drawable.ic_lock : R.drawable.ic_film);
        view.setOnClickListener(v -> actions.open(entry));
        view.setOnLongClickListener(
                v -> {
                    actions.hold(entry);
                    return true;
                });
    }

    private void show(String title, String more) {
        name.setText(title);
        note.setText(more);
    }
}

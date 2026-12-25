package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.View;
import android.widget.*;

import dev.kadr.iptv.Programme;

/** One reusable line: logo, number, name and what is on. */
final class EntryRow {
    final LinearLayout view;
    private final Screen screen;
    private final Logos logos;
    private final ImageView logo, mark;
    private final TextView number, name, programme;
    private final ProgressBar progress;

    EntryRow(Screen screen, Logos logos) {
        this.screen = screen;
        this.logos = logos;
        view = screen.box(false);
        view.setPadding(screen.dp(14), screen.dp(8), screen.dp(14), screen.dp(8));
        view.setMinimumHeight(screen.dp(64));
        view.setTag(this);
        logo = new ImageView(screen);
        logo.setBackground(screen.tile(screen.palette.surface(), 9));
        screen.pad(logo, 4, 4);
        view.addView(logo, screen.dp(60), screen.dp(44));
        LinearLayout texts = screen.box(true);
        screen.pad(texts, 12, 0);
        LinearLayout title = screen.box(false);
        number = screen.text("", 13, screen.palette.muted());
        number.setPaddingRelative(0, 0, screen.dp(7), 0);
        title.addView(number);
        name = screen.heading("", 16);
        screen.single(name);
        screen.flex(title, name);
        texts.addView(title, MATCH_PARENT, WRAP_CONTENT);
        programme = screen.text("", 13, screen.palette.muted());
        screen.single(programme);
        programme.setPadding(0, screen.dp(4), 0, 0);
        texts.addView(programme, MATCH_PARENT, WRAP_CONTENT);
        progress =
                new ProgressBar(screen, null, android.R.attr.progressBarStyleHorizontal);
        LinearLayout.LayoutParams line =
                new LinearLayout.LayoutParams(MATCH_PARENT, screen.dp(4));
        line.topMargin = screen.dp(6);
        texts.addView(progress, line);
        screen.flex(view, texts);
        mark = new ImageView(screen);
        view.addView(mark, screen.dp(24), screen.dp(24));
    }

    /** Still being read. */
    void clear() {
        logos.show(logo, "", R.drawable.ic_tv);
        name.setText("");
        view.setContentDescription(null);
        for (View each : new View[] {number, programme, progress})
            each.setVisibility(View.GONE);
        mark.setVisibility(View.INVISIBLE);
        view.setBackground(null);
    }

    /**
     * @param programme what is on, or null
     */
    void show(
            IptvEntry entry,
            Programme programme,
            boolean playing,
            boolean selecting,
            boolean selected) {
        // Posters are upright.
        boolean upright = entry.kind() != IptvKind.CHANNEL;
        logo.getLayoutParams().height = screen.dp(upright ? 72 : 44);
        logo.getLayoutParams().width = screen.dp(upright ? 50 : 60);
        logo.requestLayout();
        // The picture could be what must not be seen.
        boolean locked = entry.locked() && !screen.app().iptv.parental.unlocked();
        logos.show(logo, locked ? "" : entry.logo(), locked ? R.drawable.ic_lock : icon(entry));
        logo.setContentDescription(
                locked ? screen.getString(R.string.profile_locked) : null);
        name.setText(entry.name());
        name.setTextColor(
                playing ? screen.palette.accent() : entry.hidden() ? screen.palette.muted() : screen.palette.text());
        text(number, entry.number() > 0 ? "" + entry.number() : "");
        text(this.programme, programme == null ? "" : programme.title());
        progress.setVisibility(programme == null ? View.GONE : View.VISIBLE);
        if (programme != null) progress.setProgress(share(programme));
        view.setBackground(selected ? screen.tile(screen.palette.surface(), 0) : null);
        boolean marked = selecting ? selected : entry.favorite();
        mark.setImageResource(selecting ? R.drawable.ic_check : R.drawable.ic_heart);
        mark.setColorFilter(screen.palette.accent());
        mark.setVisibility(marked ? View.VISIBLE : View.INVISIBLE);
        mark.setContentDescription(
                marked && !selecting ? screen.getString(R.string.favorites) : null);
        view.setActivated(selected);
        Spoken.current(view, playing || selected);
    }

    /** Adds a programme that is still to come. */
    void announce(Programme coming) {
        long now = System.currentTimeMillis();
        String day =
                coming.start() - now > 12 * 3_600_000L
                        ? Texts.date(screen, coming.start()) + "  "
                        : "";
        text(programme, day + IptvTexts.line(screen, coming));
    }

    static int icon(IptvEntry entry) {
        if (entry.kind() == IptvKind.CHANNEL)
            return entry.radio() ? R.drawable.ic_radio : R.drawable.ic_tv;
        return R.drawable.ic_play;
    }

    static int share(Programme programme) {
        long length = Math.max(1, programme.stop() - programme.start());
        long passed = System.currentTimeMillis() - programme.start();
        return (int) Math.max(0, Math.min(100, 100 * passed / length));
    }

    private static void text(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }
}

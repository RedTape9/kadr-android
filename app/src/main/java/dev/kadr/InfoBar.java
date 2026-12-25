package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Programme;

import java.util.List;

/** Logo, channel, running and next programme, and what the stream consists of. */
final class InfoBar {
    static final int COLOR = 0xd8101314;
    final LinearLayout view;
    private final Screen screen;
    private final ImageView logo;
    private final TextView channel, now, next, technology;
    private final ProgressBar progress;
    private final ShiftBar shift;

    InfoBar(Screen screen) {
        this.screen = screen;
        view = screen.box(false);
        view.setBackgroundColor(COLOR);
        screen.pad(view, 14, 10);
        logo = new ImageView(screen);
        view.addView(logo, screen.dp(64), screen.dp(48));
        LinearLayout texts = screen.box(true);
        texts.setPaddingRelative(screen.dp(14), 0, 0, 0);
        channel = line(texts, screen.heading("", 17));
        now = line(texts, screen.text("", 14, screen.palette.text()));
        progress = new ProgressBar(screen, null, android.R.attr.progressBarStyleHorizontal);
        texts.addView(progress, MATCH_PARENT, screen.dp(6));
        next = line(texts, screen.text("", 13, screen.palette.muted()));
        shift = new ShiftBar(screen);
        texts.addView(shift.view, MATCH_PARENT, WRAP_CONTENT);
        technology = line(texts, screen.text("", 12, screen.palette.muted()));
        screen.flex(view, texts);
    }

    private TextView line(LinearLayout texts, TextView line) {
        screen.single(line);
        line.setPadding(0, screen.dp(2), 0, screen.dp(2));
        texts.addView(line, MATCH_PARENT, WRAP_CONTENT);
        return line;
    }

    void show(LiveTv live, PlaybackService service) {
        IptvEntry entry = live.request().entry();
        if (!entry.logo().equals(logo.getTag()))
            screen.app().logos.show(logo, entry.logo(), EntryRow.icon(entry));
        String name =
                entry.number() > 0 ? entry.number() + "  ·  " + entry.name() : entry.name();
        boolean recording =
                screen.app().recordings.of(entry) != null || service.engine.recording();
        channel.setText(recording ? "◉  " + name : name);
        channel.setContentDescription(
                recording ? name + ", " + screen.getString(R.string.record_running) : null);
        List<Programme> programmes = live.programmes();
        boolean running =
                !programmes.isEmpty()
                        && programmes.get(0).start() <= System.currentTimeMillis();
        text(now, running ? IptvTexts.line(screen, programmes.get(0)) : "");
        progress.setVisibility(running ? View.VISIBLE : View.GONE);
        if (running) progress.setProgress(EntryRow.share(programmes.get(0)));
        int following = running ? 1 : 0;
        text(
                next,
                programmes.size() > following
                        ? IptvTexts.line(screen, programmes.get(following))
                        : "");
        shift.render(live);
        text(
                technology,
                live.restricted()
                        ? screen.getString(R.string.profile_refused)
                        : live.missing() || live.occupied()
                        ? screen.getString(
                                live.occupied() ? R.string.shift_occupied : R.string.iptv_gone)
                        : IptvTexts.technology(screen, service.engine));
    }

    /** Whether the user is moving through the buffer. */
    boolean busy() {
        return shift.busy();
    }

    private static void text(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }
}

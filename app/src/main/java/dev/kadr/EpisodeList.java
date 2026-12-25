package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import java.util.Map;

/** Episodes of one season and how far they have been watched. */
final class EpisodeList extends BaseAdapter {
    private final TitleActivity screen;
    private Season season;
    private Map<String, IptvProgress.State> progress = Map.of();

    EpisodeList(TitleActivity screen) {
        this.screen = screen;
    }

    void show(Season season, Map<String, IptvProgress.State> progress) {
        this.season = season;
        this.progress = progress;
        notifyDataSetChanged();
    }

    /** Null before the first one is shown. */
    Season season() {
        return season;
    }

    Episode at(int index) {
        return index < 0 || index >= getCount() ? null : getItem(index);
    }

    static String name(Screen screen, Episode episode) {
        return episode.title().isEmpty()
                ? screen.getString(R.string.iptv_episode, episode.number())
                : episode.number() + "  ·  " + episode.title();
    }

    public int getCount() {
        return season == null ? 0 : season.episodes().size();
    }

    public Episode getItem(int index) {
        return season.episodes().get(index);
    }

    public long getItemId(int index) {
        return index;
    }

    private record Row(LinearLayout view, TextView name, TextView more, ProgressBar bar, ImageButton menu) {}

    private Row row() {
        LinearLayout line = screen.box(false);
        line.setPaddingRelative(screen.dp(18), screen.dp(4), screen.dp(6), screen.dp(4));
        line.setMinimumHeight(screen.dp(60));
        LinearLayout texts = screen.box(true);
        TextView name = screen.heading("", 15);
        screen.single(name);
        texts.addView(name, MATCH_PARENT, WRAP_CONTENT);
        TextView more = screen.text("", 13, screen.palette.muted());
        screen.single(more);
        more.setPadding(0, screen.dp(4), 0, 0);
        texts.addView(more, MATCH_PARENT, WRAP_CONTENT);
        ProgressBar bar = new ProgressBar(screen, null, android.R.attr.progressBarStyleHorizontal);
        texts.addView(bar, MATCH_PARENT, screen.dp(6));
        screen.flex(line, texts);
        ImageButton menu = screen.icon(R.drawable.ic_more, R.string.more, () -> {});
        // The arrows of a remote control move between episodes; holding OK opens the menu.
        menu.setFocusable(false);
        line.addView(menu, screen.dp(48), screen.dp(48));
        Row row = new Row(line, name, more, bar, menu);
        line.setTag(row);
        return row;
    }

    public View getView(int index, View reused, ViewGroup parent) {
        Row row = reused == null ? row() : (Row) reused.getTag();
        Episode episode = getItem(index);
        IptvProgress.State state =
                progress.getOrDefault(episode.key(), IptvProgress.State.NONE);
        row.name().setText(name(screen, episode));
        row.name().setTextColor(state.finished() ? screen.palette.muted() : screen.palette.text());
        String length =
                episode.duration() > 0 ? GuideTexts.length(screen, episode.duration()) : "";
        String seen = state.finished() ? "✓ " + screen.getString(R.string.film_seen) : length;
        String more = seen.isEmpty() ? episode.plot() : seen;
        row.more().setText(more);
        row.more().setVisibility(more.isEmpty() ? View.GONE : View.VISIBLE);
        row.bar().setVisibility(state.position() > 0 ? View.VISIBLE : View.GONE);
        row.bar().setProgress(state.share());
        row.menu().setOnClickListener(v -> screen.menu(episode));
        return row.view();
    }
}

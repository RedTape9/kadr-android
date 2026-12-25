package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import java.time.ZoneId;
import java.util.*;

/** One channel's programmes, a day at a time. */
final class DayList extends BaseAdapter {
    interface Listener {
        void open(Broadcast broadcast);
    }

    final LinearLayout view;
    private final Screen screen;
    private final GuideGrid.Marks marks;
    private final TextView channel, date;
    private final StateView empty;
    private final ListView list;
    private final long from, until;
    private IptvEntry entry;
    private long day;
    private List<Programme> programmes = List.of();

    /**
     * @param from start of the first day
     * @param until end of the last day
     */
    DayList(Screen screen, GuideGrid.Marks marks, long from, long until, Listener listener) {
        this.screen = screen;
        this.marks = marks;
        this.from = from;
        this.until = until;
        view = screen.box(true);
        view.setBackgroundColor(screen.palette.background());
        channel = screen.heading("", 17);
        screen.single(channel);
        screen.pad(channel, 16, 8);
        view.addView(channel, MATCH_PARENT, WRAP_CONTENT);
        LinearLayout days = screen.box(false);
        screen.pad(days, 6, 0);
        days.addView(screen.icon(R.drawable.ic_prev, R.string.guide_day_previous, () -> move(-1)));
        date = screen.heading("", 15);
        screen.flex(days, date);
        days.addView(screen.icon(R.drawable.ic_next, R.string.guide_day_next, () -> move(1)));
        view.addView(days, MATCH_PARENT, WRAP_CONTENT);
        FrameLayout body = new FrameLayout(screen);
        list = new ListView(screen);
        list.setDivider(null);
        list.setAdapter(this);
        list.setOnItemClickListener(
                (parent, row, index, id) ->
                        listener.open(new Broadcast(entry, programmes.get(index))));
        body.addView(list);
        empty = new StateView(screen);
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
        screen.flex(view, body);
    }

    void show(IptvEntry wanted, long time) {
        entry = wanted;
        channel.setText(wanted.name());
        day = Timeline.day(time, 0, ZoneId.systemDefault());
        load();
        list.requestFocus();
    }

    private void move(int days) {
        long next = Timeline.day(day, days, ZoneId.systemDefault());
        if (next < from || next >= until) return;
        day = next;
        load();
    }

    private void load() {
        long start = day;
        long now = System.currentTimeMillis();
        IptvEntry wanted = entry;
        date.setText(GuideTexts.longDay(screen, start, now));
        screen.app()
                .iptv
                .<List<Programme>>guides(
                        guides ->
                                guides.programmes(
                                        wanted,
                                        start,
                                        Timeline.day(start, 1, ZoneId.systemDefault())),
                        List.of(),
                        found -> {
                            if (wanted != entry || start != day) return;
                            programmes = found;
                            if (!found.isEmpty()) empty.hide();
                            else empty.show(R.drawable.ic_guide, 0, R.string.iptv_no_programme);
                            notifyDataSetChanged();
                            list.setSelection(current(now));
                        });
    }

    private int current(long now) {
        for (int i = 0; i < programmes.size(); i++)
            if (programmes.get(i).stop() > now) return i == programmes.size() ? 0 : i;
        return 0;
    }

    public int getCount() {
        return programmes.size();
    }

    public Programme getItem(int index) {
        return programmes.get(index);
    }

    public long getItemId(int index) {
        return programmes.get(index).start();
    }

    /** Reused views: the whole row, its time, title and further facts. */
    private record Row(LinearLayout view, TextView time, TextView title, TextView more) {}

    private Row row() {
        LinearLayout line = screen.box(false);
        screen.pad(line, 16, 8);
        line.setMinimumHeight(screen.dp(56));
        TextView time = screen.text("", 14, screen.palette.accent());
        time.setMinWidth(screen.dp(64));
        screen.single(time);
        line.addView(time);
        LinearLayout texts = screen.box(true);
        TextView title = screen.heading("", 16);
        screen.single(title);
        TextView more = screen.text("", 13, screen.palette.muted());
        screen.single(more);
        more.setPadding(0, screen.dp(4), 0, 0);
        texts.addView(title, MATCH_PARENT, WRAP_CONTENT);
        texts.addView(more, MATCH_PARENT, WRAP_CONTENT);
        screen.pad(texts, 10, 0);
        screen.flex(line, texts);
        Row row = new Row(line, time, title, more);
        line.setTag(row);
        return row;
    }

    public View getView(int index, View reused, ViewGroup parent) {
        Row row = reused == null ? row() : (Row) reused.getTag();
        Programme programme = programmes.get(index);
        long now = System.currentTimeMillis();
        boolean over = programme.stop() <= now;
        row.time().setText(Texts.clock(screen, programme.start()));
        row.title().setText(programme.title());
        boolean running = !over && programme.start() <= now;
        row.title().setTextColor(running ? screen.palette.accent() : over ? screen.palette.muted() : screen.palette.text());
        List<String> more = new ArrayList<>();
        List<String> spoken = new ArrayList<>();
        if (marks.replayable(entry, programme)) {
            more.add("↺");
            spoken.add(screen.getString(R.string.guide_replayable));
        }
        if (marks.reminded(entry, programme)) {
            more.add("●");
            spoken.add(screen.getString(R.string.guide_reminded));
        }
        if (marks.recorded(entry, programme)) {
            more.add("◉");
            spoken.add(screen.getString(R.string.record_marked));
        }
        for (String text :
                List.of(programme.subtitle(), programme.episode(), programme.category()))
            if (!text.isEmpty()) {
                more.add(text);
                spoken.add(text);
            }
        row.more().setText(String.join("  ·  ", more));
        row.more().setContentDescription(String.join(", ", spoken));
        row.more().setVisibility(more.isEmpty() ? View.GONE : View.VISIBLE);
        return row.view();
    }
}

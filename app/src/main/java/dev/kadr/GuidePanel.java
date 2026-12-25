package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import java.time.ZoneId;
import java.util.*;
import java.util.function.Consumer;

/**
 * The programme guide with everything that belongs to it. It fills a screen of its own or covers
 * the player, whose picture then shows through a hole.
 */
final class GuidePanel implements ProgrammeActions.Host, GuideGrid.Marks {
    interface Owner {
        void close();

        void play(LiveRequest request);
    }

    private static final int AHEAD = 14;
    private static final long DAY = 24 * 3_600_000L;
    private static final long MINUTE = 60_000;
    final FocusBox view;

    /** Transparent, so that the picture can be seen here; null without a player. */
    final View hole;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ZoneId zone = ZoneId.systemDefault();
    private final Screen screen;
    private final Owner owner;
    private final GuideData data;
    private final TextView info;
    private final StateView empty;
    private FrameLayout body;
    private TextView group;
    private GuideGrid grid;
    private DayList day;
    private LiveRequest start;
    private long first, until;
    private Set<String> reminded = Set.of(), recorded = Set.of();

    /**
     * @param preview whether to leave a hole for the running picture
     */
    GuidePanel(Screen screen, Owner owner, boolean preview) {
        this.screen = screen;
        this.owner = owner;
        data = new GuideData(screen.app().iptv, this::update);
        view = new FocusBox(screen);
        screen.safeArea(view);
        view.addView(header(), MATCH_PARENT, WRAP_CONTENT);
        boolean wide = screen.getResources().getConfiguration().screenWidthDp >= 600;
        info = screen.text("", 14, screen.palette.text());
        hole = preview ? new View(screen) : null;
        if (preview || wide) view.addView(top(wide), MATCH_PARENT, screen.dp(wide ? 118 : 94));
        body = new FrameLayout(screen);
        body.setBackgroundColor(screen.palette.background());
        screen.flex(view, body);
        empty = new StateView(screen);
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
    }

    private LinearLayout header() {
        LinearLayout row = screen.box(false);
        row.setBackgroundColor(screen.palette.background());
        screen.pad(row, 6, 4);
        row.addView(screen.icon(R.drawable.ic_back, R.string.back, this::back));
        group = screen.heading("", 16);
        screen.single(group);
        group.setMinHeight(screen.dp(48));
        group.setFocusable(true);
        screen.pad(group, 6, 0);
        group.setOnClickListener(v -> groups());
        screen.flex(row, group);
        TextView now = chip(screen.getString(R.string.guide_now));
        now.setOnClickListener(v -> jump(System.currentTimeMillis()));
        row.addView(now);
        String evening = Texts.clock(screen, evening(System.currentTimeMillis()));
        TextView prime = chip(evening);
        prime.setContentDescription(screen.getString(R.string.guide_evening, evening));
        prime.setOnClickListener(v -> prime());
        row.addView(prime);
        row.addView(screen.icon(R.drawable.ic_guide, R.string.guide_day, this::days));
        return row;
    }

    private TextView chip(String label) {
        TextView chip = screen.heading(label, 14);
        chip.setMinHeight(screen.dp(48));
        chip.setMinWidth(screen.dp(48));
        chip.setFocusable(true);
        chip.setBackground(screen.tile(0x01000000, 12));
        chip.setTextColor(screen.palette.accent());
        screen.pad(chip, 8, 0);
        return chip;
    }

    private LinearLayout top(boolean wide) {
        LinearLayout row = screen.box(false);
        if (hole != null) {
            hole.setContentDescription(screen.getString(R.string.guide_preview));
            // As wide as a picture of this height.
            row.addView(hole, screen.dp(wide ? 210 : 167), MATCH_PARENT);
        }
        info.setGravity(Gravity.START);
        info.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        info.setLineSpacing(screen.dp(2), 1);
        info.setBackgroundColor(screen.palette.background());
        info.setEllipsize(android.text.TextUtils.TruncateAt.END);
        screen.pad(info, 14, 6);
        row.addView(info, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return row;
    }

    /**
     * Opens a list of channels.
     *
     * @param name of the list
     * @param request channel to start with, or null
     */
    void show(IptvFilter filter, String name, LiveRequest request) {
        start = request;
        group.setText(name);
        group.setContentDescription(
                screen.getString(R.string.guide_group) + ", " + name);
        screen.app()
                .iptv
                .guides(
                        IptvGuides::keep,
                        DAY,
                        past -> {
                            if (grid == null) build(past);
                            data.show(filter);
                        });
    }

    private void build(long past) {
        long now = System.currentTimeMillis();
        first = Timeline.day(now - past, 0, zone);
        until = Timeline.day(now, AHEAD, zone);
        grid =
                new GuideGrid(
                        screen,
                        data,
                        new GuideGrid.Listener() {
                            public void open(int row, IptvEntry channel, Slot slot) {
                                LiveRequest live = new LiveRequest(data.filter(), row, channel);
                                if (slot.empty()) play(live);
                                else
                                    ProgrammeDetails.show(
                                            GuidePanel.this,
                                            new Broadcast(channel, slot.programme()),
                                            live);
                            }

                            public void channel(IptvEntry channel) {
                                day(channel);
                            }

                            public void moved() {
                                describe();
                            }
                        },
                        this,
                        first,
                        until);
        body.addView(grid, 0, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        grid.requestFocus();
    }

    /** Moves the line that marks the time. Call it when the guide becomes visible. */
    void resume() {
        handler.removeCallbacks(minute);
        handler.post(minute);
        changed();
    }

    void pause() {
        handler.removeCallbacks(minute);
    }

    private final Runnable minute =
            new Runnable() {
                public void run() {
                    if (grid != null) grid.invalidate();
                    handler.postDelayed(this, MINUTE);
                }
            };

    public Screen screen() {
        return screen;
    }

    public void play(LiveRequest request) {
        owner.play(request);
    }

    public Consumer<IptvEntry> day() {
        return day == null ? this::day : null;
    }

    /** Reminders and recordings may have changed. */
    public void changed() {
        Planner planner = screen.app().planner;
        planner.list(Reminders.PURPOSE, found -> {
            reminded = names(found);
            update();
        });
        planner.list(Recordings.PURPOSE, found -> {
            recorded = names(found);
            update();
        });
    }

    private static Set<String> names(List<Appointment> planned) {
        Set<String> names = new HashSet<>();
        for (Appointment each : planned) names.add(each.name());
        return names;
    }

    private void update() {
        if (grid == null) return;
        if (start != null && data.size() > 0) {
            grid.goToRow(start.index());
            start = null;
        }
        grid.update();
        if (!data.nothing()) empty.hide();
        else
            empty.show(
                    R.drawable.ic_guide, R.string.live_nothing, R.string.live_nothing_hint);
        if (day != null) day.notifyDataSetChanged();
    }

    public boolean replayable(IptvEntry channel, Programme programme) {
        return new Broadcast(channel, programme).replayable(System.currentTimeMillis());
    }

    public boolean reminded(IptvEntry channel, Programme programme) {
        return reminded.contains(new Broadcast(channel, programme).name());
    }

    public boolean recorded(IptvEntry channel, Programme programme) {
        return recorded.contains(new Broadcast(channel, programme).name());
    }

    private void describe() {
        if (info.getParent() == null || grid == null) return;
        GuideGrid.Cell cell = grid.focused();
        if (cell == null) info.setText("");
        else if (!cell.known()) info.setText(cell.channel().name());
        else {
            Programme programme = cell.slot().programme();
            List<String> lines = new ArrayList<>();
            lines.add(programme.title());
            lines.add(GuideTexts.period(screen, programme) + "  ·  " + cell.channel().name());
            for (String text : List.of(programme.subtitle(), programme.description()))
                if (!text.isEmpty()) lines.add(text);
            info.setText(String.join("\n", lines));
        }
        info.setMaxLines(hole == null ? 6 : 5);
    }

    private void day(IptvEntry channel) {
        day =
                new DayList(
                        screen,
                        this,
                        first,
                        until,
                        broadcast ->
                                ProgrammeDetails.show(
                                        this,
                                        broadcast,
                                        new LiveRequest(data.filter(), grid.row(), channel)));
        body.addView(day.view);
        grid.setVisibility(View.GONE);
        day.show(channel, Math.max(grid.visibleFrom(), first));
    }

    /** Returns to what was there before. */
    void back() {
        if (day == null) {
            owner.close();
            return;
        }
        body.removeView(day.view);
        day = null;
        grid.setVisibility(View.VISIBLE);
        grid.requestFocus();
    }

    private void jump(long time) {
        if (grid == null) return;
        if (day != null) back();
        grid.goTo(time);
        grid.requestFocus();
    }

    private long evening(long time) {
        return Timeline.clock(time, 20, 15, zone);
    }

    /** On the day that is visible. */
    private void prime() {
        if (grid != null) jump(evening(grid.visibleFrom() + 3_600_000));
    }

    private void days() {
        if (grid == null) return;
        long now = System.currentTimeMillis();
        List<Long> days = new ArrayList<>();
        for (long time = first; time < until; time = Timeline.day(time, 1, zone)) days.add(time);
        String[] labels = new String[days.size()];
        int shown = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = GuideTexts.longDay(screen, days.get(i), now);
            if (days.get(i) <= grid.visibleFrom()) shown = i;
        }
        new AlertDialog.Builder(screen)
                .setTitle(R.string.guide_day)
                .setSingleChoiceItems(
                        labels,
                        shown,
                        (dialog, index) -> {
                            dialog.dismiss();
                            // The same time of day as before.
                            long passed =
                                    grid.visibleFrom()
                                            - Timeline.day(grid.visibleFrom(), 0, zone);
                            jump(days.get(index) + passed);
                        })
                .show();
    }

    private void groups() {
        AlertDialog[] dialog = new AlertDialog[1];
        GroupList list =
                new GroupList(
                        screen,
                        row -> {
                            dialog[0].dismiss();
                            if (day != null) back();
                            show(row.filter(), row.title(), null);
                        },
                        row -> {});
        dialog[0] =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.guide_group)
                        .setView(list.view)
                        .setNegativeButton(R.string.cancel, null)
                        .show();
        list.load(IptvKind.CHANNEL, false, false, () -> list.current(data.filter()));
    }
}

package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Programme;

import java.util.*;

/** Channels of the current list and programmes of the current channel, next to the picture. */
final class ChannelPanel {
    final LinearLayout view;
    private final Screen screen;
    private final LiveTv live;
    private final EntryList channels;
    private final ListView programmes;
    private final FrameLayout body;
    private final TextView[] tabs;

    ChannelPanel(Screen screen, LiveTv live, Runnable close) {
        this.screen = screen;
        this.live = live;
        view = screen.box(true);
        view.setBackgroundColor(0xf0101314);
        // Touches must not reach the player below.
        view.setClickable(true);
        screen.safeArea(view);
        LinearLayout header = screen.box(false);
        screen.pad(header, 8, 6);
        tabs =
                new TextView[] {
                    tab(R.string.iptv_channels_tab, () -> show(false)),
                    tab(R.string.iptv_programme, () -> show(true))
                };
        for (TextView tab : tabs) screen.flex(header, tab);
        header.addView(screen.icon(R.drawable.ic_close, R.string.iptv_close, close));
        view.addView(header, MATCH_PARENT, WRAP_CONTENT);
        body = new FrameLayout(screen);
        screen.flex(view, body);
        channels =
                new EntryList(
                        screen,
                        new EntryList.Listener() {
                            public void open(IptvFilter filter, int index, IptvEntry entry) {
                                live.play(new LiveRequest(filter, index, entry));
                            }

                            public void menu(IptvEntry entry) {}

                            public void changed() {}
                        });
        body.addView(channels.view);
        programmes = new ListView(screen);
        programmes.setDivider(null);
        body.addView(programmes);
        LiveRequest request = live.request();
        channels.show(
                request.filter() == null ? IptvFilter.of(IptvKind.CHANNEL) : request.filter(),
                Math.max(0, request.index() - 2));
        channels.playing(request);
        show(false);
    }

    private TextView tab(int label, Runnable action) {
        TextView tab = screen.heading(screen.getString(label), 15);
        tab.setMinHeight(screen.dp(48));
        tab.setFocusable(true);
        tab.setOnClickListener(v -> action.run());
        return tab;
    }

    private void show(boolean guide) {
        channels.view.setVisibility(guide ? View.GONE : View.VISIBLE);
        programmes.setVisibility(guide ? View.VISIBLE : View.GONE);
        for (int i = 0; i < tabs.length; i++) {
            boolean active = (i == 1) == guide;
            tabs[i].setBackground(screen.tile(active ? screen.palette.surface() : 0x01000000, 12));
            tabs[i].setTextColor(active ? screen.palette.accent() : screen.palette.muted());
            tabs[i].setSelected(active);
        }
        if (guide) list();
    }

    void programmes() {
        show(true);
    }

    private void list() {
        List<String> lines = new ArrayList<>();
        List<Programme> found = live.programmes();
        for (Programme programme : found) lines.add(IptvTexts.line(screen, programme));
        if (lines.isEmpty()) lines.add(screen.getString(R.string.iptv_no_programme));
        programmes.setAdapter(
                new ArrayAdapter<>(screen, 0, lines) {
                    @Override
                    public View getView(int index, View reused, ViewGroup parent) {
                        TextView line =
                                reused instanceof TextView known
                                        ? known
                                        : screen.text("", 15, screen.palette.text());
                        line.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                        line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                        line.setMinHeight(screen.dp(48));
                        screen.pad(line, 16, 8);
                        line.setText(getItem(index));
                        return line;
                    }
                });
        programmes.setOnItemClickListener(
                (parent, row, index, id) -> {
                    if (index < found.size())
                        new android.app.AlertDialog.Builder(screen)
                                .setTitle(found.get(index).title())
                                .setMessage(IptvTexts.programme(screen, found.get(index)))
                                .setPositiveButton(R.string.got_it, null)
                                .show();
                });
    }

    void playing(LiveRequest request) {
        channels.playing(request);
        if (programmes.getVisibility() == View.VISIBLE) list();
    }

    void focus() {
        channels.view.requestFocus();
    }
}

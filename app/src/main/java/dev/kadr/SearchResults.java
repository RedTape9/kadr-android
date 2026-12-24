package dev.kadr;

import android.view.*;
import android.widget.*;

import java.util.*;

/** Finds channels, programmes, films and series at once. */
final class SearchResults extends BaseAdapter {
    private static final int EACH = 40;
    private static final int[] TITLES = {
        R.string.iptv_channels_tab,
        R.string.iptv_programme,
        R.string.iptv_movies_tab,
        R.string.iptv_series_tab
    };

    /** A heading, an entry, or an entry with one of its programmes. */
    private record Row(String heading, IptvEntry entry, dev.kadr.iptv.Programme programme) {}

    private final LiveActivity screen;
    final ListView view;
    private final List<List<Row>> sections = new ArrayList<>();
    private List<Row> rows = List.of();
    private String wanted = "";

    SearchResults(LiveActivity screen) {
        this.screen = screen;
        view = new ListView(screen);
        view.setDivider(null);
        view.setAdapter(this);
        view.setOnItemClickListener(
                (parent, row, index, id) -> {
                    Row found = rows.get(index);
                    if (found.programme() != null) details(found);
                    else if (found.entry() != null) screen.openFound(found.entry());
                });
    }

    private void details(Row found) {
        LiveRequest live =
                new LiveRequest(
                        IptvFilter.of(IptvKind.CHANNEL).in(found.entry().source()),
                        0,
                        found.entry());
        ProgrammeDetails.show(
                new ProgrammeActions.Host() {
                    public Screen screen() {
                        return screen;
                    }

                    public void play(LiveRequest request) {
                        LiveLayer.open(screen, request);
                    }

                    public java.util.function.Consumer<IptvEntry> day() {
                        return null;
                    }

                    public void changed() {}
                },
                new Broadcast(found.entry(), found.programme()),
                live);
    }

    void find(String text) {
        wanted = text;
        sections.clear();
        for (int i = 0; i < TITLES.length; i++) sections.add(List.of());
        Iptv iptv = screen.app().iptv;
        IptvKind[] kinds = {IptvKind.CHANNEL, null, IptvKind.MOVIE, IptvKind.SERIES};
        for (int i = 0; i < kinds.length; i++) {
            int section = i;
            if (kinds[i] == null)
                iptv.<List<IptvGuides.Hit>>guides(
                        guides -> guides.search(text, System.currentTimeMillis(), EACH),
                        List.of(),
                        hits -> {
                            List<Row> found = new ArrayList<>();
                            for (IptvGuides.Hit hit : hits)
                                found.add(new Row(null, hit.channel(), hit.programme()));
                            add(text, section, found);
                        });
            else
                iptv.read(
                        catalog ->
                                catalog.page(IptvFilter.of(kinds[section]).search(text), 0, EACH),
                        List.<IptvEntry>of(),
                        entries -> {
                            List<Row> found = new ArrayList<>();
                            for (IptvEntry entry : entries) found.add(new Row(null, entry, null));
                            add(text, section, found);
                        });
        }
    }

    private void add(String text, int section, List<Row> found) {
        if (!text.equals(wanted)) return;
        sections.set(section, found);
        List<Row> all = new ArrayList<>();
        for (int i = 0; i < sections.size(); i++) {
            if (sections.get(i).isEmpty()) continue;
            all.add(new Row(screen.getString(TITLES[i]), null, null));
            all.addAll(sections.get(i));
        }
        if (all.isEmpty() && section == TITLES.length - 1)
            all.add(new Row(screen.getString(R.string.search_empty), null, null));
        rows = all;
        notifyDataSetChanged();
    }

    public int getCount() {
        return rows.size();
    }

    public Object getItem(int index) {
        return rows.get(index);
    }

    public long getItemId(int index) {
        return index;
    }

    @Override
    public int getViewTypeCount() {
        return 2;
    }

    @Override
    public int getItemViewType(int index) {
        return rows.get(index).entry() == null ? 0 : 1;
    }

    @Override
    public boolean areAllItemsEnabled() {
        return false;
    }

    @Override
    public boolean isEnabled(int index) {
        return rows.get(index).entry() != null;
    }

    public View getView(int index, View reused, ViewGroup parent) {
        Row row = rows.get(index);
        if (row.entry() == null) {
            TextView heading =
                    reused instanceof TextView known ? known : screen.heading("", 14);
            heading.setText(row.heading());
            heading.setTextColor(Screen.MINT);
            screen.single(heading);
            screen.pad(heading, 16, 12);
            return heading;
        }
        EntryRow line =
                reused != null && reused.getTag() instanceof EntryRow known
                        ? known
                        : new EntryRow(screen, screen.app().logos);
        line.show(row.entry(), null, false, false, false);
        if (row.programme() != null) line.announce(row.programme());
        return line.view;
    }
}

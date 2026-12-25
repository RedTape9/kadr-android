package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.ViewGroup;

import androidx.recyclerview.widget.*;

import java.util.*;

/** All films or series of a shelf side by side; long catalogues are read page by page. */
final class PosterGrid extends RecyclerView.Adapter<FilmShelves.CardHolder> {
    private static final int PAGE = 60, PAGES = 10;
    private final Screen screen;
    private final PosterCard.Actions actions;
    private final Runnable changed;
    private final int columns, width;
    private final Set<Integer> loading = new HashSet<>();
    private final Map<Integer, List<IptvEntry>> pages =
            new LinkedHashMap<>(16, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, List<IptvEntry>> eldest) {
                    return size() > PAGES;
                }
            };
    private FilmShelf shelf;
    private int count, generation;

    /**
     * @param room for the whole grid in dp
     * @param changed the number of entries is known
     */
    PosterGrid(Screen screen, PosterCard.Actions actions, int room, Runnable changed) {
        this.screen = screen;
        this.actions = actions;
        this.changed = changed;
        columns = Math.max(2, (room - 24) / 136);
        width = (room - 24) / columns - 12;
    }

    GridLayoutManager layout() {
        return new GridLayoutManager(screen, columns);
    }

    /**
     * @param shelf null for nothing
     */
    void show(FilmShelf shelf) {
        this.shelf = shelf;
        int current = ++generation;
        pages.clear();
        loading.clear();
        count = shelf == null || shelf.titles() == null ? 0 : shelf.titles().size();
        notifyDataSetChanged();
        if (shelf == null || shelf.titles() != null) return;
        screen.app()
                .iptv
                .read(
                        catalog -> catalog.count(shelf.filter()),
                        0,
                        found -> {
                            if (current != generation) return;
                            count = found;
                            notifyDataSetChanged();
                            changed.run();
                        });
    }

    private Object item(int position) {
        if (shelf.titles() != null) return shelf.titles().get(position);
        List<IptvEntry> page = pages.get(position / PAGE);
        if (page == null) load(position / PAGE);
        return page == null || position % PAGE >= page.size() ? null : page.get(position % PAGE);
    }

    private void load(int page) {
        if (!loading.add(page)) return;
        int current = generation;
        IptvFilter filter = shelf.filter();
        screen.app()
                .iptv
                .read(
                        catalog -> catalog.page(filter, page * PAGE, PAGE),
                        List.<IptvEntry>of(),
                        found -> {
                            if (current != generation) return;
                            loading.remove(page);
                            pages.put(page, found);
                            // Not while the list is being laid out.
                            notifyItemRangeChanged(
                                    page * PAGE, Math.min(PAGE, count - page * PAGE));
                        });
    }

    @Override
    public int getItemCount() {
        return count;
    }

    @Override
    public FilmShelves.CardHolder onCreateViewHolder(ViewGroup parent, int type) {
        PosterCard card = new PosterCard(screen, actions, width, false);
        card.view.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return new FilmShelves.CardHolder(card);
    }

    @Override
    public void onBindViewHolder(FilmShelves.CardHolder holder, int position) {
        holder.show(item(position));
    }
}

package dev.kadr;

import android.view.*;

import androidx.recyclerview.widget.*;

import java.util.*;

/** Shows shelves, folders and videos below each other, or videos side by side. */
final class LibraryAdapter extends RecyclerView.Adapter<LibraryAdapter.Holder> {
    /** Reacts to rows of any kind. */
    interface Actions {
        void open(Video video);

        void hold(Video video);

        void star(Video video);

        void enter(Catalog.Place place);

        void hold(Catalog.Directory directory);

        boolean selected(String uri);
    }

    /**
     * @param title resource of the heading
     */
    record Shelf(int title, List<Video> videos) {}

    /** Leads back to the parent of a folder. */
    record Up(Catalog.Place parent, String name) {}

    private static final int SHELF = 0, UP = 1, DIRECTORY = 2, ROW = 3, TILE = 4;

    static final class Holder extends RecyclerView.ViewHolder {
        final Cell cell;

        Holder(Cell cell) {
            super(cell.root);
            this.cell = cell;
        }
    }

    private final Cells cells;
    private final RecyclerView.RecycledViewPool covers = new RecyclerView.RecycledViewPool();
    private List<Object> items = List.of();
    private boolean tiles;
    private int columns = 1;

    LibraryAdapter(Screen screen, Actions actions) {
        cells = new Cells(screen, actions);
        setHasStableIds(true);
    }

    /** One column for everything but tiles. */
    GridLayoutManager layout(Screen screen) {
        columns = Math.max(2, Navigation.contentWidth(screen) / 176);
        GridLayoutManager layout = new GridLayoutManager(screen, columns);
        layout.setSpanSizeLookup(
                new GridLayoutManager.SpanSizeLookup() {
                    public int getSpanSize(int position) {
                        return getItemViewType(position) == TILE ? 1 : columns;
                    }
                });
        return layout;
    }

    void show(List<Object> items, boolean tiles) {
        this.items = items;
        this.tiles = tiles;
        notifyDataSetChanged();
    }

    Object item(int position) {
        return items.get(position);
    }

    public int getItemCount() {
        return items.size();
    }

    public long getItemId(int position) {
        Object item = items.get(position);
        String key =
                item instanceof Video video
                        ? video.uri()
                        : item instanceof Shelf shelf ? "shelf " + shelf.title() : item.toString();
        return id(key);
    }

    static long id(String key) {
        // Two halves, because 32 bits are too few to tell thousands of addresses apart.
        return (long) key.hashCode() << 32 | new StringBuilder(key).reverse().toString().hashCode() & 0xffffffffL;
    }

    public int getItemViewType(int position) {
        Object item = items.get(position);
        if (item instanceof Shelf) return SHELF;
        if (item instanceof Up) return UP;
        if (item instanceof Catalog.Directory) return DIRECTORY;
        return tiles ? TILE : ROW;
    }

    public Holder onCreateViewHolder(ViewGroup parent, int type) {
        Cell cell =
                switch (type) {
                    case SHELF -> cells.shelf(covers);
                    case UP -> cells.up();
                    case DIRECTORY -> cells.directory();
                    case TILE -> cells.tile();
                    default -> cells.row();
                };
        return new Holder(cell);
    }

    public void onBindViewHolder(Holder holder, int position) {
        holder.cell.show(items.get(position));
    }
}

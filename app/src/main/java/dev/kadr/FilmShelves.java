package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import androidx.recyclerview.widget.*;

import java.util.*;
import java.util.function.Consumer;

/** Shelves below each other. Each reads its first entries when it comes into sight. */
final class FilmShelves extends RecyclerView.Adapter<FilmShelves.Holder> {
    private static final int EACH = 20;
    private final Screen screen;
    private final PosterCard.Actions actions;
    private final Consumer<FilmShelf> all;
    /** Also shown while they are read again. */
    private final Map<String, List<IptvEntry>> read = new HashMap<>();
    private final Set<String> asked = new HashSet<>();
    private List<FilmShelf> shelves = List.of();
    private int generation;

    FilmShelves(Screen screen, PosterCard.Actions actions, Consumer<FilmShelf> all) {
        this.screen = screen;
        this.actions = actions;
        this.all = all;
    }

    void show(List<FilmShelf> shelves) {
        generation++;
        asked.clear();
        boolean same = this.shelves.equals(shelves);
        this.shelves = shelves;
        if (same) notifyItemRangeChanged(0, shelves.size());
        else notifyDataSetChanged();
    }

    final class Holder extends RecyclerView.ViewHolder {
        private final TextView title;
        private final Line line;
        private final RecyclerView row;
        private String shown = "";

        Holder(LinearLayout box) {
            super(box);
            title = screen.heading("", 18);
            screen.single(title);
            title.setMinHeight(screen.dp(48));
            title.setPaddingRelative(screen.dp(12), screen.dp(8), screen.dp(12), screen.dp(4));
            title.setFocusable(true);
            title.setBackground(screen.tile(screen.palette.background(), 12));
            title.setCompoundDrawablePadding(screen.dp(6));
            Spoken.heading(title);
            LinearLayout.LayoutParams place =
                    new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            place.setMargins(screen.dp(6), screen.dp(10), screen.dp(6), 0);
            box.addView(title, place);
            row = new RecyclerView(screen);
            row.setFocusable(false);
            row.setLayoutManager(
                    new LinearLayoutManager(screen, LinearLayoutManager.HORIZONTAL, false));
            row.setItemAnimator(null);
            row.setClipToPadding(false);
            row.setPaddingRelative(screen.dp(12), 0, screen.dp(12), 0);
            line = new Line();
            row.setAdapter(line);
            box.addView(row, MATCH_PARENT, WRAP_CONTENT);
        }

        void show(FilmShelf shelf) {
            title.setText(shelf.name());
            android.graphics.drawable.Drawable next =
                    screen.getDrawable(R.drawable.ic_forward_small).mutate();
            next.setTint(screen.palette.muted());
            next.setAutoMirrored(true);
            title.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, next, null);
            title.setContentDescription(
                    screen.getString(R.string.films_all_of, shelf.name()));
            title.setOnClickListener(v -> all.accept(shelf));
            if (!shelf.key().equals(shown)) row.scrollToPosition(0);
            shown = shelf.key();
            line.show(shelf, content(shelf));
        }
    }

    /** Null while it is being read. */
    private List<?> content(FilmShelf shelf) {
        if (shelf.titles() != null)
            return shelf.titles().subList(0, Math.min(EACH, shelf.titles().size()));
        List<IptvEntry> known = read.get(shelf.key());
        if (!asked.add(shelf.key())) return known;
        int current = generation;
        screen.app()
                .iptv
                .read(
                        catalog -> catalog.page(shelf.filter(), 0, EACH),
                        List.<IptvEntry>of(),
                        found -> {
                            if (current != generation || found.equals(known)) return;
                            read.put(shelf.key(), found);
                            int place = shelves.indexOf(shelf);
                            if (place < 0) return;
                            // A group whose films are all hidden or locked is no shelf.
                            if (found.isEmpty()) {
                                shelves = new ArrayList<>(shelves);
                                shelves.remove(place);
                                notifyItemRemoved(place);
                            } else notifyItemChanged(place);
                        });
        return known;
    }

    @Override
    public int getItemCount() {
        return shelves.size();
    }

    @Override
    public Holder onCreateViewHolder(ViewGroup parent, int type) {
        LinearLayout box = screen.box(true);
        box.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return new Holder(box);
    }

    @Override
    public void onBindViewHolder(Holder holder, int position) {
        holder.show(shelves.get(position));
    }

    static final class CardHolder extends RecyclerView.ViewHolder {
        final PosterCard card;

        CardHolder(PosterCard card) {
            super(card.view);
            this.card = card;
        }

        /**
         * @param item null while it is being read
         */
        void show(Object item) {
            if (item instanceof Titles.Title title) card.show(title);
            else if (item instanceof IptvEntry entry) card.show(entry);
            else card.clear();
        }
    }

    /** The cards of one shelf; empty ones hold the place until it has been read. */
    private final class Line extends RecyclerView.Adapter<CardHolder> {
        private static final int PLACES = 6;
        private List<?> items;
        private boolean wide;

        void show(FilmShelf shelf, List<?> items) {
            if (items != null && items.equals(this.items) && wide == shelf.wide()) return;
            this.items = items;
            wide = shelf.wide();
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return items == null ? PLACES : items.size();
        }

        @Override
        public int getItemViewType(int position) {
            return wide ? 1 : 0;
        }

        @Override
        public CardHolder onCreateViewHolder(ViewGroup parent, int type) {
            int width = type == 1 ? PosterCard.WIDE : PosterCard.POSTER;
            PosterCard card = new PosterCard(screen, actions, width, type == 1);
            card.view.setLayoutParams(
                    new RecyclerView.LayoutParams(screen.dp(width + 12), WRAP_CONTENT));
            return new CardHolder(card);
        }

        @Override
        public void onBindViewHolder(CardHolder holder, int position) {
            holder.show(items == null ? null : items.get(position));
        }
    }
}

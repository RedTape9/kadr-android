package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.view.*;
import android.widget.*;

import androidx.recyclerview.widget.*;

import java.util.*;

/** Videos in an order that can be changed by dragging, or with a menu when there is no touch. */
final class OrderList extends RecyclerView.Adapter<OrderList.Holder> {
    interface Actions {
        void open(String uri);

        void arranged(List<String> order);

        void remove(String uri);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageButton handle, remove;
        final TextView title, note;

        Holder(View row, ImageButton handle, TextView title, TextView note, ImageButton remove) {
            super(row);
            this.handle = handle;
            this.title = title;
            this.note = note;
            this.remove = remove;
        }
    }

    final RecyclerView view;
    private final Screen screen;
    private final Actions actions;
    private final List<String> uris = new ArrayList<>();
    private final ItemTouchHelper drag = new ItemTouchHelper(new Drag());
    private String current = "";
    private boolean editable = true;

    OrderList(Screen screen, Actions actions) {
        this.screen = screen;
        this.actions = actions;
        view = new RecyclerView(screen);
        view.setFocusable(false);
        view.setLayoutManager(new LinearLayoutManager(screen));
        view.setAdapter(this);
        drag.attachToRecyclerView(view);
    }

    /**
     * @param current is marked and cannot be removed; empty for none
     */
    void show(List<String> uris, String current, boolean editable) {
        this.uris.clear();
        this.uris.addAll(uris);
        this.current = current;
        this.editable = editable;
        notifyDataSetChanged();
    }

    private final class Drag extends ItemTouchHelper.SimpleCallback {
        Drag() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        public boolean isLongPressDragEnabled() {
            return editable;
        }

        public boolean onMove(
                RecyclerView list, RecyclerView.ViewHolder from, RecyclerView.ViewHolder to) {
            swap(from.getBindingAdapterPosition(), to.getBindingAdapterPosition());
            return true;
        }

        public void clearView(RecyclerView list, RecyclerView.ViewHolder row) {
            super.clearView(list, row);
            actions.arranged(new ArrayList<>(uris));
        }

        public void onSwiped(RecyclerView.ViewHolder row, int direction) {}
    }

    void swap(int from, int to) {
        uris.add(to, uris.remove(from));
        notifyItemMoved(from, to);
    }

    private void menu(int position) {
        int last = uris.size() - 1;
        int[] targets = {0, Math.max(0, position - 1), Math.min(last, position + 1), last};
        String[] names = {
            screen.getString(R.string.move_first),
            screen.getString(R.string.move_up),
            screen.getString(R.string.move_down),
            screen.getString(R.string.move_last)
        };
        new AlertDialog.Builder(screen)
                .setTitle(R.string.move)
                .setItems(
                        names,
                        (d, i) -> {
                            swap(position, targets[i]);
                            actions.arranged(new ArrayList<>(uris));
                        })
                .show();
    }

    public int getItemCount() {
        return uris.size();
    }

    public Holder onCreateViewHolder(ViewGroup parent, int type) {
        LinearLayout row = screen.box(false);
        row.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        row.setPaddingRelative(screen.dp(4), screen.dp(4), screen.dp(4), screen.dp(4));
        row.setMinimumHeight(screen.dp(64));
        row.setBackground(screen.tile(screen.palette.background(), 12));
        row.setFocusable(true);
        ImageButton handle = screen.icon(R.drawable.ic_drag, R.string.move, () -> {});
        handle.setColorFilter(screen.palette.muted());
        row.addView(handle);
        LinearLayout texts = screen.box(true);
        screen.pad(texts, 8, 0);
        TextView title = screen.heading("", 16);
        screen.single(title);
        texts.addView(title, MATCH_PARENT, WRAP_CONTENT);
        TextView note = screen.text("", 13, screen.palette.muted());
        screen.single(note);
        note.setPadding(0, screen.dp(4), 0, 0);
        texts.addView(note, MATCH_PARENT, WRAP_CONTENT);
        screen.flex(row, texts);
        ImageButton remove = screen.icon(R.drawable.ic_close, R.string.remove, () -> {});
        row.addView(remove);
        return new Holder(row, handle, title, note, remove);
    }

    // Accessibility services use the click instead of dragging.
    @SuppressLint("ClickableViewAccessibility")
    public void onBindViewHolder(Holder holder, int position) {
        String uri = uris.get(position);
        Video video = screen.app().library.get(uri);
        boolean playing = uri.equals(current);
        holder.title.setText(Texts.title(screen, video));
        holder.title.setTextColor(playing ? screen.palette.accent() : screen.palette.text());
        boolean missing = screen.app().files.get(uri).missing();
        holder.note.setText(
                missing
                        ? screen.getString(R.string.file_missing)
                        : video == null || video.duration() <= 0
                                ? ""
                                : Playback.time(video.duration()));
        holder.note.setVisibility(holder.note.length() == 0 ? View.GONE : View.VISIBLE);
        holder.itemView.setOnClickListener(v -> actions.open(uri));
        holder.handle.setVisibility(editable ? View.VISIBLE : View.GONE);
        holder.handle.setOnClickListener(v -> menu(holder.getBindingAdapterPosition()));
        holder.handle.setOnTouchListener(
                (v, event) -> {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) drag.startDrag(holder);
                    return false;
                });
        holder.remove.setVisibility(editable && !playing ? View.VISIBLE : View.GONE);
        holder.remove.setOnClickListener(v -> actions.remove(uri));
    }
}

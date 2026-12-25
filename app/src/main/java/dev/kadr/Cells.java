package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import androidx.recyclerview.widget.*;

import java.util.*;

/** Builds the views of the library. */
final class Cells {
    private final Screen screen;
    private final LibraryAdapter.Actions actions;
    private int posterWidth = 112;

    Cells(Screen screen, LibraryAdapter.Actions actions) {
        this.screen = screen;
        this.actions = actions;
    }

    private static <T extends View> T wide(T view) {
        view.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return view;
    }

    private ImageView picture() {
        ImageView image = new ImageView(screen);
        image.setBackground(screen.tile(screen.palette.surface(), 11));
        image.setClipToOutline(true);
        return image;
    }

    private ProgressBar progress() {
        ProgressBar bar =
                new ProgressBar(screen, null, android.R.attr.progressBarStyleHorizontal);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        return bar;
    }

    private static void show(ProgressBar bar, Video video) {
        boolean started = video.position() > 0 && video.duration() > 0;
        bar.setVisibility(started ? View.VISIBLE : View.GONE);
        if (started) bar.setProgress((int) (100.0 * video.position() / video.duration()));
    }

    private MediaFile file(Video video) {
        return screen.app().files.get(video.uri());
    }

    private void picture(ImageView image, Video video) {
        screen.app().thumbnails.show(image, video.uri());
        image.setAlpha(file(video).missing() ? .4f : 1);
    }

    /** Times read from left to right, everything else follows the language. */
    private void status(TextView view, Video video) {
        boolean missing = file(video).missing();
        view.setTextColor(missing ? screen.palette.warning() : screen.palette.muted());
        view.setTextDirection(
                missing || video.duration() <= 0
                        ? View.TEXT_DIRECTION_LOCALE
                        : View.TEXT_DIRECTION_LTR);
        if (missing) view.setText(R.string.file_missing);
        else {
            String length =
                    video.duration() > 0
                            ? Playback.time(video.duration())
                            : screen.getString(
                                    Library.stream(video.uri())
                                            ? R.string.stream
                                            : R.string.video);
            view.setText(
                    video.position() > 0
                            ? Playback.time(video.position()) + "  /  " + length
                            : length);
        }
    }

    private android.graphics.drawable.Drawable back(boolean selected, boolean current) {
        Palette colors = screen.palette;
        int color =
                selected ? colors.selected() : current ? colors.surface() : colors.background();
        return screen.tile(color, 12);
    }

    private void follow(View view, String uri) {
        view.setOnFocusChangeListener(
                (v, focused) -> {
                    if (focused && !v.isInTouchMode()) actions.focused(uri);
                });
    }

    private void select(View view, Video video, String title) {
        boolean selected = actions.selected(video.uri());
        view.setBackground(back(selected, actions.current(video.uri())));
        view.setSelected(selected);
        view.setFocusable(true);
        follow(view, video.uri());
        view.setOnClickListener(v -> actions.open(video));
        view.setOnLongClickListener(
                v -> {
                    actions.hold(video);
                    return true;
                });
        view.setContentDescription(
                file(video).missing() ? title + ", " + screen.getString(R.string.file_missing) : null);
    }

    Cell row() {
        LinearLayout row = wide(screen.box(false));
        row.setPaddingRelative(screen.dp(16), screen.dp(9), screen.dp(5), screen.dp(9));
        ImageView image = picture();
        row.addView(image, screen.dp(101), screen.dp(65));
        LinearLayout details = screen.box(true);
        screen.pad(details, 12, 0);
        TextView name = screen.heading("", 16);
        screen.single(name);
        details.addView(name, MATCH_PARENT, WRAP_CONTENT);
        TextView time = screen.text("", 13, screen.palette.muted());
        screen.single(time);
        screen.pad(time, 0, 5);
        details.addView(time, MATCH_PARENT, WRAP_CONTENT);
        ProgressBar progress = progress();
        details.addView(progress, MATCH_PARENT, screen.dp(5));
        screen.flex(row, details);
        ImageButton heart = screen.icon(R.drawable.ic_heart, R.string.favorite_add, () -> {});
        // Lets the list find the focus again after a change.
        heart.setId(R.id.favorite);
        row.addView(heart);
        return new Cell(
                row,
                (Video video) -> {
                    String title = Texts.title(screen, video);
                    picture(image, video);
                    name.setText(title);
                    status(time, video);
                    show(progress, video);
                    heart.setColorFilter(video.favorite() ? screen.palette.accent() : screen.palette.quiet());
                    heart.setContentDescription(
                            screen.getString(
                                    video.favorite()
                                            ? R.string.favorite_remove
                                            : R.string.favorite_add));
                    heart.setOnClickListener(v -> actions.star(video));
                    select(row, video, title);
                });
    }

    Cell tile() {
        LinearLayout tile = wide(screen.box(true));
        screen.pad(tile, 8, 8);
        FrameLayout stage = new FrameLayout(screen);
        ImageView image = picture();
        stage.addView(image, MATCH_PARENT, MATCH_PARENT);
        ImageView heart = new ImageView(screen);
        heart.setImageResource(R.drawable.ic_heart);
        heart.setColorFilter(screen.palette.accent());
        FrameLayout.LayoutParams corner =
                new FrameLayout.LayoutParams(screen.dp(20), screen.dp(20), Gravity.TOP | Gravity.END);
        corner.setMargins(screen.dp(8), screen.dp(8), screen.dp(8), 0);
        stage.addView(heart, corner);
        tile.addView(stage, MATCH_PARENT, screen.dp(100));
        TextView name = screen.heading("", 14);
        screen.single(name);
        name.setPadding(0, screen.dp(8), 0, 0);
        tile.addView(name, MATCH_PARENT, WRAP_CONTENT);
        TextView time = screen.text("", 12, screen.palette.muted());
        screen.single(time);
        screen.pad(time, 0, 4);
        tile.addView(time, MATCH_PARENT, WRAP_CONTENT);
        ProgressBar progress = progress();
        tile.addView(progress, MATCH_PARENT, screen.dp(4));
        return new Cell(
                tile,
                (Video video) -> {
                    String title = Texts.title(screen, video);
                    picture(image, video);
                    name.setText(title);
                    status(time, video);
                    show(progress, video);
                    if (progress.getVisibility() == View.GONE)
                        progress.setVisibility(View.INVISIBLE); // keeps the tiles of a line even
                    heart.setVisibility(video.favorite() ? View.VISIBLE : View.GONE);
                    select(tile, video, title);
                });
    }

    /** Says how wide posters will be, in dp, because they keep their proportions. */
    void posters(int width) {
        posterWidth = width;
    }

    /** A film or a whole series. */
    Cell poster() {
        LinearLayout tile = wide(screen.box(true));
        screen.pad(tile, 6, 6);
        ImageView image = picture();
        tile.addView(image, MATCH_PARENT, screen.dp(posterWidth * 3 / 2));
        TextView name = screen.heading("", 14);
        screen.single(name);
        name.setSingleLine(false);
        name.setMaxLines(screen.large() ? 4 : 2);
        name.setPadding(0, screen.dp(8), 0, 0);
        tile.addView(name, MATCH_PARENT, WRAP_CONTENT);
        TextView note = screen.text("", 12, screen.palette.muted());
        screen.single(note);
        screen.pad(note, 0, 4);
        tile.addView(note, MATCH_PARENT, WRAP_CONTENT);
        return new Cell(
                tile,
                (Titles.Title title) -> {
                    screen.app().workPosters.show(image, title);
                    boolean missing =
                            title.parts().stream().allMatch(part -> file(part.video()).missing());
                    image.setAlpha(missing ? .4f : 1);
                    String shown = TitleTexts.name(screen, title);
                    name.setText(shown);
                    note.setText(TitleTexts.note(screen, title));
                    boolean selected =
                            title.parts().stream()
                                    .allMatch(part -> actions.selected(part.video().uri()));
                    tile.setBackground(
                            back(
                                    selected,
                                    actions.current(title.parts().get(0).video().uri())));
                    tile.setSelected(selected);
                    tile.setFocusable(true);
                    follow(tile, title.parts().get(0).video().uri());
                    tile.setOnClickListener(v -> actions.open(title));
                    tile.setOnLongClickListener(
                            v -> {
                                actions.hold(title);
                                return true;
                            });
                    tile.setContentDescription(
                            missing
                                    ? shown + ", " + screen.getString(R.string.file_missing)
                                    : null);
                });
    }

    private Cell cover() {
        LinearLayout tile = screen.box(true);
        tile.setLayoutParams(new RecyclerView.LayoutParams(screen.dp(152), WRAP_CONTENT));
        screen.pad(tile, 6, 6);
        ImageView image = picture();
        tile.addView(image, MATCH_PARENT, screen.dp(84));
        TextView name = screen.heading("", 13);
        screen.single(name);
        screen.pad(name, 0, 6);
        tile.addView(name, MATCH_PARENT, WRAP_CONTENT);
        ProgressBar progress = progress();
        tile.addView(progress, MATCH_PARENT, screen.dp(4));
        return new Cell(
                tile,
                (Video video) -> {
                    String title = Texts.title(screen, video);
                    picture(image, video);
                    name.setText(title);
                    show(progress, video);
                    select(tile, video, title);
                });
    }

    Cell shelf(RecyclerView.RecycledViewPool pool) {
        LinearLayout box = wide(screen.box(true));
        TextView title = screen.heading("", 17);
        screen.single(title);
        title.setPaddingRelative(screen.dp(18), screen.dp(12), screen.dp(18), screen.dp(4));
        Spoken.heading(title);
        box.addView(title, MATCH_PARENT, WRAP_CONTENT);
        RecyclerView line = new RecyclerView(screen);
        // Only what is in it can be chosen.
        line.setFocusable(false);
        line.setLayoutManager(
                new LinearLayoutManager(screen, LinearLayoutManager.HORIZONTAL, false));
        line.setRecycledViewPool(pool);
        line.setClipToPadding(false);
        line.setPaddingRelative(screen.dp(12), 0, screen.dp(12), 0);
        Covers covers = new Covers();
        line.setAdapter(covers);
        box.addView(line, MATCH_PARENT, WRAP_CONTENT);
        return new Cell(
                box,
                (LibraryAdapter.Shelf shelf) -> {
                    title.setText(shelf.title());
                    covers.show(shelf.videos());
                });
    }

    private final class Covers extends RecyclerView.Adapter<LibraryAdapter.Holder> {
        private List<Video> videos = List.of();

        Covers() {
            // Keeps the focus where it is when the shelf is filled again.
            setHasStableIds(true);
        }

        public long getItemId(int position) {
            return LibraryAdapter.id(videos.get(position).uri());
        }

        void show(List<Video> videos) {
            this.videos = videos;
            notifyDataSetChanged();
        }

        public int getItemCount() {
            return videos.size();
        }

        public LibraryAdapter.Holder onCreateViewHolder(ViewGroup parent, int type) {
            return new LibraryAdapter.Holder(cover());
        }

        public void onBindViewHolder(LibraryAdapter.Holder holder, int position) {
            holder.cell.show(videos.get(position));
        }
    }

    private LinearLayout line(int icon, TextView name, TextView note) {
        LinearLayout row = wide(screen.box(false));
        row.setPaddingRelative(screen.dp(20), screen.dp(10), screen.dp(16), screen.dp(10));
        row.setMinimumHeight(screen.dp(60));
        row.setBackground(screen.tile(screen.palette.background(), 12));
        row.setFocusable(true);
        ImageView image = new ImageView(screen);
        image.setImageResource(icon);
        image.setColorFilter(screen.palette.accent());
        row.addView(image, screen.dp(28), screen.dp(28));
        LinearLayout texts = screen.box(true);
        screen.pad(texts, 16, 0);
        screen.single(name);
        texts.addView(name, MATCH_PARENT, WRAP_CONTENT);
        screen.single(note);
        note.setPadding(0, screen.dp(4), 0, 0);
        texts.addView(note, MATCH_PARENT, WRAP_CONTENT);
        screen.flex(row, texts);
        return row;
    }

    Cell directory() {
        TextView name = screen.heading("", 16), note = screen.text("", 13, screen.palette.muted());
        LinearLayout row = line(R.drawable.ic_folders, name, note);
        return new Cell(
                row,
                (Catalog.Directory directory) -> {
                    name.setText(directory.name());
                    MediaFolder folder = screen.app().files.folder(directory.place().folder());
                    boolean gone = folder != null && !folder.available();
                    note.setTextColor(gone ? screen.palette.warning() : screen.palette.muted());
                    note.setText(
                            gone
                                    ? screen.getString(R.string.folder_unavailable)
                                    : screen.getResources()
                                            .getQuantityString(
                                                    R.plurals.videos,
                                                    directory.videos(),
                                                    directory.videos()));
                    row.setOnClickListener(v -> actions.enter(directory.place()));
                    row.setOnLongClickListener(
                            v -> {
                                actions.hold(directory);
                                return true;
                            });
                });
    }

    Cell up() {
        TextView name = screen.heading("", 16), note = screen.text("", 13, screen.palette.muted());
        LinearLayout row = line(R.drawable.ic_back, name, note);
        return new Cell(
                row,
                (LibraryAdapter.Up up) -> {
                    name.setText(up.name());
                    note.setText(R.string.folder_up);
                    row.setOnClickListener(v -> actions.enter(up.parent()));
                });
    }
}

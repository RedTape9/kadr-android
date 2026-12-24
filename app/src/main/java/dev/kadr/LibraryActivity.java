package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

public final class LibraryActivity extends Screen {
    private static final int FILES = 1, FOLDER = 2;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> images = new LruCache<>(32);
    private final Rows rows = new Rows();
    private List<Video> visible = new ArrayList<>();
    private Library library;
    private EditText search;
    private LinearLayout empty;
    private TextView title, hint, all, stars;
    private boolean favorites;
    private Documents documents;
    private PlaylistDialogs playlists;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        library = app().library;
        playlists = new PlaylistDialogs(this);
        documents = new Documents(getContentResolver());
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        header.setPaddingRelative(dp(16), dp(13), dp(4), dp(10));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.brand);
        header.addView(logo, dp(35), dp(35));
        TextView word = heading(getString(R.string.app_name), 24);
        single(word);
        word.setPaddingRelative(dp(8), 0, 0, 0);
        flex(header, word);
        header.addView(icon(R.drawable.ic_queue, R.string.playlists, playlists::browse));
        header.addView(icon(R.drawable.ic_search, R.string.search, this::toggleSearch));
        header.addView(icon(R.drawable.ic_sort, R.string.sort_order, this::sortDialog));
        header.addView(
                icon(
                        R.drawable.ic_settings,
                        R.string.settings,
                        () -> startActivity(new Intent(this, SettingsActivity.class))));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        search = new EditText(this);
        search.setHint(R.string.video_title_hint);
        search.setSingleLine();
        search.setVisibility(View.GONE);
        pad(search, 20, 12);
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        refresh();
                    }
                });
        root.addView(search, MATCH_PARENT, WRAP_CONTENT);
        LinearLayout tabs = box(false);
        pad(tabs, 18, 8);
        all = tab(R.string.all_videos, false);
        stars = tab(R.string.favorites, true);
        flex(tabs, all);
        flex(tabs, stars);
        TextView tv = tab(R.string.iptv_live, false);
        tv.setTextColor(MUTED);
        tv.setOnClickListener(v -> startActivity(new Intent(this, LiveActivity.class)));
        flex(tabs, tv);
        root.addView(tabs, MATCH_PARENT, WRAP_CONTENT);

        FrameLayout body = new FrameLayout(this);
        flex(root, body);
        ListView list = new ListView(this);
        list.setAdapter(rows);
        list.setDivider(null);
        list.setOnItemClickListener(
                (parent, v, index, id) ->
                        play(
                                visible.get(index).uri(),
                                visible.stream().map(Video::uri).collect(Collectors.toList())));
        list.setOnItemLongClickListener(
                (parent, v, index, id) -> {
                    options(visible.get(index));
                    return true;
                });
        body.addView(list);
        empty = box(true);
        empty.addView(new FilmArt(this), MATCH_PARENT, dp(182));
        title = heading("", 24);
        pad(title, 10, 14);
        empty.addView(title);
        hint = text("", 15, MUTED);
        hint.setLineSpacing(dp(4), 1);
        pad(hint, 18, 0);
        empty.addView(hint);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(empty);
        body.addView(scroll);
        list.setEmptyView(scroll);

        LinearLayout actions = box(false);
        pad(actions, 16, 16);
        TextView open = heading(getString(R.string.open_video), 16);
        open.setTextColor(INK);
        open.setMinHeight(dp(54));
        open.setBackground(tile(MINT, 18));
        open.setOnClickListener(v -> choose(false));
        flex(actions, open);
        ImageButton folder = icon(R.drawable.ic_folder, R.string.add_folder, () -> choose(true));
        ImageButton link = icon(R.drawable.ic_link, R.string.open_link, this::urlDialog);
        for (ImageButton b : new ImageButton[] {folder, link}) {
            b.setBackground(tile(PANEL, 18));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(54), dp(54));
            lp.setMarginStart(dp(10));
            actions.addView(b, lp);
        }
        root.addView(actions, MATCH_PARENT, WRAP_CONTENT);
        setContentView(root);
        Intent incoming = getIntent();
        Uri file = incoming.getData();
        if (state == null
                && Intent.ACTION_VIEW.equals(incoming.getAction())
                && file != null
                && "content".equals(file.getScheme())) {
            library.add(file.toString(), documents.title(file));
            play(file.toString(), Collections.singletonList(file.toString()));
        }
        library.whenReady(this::refresh);
    }

    private TextView tab(int label, boolean onlyStars) {
        TextView t = heading(getString(label), 15);
        t.setMinHeight(dp(46));
        t.setOnClickListener(
                v -> {
                    favorites = onlyStars;
                    refresh();
                });
        return t;
    }

    private void toggleSearch() {
        boolean show = search.getVisibility() != View.VISIBLE;
        search.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) search.requestFocus();
        else search.setText("");
    }

    private void sortDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.sort_order)
                .setSingleChoiceItems(
                        Arrays.stream(Sort.values())
                                .map(sort -> Texts.sort(this, sort))
                                .toArray(String[]::new),
                        app().settings.get(Preferences.SORT).ordinal(),
                        (dialog, i) -> {
                            app().settings.set(Preferences.SORT, Sort.values()[i]);
                            refresh();
                            dialog.dismiss();
                        })
                .show();
    }

    private void urlDialog() {
        EditText url = new EditText(this);
        url.setHint(R.string.link_hint);
        url.setSingleLine();
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle(R.string.open_link)
                        .setMessage(R.string.link_privacy)
                        .setView(url)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.open, null)
                        .show();
        dialog.getButton(-1)
                .setOnClickListener(
                        v -> {
                            String value = url.getText().toString().trim();
                            if (!Library.stream(value)) {
                                url.setError(getString(R.string.link_invalid));
                                return;
                            }
                            Uri uri = Uri.parse(value);
                            library.add(
                                    value,
                                    uri.getHost() + (uri.getPath() == null ? "" : uri.getPath()));
                            dialog.dismiss();
                            play(value, Collections.singletonList(value));
                        });
    }

    private void choose(boolean folder) {
        Intent intent =
                new Intent(folder ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
        if (!folder)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, folder ? FOLDER : FILES);
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clips = data.getClipData();
        if (clips != null)
            for (int i = 0; i < clips.getItemCount(); i++) uris.add(clips.getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        for (Uri uri : uris) {
            try {
                getContentResolver()
                        .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                toast(R.string.access_temporary);
            }
        }
        if (request == FOLDER) toast(R.string.searching_folder);
        worker.execute(
                () -> {
                    try {
                        Map<String, String> found = new LinkedHashMap<>();
                        if (request == FOLDER) found.putAll(documents.folder(uris.get(0)));
                        else for (Uri uri : uris) found.put(uri.toString(), documents.title(uri));
                        runWhenReady(
                                () -> {
                                    if (isDestroyed()) return;
                                    if (found.isEmpty()) {
                                        toast(R.string.folder_empty);
                                        return;
                                    }
                                    library.addAll(found);
                                    favorites = false;
                                    search.setText("");
                                    refresh();
                                    List<String> queue = new ArrayList<>(found.keySet());
                                    if (request == FILES) play(queue.get(0), queue);
                                    else
                                        toast(
                                                getResources()
                                                        .getQuantityString(
                                                                R.plurals.videos_found,
                                                                found.size(),
                                                                found.size()));
                                });
                    } catch (RuntimeException denied) {
                        runOnUiThread(() -> toast(R.string.files_unreadable));
                    }
                });
    }

    private void runWhenReady(Runnable action) {
        runOnUiThread(() -> library.whenReady(action));
    }

    void play(String uri, List<String> queue) {
        app().queue = queue;
        startActivity(new Intent(this, PlayerActivity.class).setData(Uri.parse(uri)));
    }

    private void options(Video item) {
        new AlertDialog.Builder(this)
                .setTitle(Texts.title(this, item))
                .setItems(
                        new String[] {
                            getString(
                                    item.favorite()
                                            ? R.string.favorite_remove
                                            : R.string.favorite_add),
                            getString(R.string.watch_from_start),
                            getString(R.string.playlist_add),
                            getString(R.string.remove_from_library)
                        },
                        (d, i) -> {
                            if (i == 0) library.star(item.uri());
                            else if (i == 1) {
                                library.progress(item.uri(), 0, item.duration());
                                play(item.uri(), Collections.singletonList(item.uri()));
                            } else if (i == 2) playlists.add(item.uri());
                            else {
                                playlists.forget(item.uri());
                                app().remembered.forget(item.uri());
                                library.remove(item.uri());
                            }
                            refresh();
                        })
                .show();
    }

    protected void onResume() {
        super.onResume();
        refresh();
    }

    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void refresh() {
        String q = search.getText().toString();
        visible = library.list(q, favorites);
        Sort sort = app().settings.get(Preferences.SORT);
        if (sort == Sort.TITLE)
            visible.sort(
                    Comparator.comparing(
                            v -> Texts.title(this, v), String.CASE_INSENSITIVE_ORDER));
        if (sort == Sort.DURATION) visible.sort(Comparator.comparingLong(Video::duration).reversed());
        for (TextView t : new TextView[] {all, stars}) {
            boolean active = (t == stars) == favorites;
            t.setBackground(tile(active ? PANEL : INK, 15));
            t.setTextColor(active ? MINT : MUTED);
        }
        title.setText(
                !q.isEmpty()
                        ? R.string.search_empty
                        : favorites ? R.string.favorites_empty : R.string.library_title);
        hint.setText(
                !q.isEmpty()
                        ? R.string.search_hint
                        : favorites
                                ? R.string.favorites_hint
                                : R.string.library_hint);
        empty.setVisibility(library.ready() ? View.VISIBLE : View.INVISIBLE);
        rows.notifyDataSetChanged();
    }

    private final class Rows extends BaseAdapter {
        public int getCount() {
            return visible.size();
        }

        public Video getItem(int i) {
            return visible.get(i);
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int i, View recycled, ViewGroup parent) {
            Video v = getItem(i);
            LinearLayout row = box(false);
            row.setPaddingRelative(dp(16), dp(9), dp(5), dp(9));
            ImageView image = new ImageView(LibraryActivity.this);
            image.setBackground(tile(PANEL, 11));
            image.setClipToOutline(true);
            image.setImageResource(R.drawable.ic_play);
            image.setScaleType(ImageView.ScaleType.CENTER);
            row.addView(image, dp(101), dp(65));
            thumbnail(image, v.uri());
            LinearLayout details = box(true);
            pad(details, 12, 0);
            TextView name = heading(Texts.title(LibraryActivity.this, v), 16);
            single(name);
            details.addView(name, MATCH_PARENT, WRAP_CONTENT);
            String length =
                    v.duration() > 0
                            ? Playback.time(v.duration())
                            : getString(
                                    Library.stream(v.uri()) ? R.string.stream : R.string.video);
            TextView time =
                    text(
                            (v.position() > 0 ? Playback.time(v.position()) + "  /  " : "")
                                    + length,
                            13,
                            MUTED);
            single(time);
            time.setTextDirection(View.TEXT_DIRECTION_LTR);
            pad(time, 0, 5);
            details.addView(time, MATCH_PARENT, WRAP_CONTENT);
            if (v.position() > 0 && v.duration() > 0) {
                ProgressBar progress =
                        new ProgressBar(
                                LibraryActivity.this,
                                null,
                                android.R.attr.progressBarStyleHorizontal);
                progress.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                progress.setProgress((int) (100.0 * v.position() / v.duration()));
                details.addView(progress, MATCH_PARENT, dp(5));
            }
            flex(row, details);
            ImageButton heart =
                    icon(
                            R.drawable.ic_heart,
                            v.favorite() ? R.string.favorite_remove : R.string.favorite_add,
                            () -> {
                                library.star(v.uri());
                                refresh();
                            });
            heart.setColorFilter(v.favorite() ? MINT : 0xff697070);
            heart.setFocusable(false);
            row.addView(heart);
            return row;
        }
    }

    private void thumbnail(ImageView image, String uri) {
        if (Protocols.network(uri)) return;
        Bitmap cached = images.get(uri);
        if (cached != null) {
            show(image, cached);
            return;
        }
        worker.execute(
                () -> {
                    MediaMetadataRetriever reader = new MediaMetadataRetriever();
                    try {
                        reader.setDataSource(this, Uri.parse(uri));
                        Bitmap frame =
                                reader.getScaledFrameAtTime(
                                        -1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 200);
                        if (frame != null) {
                            images.put(uri, frame);
                            runOnUiThread(() -> show(image, frame));
                        }
                    } catch (Exception ignored) {
                        /* LibVLC may still decode this format. */
                    } finally {
                        try {
                            reader.release();
                        } catch (Exception ignored) {
                        }
                    }
                });
    }

    private void show(ImageView image, Bitmap frame) {
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImageBitmap(frame);
    }
}

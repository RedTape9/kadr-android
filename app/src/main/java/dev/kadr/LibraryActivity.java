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
    private int sort;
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
        header.setPadding(dp(20), dp(13), dp(8), dp(10));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.brand);
        header.addView(logo, dp(35), dp(35));
        TextView word = heading("Kadr", 27);
        single(word);
        pad(word, 10, 0);
        flex(header, word);
        header.addView(icon(R.drawable.ic_queue, "Плейлисты", playlists::browse));
        header.addView(icon(R.drawable.ic_search, "Поиск", this::toggleSearch));
        header.addView(icon(R.drawable.ic_sort, "Сортировка", this::sortDialog));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        search = new EditText(this);
        search.setHint("Название видео");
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
        all = tab("Все видео", false);
        stars = tab("Избранное", true);
        flex(tabs, all);
        flex(tabs, stars);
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
        TextView open = heading("Открыть видео", 16);
        open.setTextColor(INK);
        open.setMinHeight(dp(54));
        open.setBackground(tile(MINT, 18));
        open.setOnClickListener(v -> choose(false));
        flex(actions, open);
        ImageButton folder = icon(R.drawable.ic_folder, "Добавить папку", () -> choose(true));
        ImageButton link = icon(R.drawable.ic_link, "Открыть ссылку", this::urlDialog);
        for (ImageButton b : new ImageButton[] {folder, link}) {
            b.setBackground(tile(PANEL, 18));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(54), dp(54));
            lp.leftMargin = dp(10);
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

    private TextView tab(String label, boolean onlyStars) {
        TextView t = heading(label, 15);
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
                .setTitle("Сортировка")
                .setSingleChoiceItems(
                        new String[] {"Недавние", "По названию", "По длительности"},
                        sort,
                        (dialog, i) -> {
                            sort = i;
                            refresh();
                            dialog.dismiss();
                        })
                .show();
    }

    private void urlDialog() {
        EditText url = new EditText(this);
        url.setHint("https://…  или  rtsp://…");
        url.setSingleLine();
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("Открыть ссылку")
                        .setMessage(
                                "Адрес сохранится на устройстве. Для защищённого соединения"
                                    + " используйте HTTPS.")
                        .setView(url)
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Открыть", null)
                        .show();
        dialog.getButton(-1)
                .setOnClickListener(
                        v -> {
                            String value = url.getText().toString().trim();
                            if (!Library.stream(value)) {
                                url.setError("Нужна ссылка HTTP, HTTPS или RTSP");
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
                toast("Доступ к файлу может быть временным");
            }
        }
        if (request == FOLDER) toast("Ищу видео в папке…");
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
                                        toast("В папке нет видео");
                                        return;
                                    }
                                    library.addAll(found);
                                    favorites = false;
                                    search.setText("");
                                    refresh();
                                    List<String> queue = new ArrayList<>(found.keySet());
                                    if (request == FILES) play(queue.get(0), queue);
                                    else toast("Найдено видео • " + found.size());
                                });
                    } catch (RuntimeException denied) {
                        runOnUiThread(() -> toast("Не удалось прочитать файлы"));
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
                .setTitle(item.title())
                .setItems(
                        new String[] {
                            item.favorite() ? "Из избранного" : "В избранное",
                            "Смотреть сначала",
                            "Добавить в плейлист",
                            "Убрать из медиатеки"
                        },
                        (d, i) -> {
                            if (i == 0) library.star(item.uri());
                            else if (i == 1) {
                                library.progress(item.uri(), 0, item.duration());
                                play(item.uri(), Collections.singletonList(item.uri()));
                            } else if (i == 2) playlists.add(item.uri());
                            else {
                                playlists.forget(item.uri());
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
        if (sort == 1)
            visible.sort(Comparator.comparing(Video::title, String.CASE_INSENSITIVE_ORDER));
        if (sort == 2) visible.sort(Comparator.comparingLong(Video::duration).reversed());
        for (TextView t : new TextView[] {all, stars}) {
            boolean active = (t == stars) == favorites;
            t.setBackground(tile(active ? PANEL : INK, 15));
            t.setTextColor(active ? MINT : MUTED);
        }
        title.setText(
                !q.isEmpty()
                        ? "Ничего не найдено"
                        : favorites ? "Пока нет избранного" : "Ваша медиатека");
        hint.setText(
                !q.isEmpty()
                        ? "Попробуйте другое название"
                        : favorites
                                ? "Нажмите на сердце рядом с видео"
                                : "Откройте видео или добавьте папку.\n"
                                      + "Kadr запомнит, где вы остановились.");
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
            row.setPadding(dp(16), dp(9), dp(5), dp(9));
            ImageView image = new ImageView(LibraryActivity.this);
            image.setBackground(tile(PANEL, 11));
            image.setClipToOutline(true);
            image.setImageResource(R.drawable.ic_play);
            image.setScaleType(ImageView.ScaleType.CENTER);
            row.addView(image, dp(101), dp(65));
            thumbnail(image, v.uri());
            LinearLayout details = box(true);
            pad(details, 12, 0);
            TextView name = heading(v.title(), 16);
            single(name);
            details.addView(name, MATCH_PARENT, WRAP_CONTENT);
            String length =
                    v.duration() > 0
                            ? Playback.time(v.duration())
                            : Library.stream(v.uri()) ? "Поток" : "Видео";
            TextView time =
                    text(
                            (v.position() > 0 ? Playback.time(v.position()) + "  /  " : "")
                                    + length,
                            13,
                            MUTED);
            single(time);
            pad(time, 0, 5);
            details.addView(time, MATCH_PARENT, WRAP_CONTENT);
            if (v.position() > 0 && v.duration() > 0) {
                ProgressBar progress =
                        new ProgressBar(
                                LibraryActivity.this,
                                null,
                                android.R.attr.progressBarStyleHorizontal);
                progress.setProgress((int) (100.0 * v.position() / v.duration()));
                details.addView(progress, MATCH_PARENT, dp(5));
            }
            flex(row, details);
            ImageButton heart =
                    icon(
                            R.drawable.ic_heart,
                            v.favorite() ? "Из избранного" : "В избранное",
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
        if (Library.stream(uri)) return;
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

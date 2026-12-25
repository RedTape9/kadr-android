package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;

import java.util.*;

/** Takes videos into the private area, hidden or sealed, and asks about the originals. */
final class PrivateImport {
    private final PrivateActivity screen;
    private Map<String, String> waiting = Map.of();

    PrivateImport(PrivateActivity screen) {
        this.screen = screen;
    }

    private Privacy privacy() {
        return screen.app().privacy;
    }

    void library() {
        List<Video> videos = new ArrayList<>();
        for (Video video : screen.app().library.list("", false))
            if (video.uri().startsWith("content://")) videos.add(video);
        if (videos.isEmpty()) {
            screen.toast(R.string.search_empty);
            return;
        }
        boolean[] chosen = new boolean[videos.size()];
        new AlertDialog.Builder(screen)
                .setTitle(R.string.private_from_library)
                .setMultiChoiceItems(
                        videos.stream()
                                .map(video -> Texts.title(screen, video))
                                .toArray(String[]::new),
                        chosen,
                        (d, i, on) -> chosen[i] = on)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        android.R.string.ok,
                        (d, b) -> {
                            Map<String, String> picked = new LinkedHashMap<>();
                            for (int i = 0; i < chosen.length; i++)
                                if (chosen[i])
                                    picked.put(videos.get(i).uri(), videos.get(i).title());
                            if (!picked.isEmpty()) choose(picked);
                        })
                .show();
    }

    void files(Intent data) {
        List<Uri> uris = new ArrayList<>();
        ClipData clips = data.getClipData();
        if (clips != null)
            for (int i = 0; i < clips.getItemCount(); i++) uris.add(clips.getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        ContentResolver resolver = screen.getContentResolver();
        Documents documents = new Documents(resolver);
        Map<String, String> picked = new LinkedHashMap<>();
        for (Uri uri : uris) {
            for (int access :
                    new int[] {
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    })
                try {
                    resolver.takePersistableUriPermission(uri, access);
                } catch (SecurityException temporary) {
                    // It lasts long enough for a copy.
                }
            picked.put(uri.toString(), documents.title(uri));
        }
        waiting = picked;
        pending();
    }

    /** Goes on with chosen files as soon as the area is open. */
    void pending() {
        if (waiting.isEmpty() || !privacy().unlocked()) return;
        Map<String, String> picked = waiting;
        waiting = Map.of();
        choose(picked);
    }

    private void choose(Map<String, String> picked) {
        LinearLayout box = screen.box(true);
        screen.pad(box, 12, 8);
        ScrollView scroll = new Scroller(screen);
        scroll.addView(box);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.private_add)
                        .setView(scroll)
                        .setNegativeButton(R.string.cancel, null)
                        .create();
        option(
                box,
                R.string.private_seal,
                R.string.private_seal_hint,
                () -> {
                    dialog.dismiss();
                    next(new ArrayDeque<>(picked.entrySet()), true, new ArrayList<>());
                });
        option(
                box,
                R.string.private_hide,
                R.string.private_hide_hint,
                () -> {
                    dialog.dismiss();
                    next(new ArrayDeque<>(picked.entrySet()), false, new ArrayList<>());
                });
        dialog.show();
    }

    private void option(LinearLayout box, int name, int hint, Runnable action) {
        LinearLayout row = screen.box(true);
        row.setBackground(screen.tile(screen.palette.surface(), 12));
        screen.pad(row, 14, 12);
        row.setFocusable(true);
        for (TextView text :
                new TextView[] {
                    screen.heading(screen.getString(name), 16),
                    screen.text(screen.getString(hint), 13, screen.palette.muted())
                }) {
            text.setGravity(Gravity.START);
            text.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            text.setPadding(0, screen.dp(3), 0, screen.dp(3));
            row.addView(text, MATCH_PARENT, WRAP_CONTENT);
        }
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams place =
                new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        place.setMargins(0, screen.dp(4), 0, screen.dp(4));
        box.addView(row, place);
    }

    /** One after the other, so that at most one copy is unfinished. */
    private void next(Deque<Map.Entry<String, String>> left, boolean seal, List<String> sealed) {
        Map.Entry<String, String> video = left.poll();
        if (video == null) {
            if (screen.isDestroyed()) return;
            screen.refresh();
            if (!sealed.isEmpty()) originals(sealed);
            return;
        }
        String source = video.getKey(), title = video.getValue();
        if (!seal) {
            privacy().hide(source, title, result -> done(result, title, left, false, sealed));
            return;
        }
        if (screen.isDestroyed()) return;
        ProgressText progress = new ProgressText(screen, R.string.private_working);
        privacy()
                .seal(
                        source,
                        title,
                        progress::show,
                        result -> {
                            progress.close();
                            if (result == Privacy.Result.DONE) sealed.add(source);
                            done(result, title, left, true, sealed);
                        });
    }

    private void done(
            Privacy.Result result,
            String title,
            Deque<Map.Entry<String, String>> left,
            boolean seal,
            List<String> sealed) {
        if (result != Privacy.Result.DONE && !screen.isDestroyed())
            screen.toast(
                    screen.getString(
                            result == Privacy.Result.NO_SPACE
                                    ? R.string.private_no_space
                                    : R.string.private_failed,
                            title));
        next(left, seal, sealed);
    }

    private void originals(List<String> sources) {
        int count = sources.size();
        new AlertDialog.Builder(screen)
                .setMessage(
                        screen.getResources()
                                .getQuantityString(
                                        R.plurals.private_delete_originals, count, count))
                .setNegativeButton(R.string.private_keep_original, null)
                .setPositiveButton(
                        R.string.private_delete,
                        (d, b) -> privacy().deleteOriginals(sources, this::deleted))
                .show();
    }

    private void deleted(boolean all) {
        if (all || screen.isDestroyed()) return;
        new AlertDialog.Builder(screen)
                .setMessage(R.string.private_original_kept)
                .setPositiveButton(R.string.got_it, null)
                .show();
    }
}

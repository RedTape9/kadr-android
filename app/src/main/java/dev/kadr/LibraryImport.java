package dev.kadr;

import android.app.Activity;
import android.content.*;
import android.net.Uri;

import java.util.*;
import java.util.concurrent.*;

/** Adds files and folders picked in the system's file dialog. */
final class LibraryImport {
    private static final int FILES = 1, FOLDER = 2;
    private final LibraryActivity screen;
    private final ExecutorService worker = Workers.single();
    private final Documents documents;

    LibraryImport(LibraryActivity screen) {
        this.screen = screen;
        documents = new Documents(screen.getContentResolver());
    }

    void close() {
        worker.shutdownNow();
    }

    void files() {
        choose(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
                FILES);
    }

    void folder() {
        choose(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), FOLDER);
    }

    private void choose(Intent intent, int request) {
        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            screen.startActivityForResult(intent, request);
        } catch (ActivityNotFoundException none) {
            screen.toast(R.string.files_unreadable);
        }
    }

    void result(int request, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null) return;
        List<Uri> uris = uris(data);
        if (uris.isEmpty()) return;
        boolean kept = true;
        for (Uri uri : uris) kept &= documents.keep(uri);
        if (!kept) screen.toast(R.string.access_temporary);
        if (request == FOLDER) addFolder(uris.get(0));
        else if (request == FILES) addFiles(uris);
    }

    private static List<Uri> uris(Intent data) {
        List<Uri> uris = new ArrayList<>();
        ClipData clips = data.getClipData();
        if (clips != null)
            for (int i = 0; i < clips.getItemCount(); i++) uris.add(clips.getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        return uris;
    }

    private void addFolder(Uri tree) {
        screen.toast(R.string.searching_folder);
        screen.app()
                .sync
                .add(
                        tree,
                        added -> {
                            if (screen.isDestroyed()) return;
                            if (added < 0) screen.toast(R.string.files_unreadable);
                            else if (added == 0) screen.toast(R.string.folder_empty);
                            else {
                                screen.toast(
                                        screen.getResources()
                                                .getQuantityString(
                                                        R.plurals.videos_found, added, added));
                                screen.showAll();
                            }
                        });
    }

    private void addFiles(List<Uri> uris) {
        worker.execute(
                () -> {
                    Map<String, String> found = new LinkedHashMap<>();
                    for (Uri uri : uris) found.put(uri.toString(), documents.title(uri));
                    screen.runOnUiThread(
                            () -> screen.app().library.whenReady(() -> play(found)));
                });
    }

    private void play(Map<String, String> found) {
        if (screen.isDestroyed()) return;
        Map.Entry<String, String> first = found.entrySet().iterator().next();
        if (found.size() == 1 && Links.isPlaylist(first.getValue(), null)) {
            screen.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(first.getKey()))
                            .setClass(screen, OpenActivity.class));
            return;
        }
        screen.app().library.addAll(found);
        screen.showAll();
        List<String> queue = new ArrayList<>(found.keySet());
        screen.play(queue.get(0), queue);
    }
}

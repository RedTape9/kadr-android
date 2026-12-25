package dev.kadr;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;

import java.io.*;

/** Keeps a frame or a part of the video. */
final class CaptureMenu extends PlayerMenu {
    static final int PERMISSION = 76;
    private Runnable waiting;
    private boolean working;

    CaptureMenu(PlayerActivity screen) {
        super(screen);
    }

    void screenshot() {
        withPermission(this::takeScreenshot);
    }

    private void withPermission(Runnable action) {
        if (GalleryFiles.allowed(screen)) {
            action.run();
            return;
        }
        waiting = action;
        screen.requestPermissions(
                new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, PERMISSION);
    }

    void permissionAnswered() {
        Runnable action = waiting;
        waiting = null;
        if (!GalleryFiles.allowed(screen)) screen.toast(R.string.storage_needed);
        else if (action != null && screen.ready()) action.run();
    }

    private String name(long time, String extension) {
        return MediaFormats.file(
                Texts.title(screen, service().current()), Math.max(0, time), extension);
    }

    private void takeScreenshot() {
        PictureSize size = engine().size();
        String name = name(engine().position(), "png");
        engine().capture(
                        size.width(),
                        size.height(),
                        image -> {
                            if (image == null) screen.toast(R.string.picture_unreadable);
                            else save(name, "image/png", file -> write(image, file));
                        });
    }

    private static void write(Bitmap image, android.os.ParcelFileDescriptor file)
            throws IOException {
        try (OutputStream out = new FileOutputStream(file.getFileDescriptor())) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException();
        }
    }

    private void save(String name, String mime, GalleryFiles.Writer writer) {
        Context app = screen.getApplicationContext();
        screen.work(
                () -> {
                    try {
                        return GalleryFiles.save(app, name, mime, writer);
                    } catch (IOException | RuntimeException failed) {
                        return Uri.EMPTY;
                    }
                },
                uri -> {
                    if (uri.equals(Uri.EMPTY)) screen.toast(R.string.save_failed);
                    else saved(uri, mime, null);
                });
    }

    private void saved(Uri uri, String mime, String remark) {
        if (screen.isFinishing()) return;
        String folder = text(R.string.saved_in, GalleryFiles.folder(mime.startsWith("video/")));
        new AlertDialog.Builder(screen)
                .setMessage(remark == null ? folder : folder + "\n\n" + remark)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.share, (dialog, button) -> share(uri, mime))
                .show();
    }

    private void share(Uri uri, String mime) {
        Intent send =
                new Intent(Intent.ACTION_SEND)
                        .setType(mime)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, uri));
        screen.startActivity(Intent.createChooser(send, null));
    }

    boolean canClip() {
        return session().policy().b() >= 0 && engine().duration() > 0;
    }

    void clip() {
        confirm(
                text(R.string.clip_save),
                text(R.string.clip_hint),
                () -> withPermission(this::saveClip),
                () -> {});
    }

    private record Clip(Uri uri, String mime, boolean silent, int problem) {}

    private void saveClip() {
        if (!canClip() || working) return;
        working = true;
        long start = session().policy().a(), end = session().policy().b();
        Uri source = Uri.parse(session().current());
        String title = Texts.title(screen, service().current());
        Context app = screen.getApplicationContext();
        screen.toast(R.string.clip_working);
        screen.work(
                () -> export(app, source, title, start, end),
                clip -> {
                    working = false;
                    if (clip.problem != 0) screen.toast(clip.problem);
                    else
                        saved(
                                clip.uri,
                                clip.mime,
                                clip.silent ? text(R.string.clip_silent) : null);
                });
    }

    private static Clip export(Context app, Uri source, String title, long start, long end) {
        try (ClipExporter exporter = new ClipExporter(app, source)) {
            ClipFormat format = exporter.format();
            if (format == null) return new Clip(null, null, false, R.string.clip_unsupported);
            boolean webm = format.container() == ClipFormat.Container.WEBM;
            String mime = webm ? "video/webm" : "video/mp4";
            Uri saved =
                    GalleryFiles.save(
                            app,
                            MediaFormats.file(title, start, webm ? "webm" : "mp4"),
                            mime,
                            file -> exporter.write(file.getFileDescriptor(), start, end));
            return new Clip(saved, mime, format.silent(), 0);
        } catch (IOException | RuntimeException failed) {
            return new Clip(null, null, false, R.string.save_failed);
        }
    }
}

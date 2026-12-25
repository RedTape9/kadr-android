package dev.kadr;

import android.content.Intent;
import android.net.Uri;

import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;

/** Subtitles inside the video, beside it and from elsewhere. */
final class CaptionMenu extends PlayerMenu {
    static final int FILE = 76;
    private final ExecutorService worker = Workers.single();
    private final CaptionStyles styles;
    private String wanted;

    CaptionMenu(PlayerActivity screen) {
        super(screen);
        styles = new CaptionStyles(screen, worker);
    }

    void close() {
        worker.shutdownNow();
    }

    /** A panel is gone. */
    void closed() {
        styles.closed();
    }

    private CaptionControl control() {
        return service().captions;
    }

    private String mark(boolean chosen, String label) {
        return (chosen ? "✓  " : "") + label;
    }

    void show() {
        List<Row> rows = new ArrayList<>();
        rows.add(row(R.string.subtitles_open, this::open));
        rows.add(row(R.string.subtitles_online, () -> new SubtitleResults(screen, this).start()));
        CaptionDeck.Source second = control().deck.source(CaptionDeck.SECOND);
        if (second != null || !control().deck.sources().isEmpty())
            rows.add(
                    new Row(
                            labeled(
                                    R.string.captions_second,
                                    second == null ? text(R.string.captions_off) : second.name()),
                            this::second));
        rows.add(row(R.string.captions_sync, () -> new CaptionSync(screen).show()));
        rows.add(row(R.string.captions_style, styles::show));
        rows.addAll(first());
        choose(text(R.string.subtitles), rows);
    }

    private List<Row> first() {
        CaptionDeck.Source shown = control().deck.source(CaptionDeck.FIRST);
        List<Track> tracks = engine().tracks(Track.Kind.SUBTITLE);
        int selected = engine().selected(Track.Kind.SUBTITLE);
        List<Row> rows = new ArrayList<>();
        if (tracks.isEmpty() && control().deck.sources().isEmpty()) return rows;
        rows.add(
                new Row(
                        mark(shown == null && selected == Track.NONE, text(R.string.turn_off)),
                        () -> control().choose(Track.NONE)));
        for (int i = 0; i < tracks.size(); i++) {
            Track track = tracks.get(i);
            if (control().covers(track.id())) continue;
            rows.add(
                    new Row(
                            mark(
                                    shown == null && selected == track.id(),
                                    Texts.track(screen, track, i + 1)),
                            () -> control().choose(track.id())));
        }
        for (CaptionDeck.Source source : control().deck.sources())
            rows.add(
                    new Row(
                            mark(control().shows(source), source.name()),
                            () -> choose(CaptionDeck.FIRST, source)));
        return rows;
    }

    private void second() {
        CaptionDeck.Source shown = control().deck.source(CaptionDeck.SECOND);
        List<Row> rows = new ArrayList<>();
        rows.add(
                new Row(
                        mark(shown == null, text(R.string.turn_off)),
                        () -> control().choose(CaptionDeck.SECOND, null)));
        for (CaptionDeck.Source source : control().deck.sources())
            rows.add(
                    new Row(
                            mark(source.equals(shown), source.name()),
                            () -> choose(CaptionDeck.SECOND, source)));
        choose(text(R.string.captions_second), rows);
    }

    private void choose(int slot, CaptionDeck.Source source) {
        if (control().failed(source)) screen.toast(R.string.subtitles_unreadable);
        control().choose(slot, source);
    }

    private void open() {
        wanted = control().video();
        screen.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"),
                FILE);
    }

    void result(int request, Intent data) {
        if (request == CaptionStyles.FONT && data != null) styles.font(data.getData());
        if (request != FILE || data == null || data.getData() == null || !screen.ready()) return;
        String video = wanted;
        boolean keep = control().remembers();
        worker.execute(() -> add(video, data.getData(), keep));
    }

    private void add(String video, Uri uri, boolean keep) {
        try (InputStream in = screen.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException();
            String name = new Documents(screen.getContentResolver()).title(uri);
            byte[] data = RemoteText.bytes(in, CaptionFiles.MAX_BYTES);
            String language = TrackRule.languageOf(name, "");
            CaptionDeck.Source source =
                    keep
                            ? CaptionFiles.keep(screen, name, language, data)
                            : CaptionFiles.borrow(screen, name, language, data);
            screen.runOnUiThread(() -> added(video, source));
        } catch (IOException | RuntimeException bad) {
            screen.runOnUiThread(() -> screen.toast(R.string.subtitles_unreadable));
        }
    }

    /** Pictures and rare formats are left to the engine. */
    void added(String video, CaptionDeck.Source source) {
        if (screen.isDestroyed() || !screen.ready() || !control().video().equals(video)) return;
        if (Captions.readable(source.uri())) {
            control().add(video, source);
            screen.toast(R.string.subtitles_added);
            return;
        }
        boolean ok = engine().addSubtitles(source.uri());
        if (ok) control().deck.choose(CaptionDeck.FIRST, null);
        screen.toast(ok ? R.string.subtitles_added : R.string.subtitles_failed);
    }
}

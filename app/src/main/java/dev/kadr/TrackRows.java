package dev.kadr;

import java.util.*;

/** The tracks of one kind, ready to be chosen. */
final class TrackRows extends PlayerMenu {
    TrackRows(PlayerActivity screen) {
        super(screen);
    }

    List<Row> of(Track.Kind kind) {
        List<Track> tracks = engine().tracks(kind);
        List<Row> rows = new ArrayList<>();
        if (tracks.isEmpty()) return rows;
        rows.add(row(kind, Track.NONE, text(R.string.turn_off)));
        for (int i = 0; i < tracks.size(); i++)
            rows.add(row(kind, tracks.get(i).id(), Texts.track(screen, tracks.get(i), i + 1)));
        return rows;
    }

    private Row row(Track.Kind kind, int id, String label) {
        PlaybackPreferences preferences = service().preferences;
        return new Row(
                (engine().selected(kind) == id ? "✓  " : "") + label,
                () -> {
                    if (kind == Track.Kind.SUBTITLE) preferences.chooseSubtitleTrack(id);
                    else preferences.chooseAudioTrack(id);
                });
    }
}

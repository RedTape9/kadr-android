package dev.kadr;

import android.text.format.Formatter;

import java.util.StringJoiner;

/** What the current media consists of. */
final class InfoMenu extends PlayerMenu {
    private VideoDetails details = VideoDetails.UNKNOWN;
    private String support = "";

    InfoMenu(PlayerActivity screen) {
        super(screen);
    }

    void show() {
        String uri = session().current();
        details = VideoDetails.UNKNOWN;
        screen.panel.show(text(R.string.info), this::rows);
        // A second connection could end the first one.
        if (service().live.exclusive()) return;
        screen.work(
                () -> HdrSupport.decoder(screen),
                found -> {
                    support = found;
                    screen.panel.refresh(text(R.string.info));
                });
        screen.work(
                () -> VideoDetails.read(screen.getApplicationContext(), uri),
                found -> {
                    if (!uri.equals(session().current())) return;
                    details = found;
                    screen.panel.refresh(text(R.string.info));
                });
    }

    private void rows(PlayerPanel panel) {
        String name = service().title();
        MediaInfo info = engine().info();
        panel.info(null, service().secret()
                        ? screen.app().privacy.title(session().current())
                        : name);
        if (!info.title().isEmpty() && !info.title().equals(name))
            panel.info(null, info.title());
        if (!info.nowPlaying().isEmpty()) panel.info(null, info.nowPlaying());
        String container = MediaFormats.container(details.mime(), name);
        if (!container.isEmpty()) panel.info(text(R.string.info_container), container);
        if (details.size() > 0)
            panel.info(
                    text(R.string.info_size), Formatter.formatFileSize(screen, details.size()));
        long length = engine().duration();
        if (length > 0) panel.info(text(R.string.info_length), Playback.time(length));
        if (details.bitrate() > 0)
            panel.info(text(R.string.info_bitrate), Texts.bitrate(screen, details.bitrate()));
        if (!details.colour().isEmpty())
            panel.info(text(R.string.info_color), Texts.ltr(screen, details.colour()));
        if (!support.isEmpty()) {
            panel.info(text(R.string.hdr_display), HdrSupport.display(screen));
            panel.info(text(R.string.hdr_decoder), support);
        }
        int[] count = new int[Track.Kind.values().length];
        for (Track track : info.tracks()) {
            int number = ++count[track.kind().ordinal()];
            panel.info(text(name(track.kind()), number), describe(track, number));
        }
    }

    private static int name(Track.Kind kind) {
        return switch (kind) {
            case VIDEO -> R.string.info_video;
            case AUDIO -> R.string.info_audio;
            case SUBTITLE -> R.string.info_subtitle;
        };
    }

    private String describe(Track track, int number) {
        StringJoiner parts = new StringJoiner(" · ");
        if (track.kind() == Track.Kind.VIDEO) {
            if (!track.codec().isEmpty()) parts.add(Codecs.name(track.codec()));
            if (track.width() > 0)
                parts.add(Texts.ltr(screen, track.width() + " × " + track.height()));
            if (track.frameRate() > 0)
                parts.add(Texts.frameRate(screen, track.frameRate()));
        } else {
            parts.add(Texts.track(screen, track, number));
            if (track.kind() == Track.Kind.SUBTITLE && !track.codec().isEmpty())
                parts.add(track.codec());
        }
        if (track.sampleRate() > 0)
            parts.add(Texts.frequency(screen, track.sampleRate()));
        if (track.bitrate() > 0) parts.add(Texts.bitrate(screen, track.bitrate()));
        return parts.length() == 0 ? "—" : parts.toString();
    }
}

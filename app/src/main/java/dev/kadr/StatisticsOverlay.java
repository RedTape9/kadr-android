package dev.kadr;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.view.*;
import android.widget.*;

import java.util.StringJoiner;

/** Live numbers about decoding in the corner of the video. */
final class StatisticsOverlay {
    static final int COLOR = 0xaa101314;
    private final PlayerActivity screen;
    private final TextView lines;
    private boolean wanted;

    StatisticsOverlay(PlayerActivity screen, FrameLayout stage) {
        this.screen = screen;
        lines = screen.text("", 12, screen.palette.text());
        lines.setGravity(Gravity.START);
        lines.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        lines.setLineSpacing(screen.dp(3), 1);
        lines.setBackgroundColor(COLOR);
        screen.pad(lines, 10, 8);
        lines.setVisibility(View.GONE);
        FrameLayout.LayoutParams place =
                new FrameLayout.LayoutParams(
                        WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.START);
        place.setMargins(screen.dp(12), screen.dp(66), screen.dp(12), 0);
        stage.addView(lines, place);
    }

    boolean wanted() {
        return wanted;
    }

    void toggle() {
        wanted = !wanted;
    }

    void render(boolean hidden) {
        boolean visible = wanted && !hidden;
        lines.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) lines.setText(describe(screen.service));
    }

    private String describe(PlaybackService service) {
        StringJoiner text = new StringJoiner("\n");
        VideoEngine engine = service.engine;
        for (Track track : engine.tracks(Track.Kind.VIDEO))
            if (track.id() == engine.selected(Track.Kind.VIDEO) && track.width() > 0) {
                StringJoiner video = new StringJoiner(" · ");
                video.add(Codecs.name(track.codec()));
                video.add(Texts.ltr(screen, track.width() + " × " + track.height()));
                if (track.frameRate() > 0)
                    video.add(Texts.frameRate(screen, track.frameRate()));
                text.add(video.toString());
            }
        // LibVLC does not tell what it has chosen in the end.
        text.add(
                screen.getString(
                        R.string.stats_decoder,
                        screen.getString(
                                service.hardware()
                                        ? R.string.stats_decoder_hardware
                                        : R.string.decoder_option_software)));
        text.add(
                screen.getString(
                        R.string.stats_buffer,
                        Texts.percent(screen, engine.buffered() / 100f)));
        engine.statistics()
                .ifPresent(
                        numbers -> {
                            text.add(
                                    screen.getString(
                                            R.string.stats_rate,
                                            Texts.bitrate(
                                                    screen,
                                                    Math.max(
                                                            numbers.inputBitrate(),
                                                            numbers.demuxBitrate()))));
                            text.add(
                                    screen.getString(
                                            R.string.stats_frames,
                                            Texts.count(screen, numbers.displayedPictures()),
                                            Texts.count(screen, numbers.lostPictures())));
                            text.add(
                                    screen.getString(
                                            R.string.stats_lost_audio,
                                            Texts.count(screen, numbers.lostAudio())));
                        });
        return text.toString();
    }
}

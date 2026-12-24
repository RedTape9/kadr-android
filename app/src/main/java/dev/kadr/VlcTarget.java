package dev.kadr;

import org.videolan.libvlc.MediaPlayer;

/** Connects {@link PlaybackPreferences} to LibVLC. */
final class VlcTarget implements PlaybackPreferences.Target {
    private final VlcEngine engine;

    VlcTarget(VlcEngine engine) {
        this.engine = engine;
    }

    public void hardware(boolean enabled) {
        engine.hardware = enabled;
    }

    public void speed(float value) {
        engine.speed = Playback.speed(value);
        engine.player.setRate(engine.speed);
    }

    public void scale(VideoScale value) {
        engine.player.setVideoScale(
                switch (value) {
                    case FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT;
                    case CROP -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN;
                    case STRETCH -> MediaPlayer.ScaleType.SURFACE_FILL;
                    case WIDE -> MediaPlayer.ScaleType.SURFACE_16_9;
                    case CLASSIC -> MediaPlayer.ScaleType.SURFACE_4_3;
                    case CINEMA -> MediaPlayer.ScaleType.SURFACE_235_1;
                    case ORIGINAL -> MediaPlayer.ScaleType.SURFACE_ORIGINAL;
                });
    }

    public boolean audioTrack(String id) {
        return exists(engine.player.getAudioTracks(), id)
                && engine.player.setAudioTrack(Integer.parseInt(id));
    }

    public boolean subtitleTrack(String id) {
        return exists(engine.player.getSpuTracks(), id)
                && engine.player.setSpuTrack(Integer.parseInt(id));
    }

    private static boolean exists(MediaPlayer.TrackDescription[] tracks, String id) {
        if (tracks != null)
            for (var track : tracks) if (Integer.toString(track.id).equals(id)) return true;
        return false;
    }

    public void audioDelay(long millis) {
        engine.player.setAudioDelay(millis * 1000);
    }

    public void subtitleDelay(long millis) {
        engine.player.setSpuDelay(millis * 1000);
    }
}

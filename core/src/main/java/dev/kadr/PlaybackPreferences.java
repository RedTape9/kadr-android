package dev.kadr;

import java.util.function.UnaryOperator;

/**
 * Applies defaults and remembered choices to the player and records new choices. A choice also
 * continues with the next videos of the queue unless they have one of their own.
 */
public final class PlaybackPreferences implements Session.Rules {
    /** What an engine must offer. Tracks and delays are only set while a video is playing. */
    public interface Target {
        /** Takes effect with the next video. */
        void hardware(boolean enabled);

        void speed(float value);

        void scale(VideoScale value);

        /** Returns whether the track exists. */
        boolean audioTrack(String id);

        /** Returns whether the track exists. */
        boolean subtitleTrack(String id);

        void audioDelay(long millis);

        void subtitleDelay(long millis);
    }

    /** Tracks can show up shortly after playback has started. */
    private static final int ATTEMPTS = 20;

    private final Settings settings;
    private final Remembered remembered;
    private final Target target;
    private String current, audio, subtitle;
    private VideoChoices restoring;
    private int attempts;
    private Float speed;
    private VideoScale scale, shown;
    private Boolean hardware;

    public PlaybackPreferences(Settings settings, Remembered remembered, Target target) {
        this.settings = settings;
        this.remembered = remembered;
        this.target = target;
    }

    public boolean resumes() {
        return settings.get(Preferences.RESUME);
    }

    public void opening(String uri) {
        current = uri;
        restoring = settings.get(Preferences.REMEMBER) ? remembered.get(uri) : VideoChoices.NONE;
        audio = restoring.audio();
        subtitle = restoring.subtitle();
        attempts = ATTEMPTS;
        target.hardware(hardware());
        target.speed(first(restoring.speed(), speed, settings.get(Preferences.SPEED)));
        shown = first(restoring.scale(), scale, settings.get(Preferences.SCALE));
        target.scale(shown);
    }

    private static <T> T first(T own, T session, T fallback) {
        return own != null ? own : session != null ? session : fallback;
    }

    /** Call repeatedly while the current video is playing. */
    public void playing() {
        if (restoring != null) {
            if (restoring.audioDelay() != 0) target.audioDelay(restoring.audioDelay());
            if (restoring.subtitleDelay() != 0) target.subtitleDelay(restoring.subtitleDelay());
            restoring = null;
        }
        if (attempts == 0) return;
        attempts--;
        if (audio != null && target.audioTrack(audio)) audio = null;
        if (subtitle != null && target.subtitleTrack(subtitle)) subtitle = null;
    }

    /** Call after the video output was replaced. */
    public void attached() {
        if (shown != null) target.scale(shown);
    }

    public boolean hardware() {
        return hardware != null ? hardware : settings.get(Preferences.HARDWARE);
    }

    /** Lasts until the player is closed. */
    public void chooseHardware(boolean enabled) {
        hardware = enabled;
        target.hardware(enabled);
    }

    public void chooseSpeed(float value) {
        speed = value;
        target.speed(value);
        remember(choices -> choices.withSpeed(value));
    }

    public void chooseScale(VideoScale value) {
        scale = shown = value;
        target.scale(value);
        remember(choices -> choices.withScale(value));
    }

    public void chooseAudioTrack(String id) {
        audio = null;
        target.audioTrack(id);
        remember(choices -> choices.withAudio(id));
    }

    public void chooseSubtitleTrack(String id) {
        subtitle = null;
        target.subtitleTrack(id);
        remember(choices -> choices.withSubtitle(id));
    }

    public void chooseAudioDelay(long millis) {
        target.audioDelay(millis);
        remember(choices -> choices.withAudioDelay(millis));
    }

    public void chooseSubtitleDelay(long millis) {
        target.subtitleDelay(millis);
        remember(choices -> choices.withSubtitleDelay(millis));
    }

    private void remember(UnaryOperator<VideoChoices> change) {
        if (current != null && settings.get(Preferences.REMEMBER))
            remembered.put(current, change.apply(remembered.get(current)));
    }
}

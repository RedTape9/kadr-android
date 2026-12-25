package dev.kadr;

import java.util.function.UnaryOperator;

/**
 * Applies defaults and remembered choices to the player and records new choices. A choice also
 * continues with the next videos of the queue unless they have one of their own.
 */
public final class PlaybackPreferences implements Session.Rules {
    /** What an engine must offer. Tracks and delays are only set while a video is playing. */
    public interface Target {
        void speed(float value);

        void scale(Aspect value);

        /** Returns whether the track exists. */
        boolean audioTrack(int id);

        /** Returns whether the track exists. */
        boolean subtitleTrack(int id);

        boolean audioDelay(long millis);

        boolean subtitleDelay(long millis);
    }

    /** Tracks can show up shortly after playback has started. */
    private static final int ATTEMPTS = 20;

    private final Settings settings;
    private final Remembered remembered;
    private final Target target;
    private final UnaryOperator<String> names;
    private String current;
    private Integer audio, subtitle;
    // Survives a reconnection even if nothing is remembered for good.
    private VideoChoices own = VideoChoices.NONE;
    private VideoChoices restoring;
    private int attempts;
    private long deviceDelay;
    private Float speed;
    private Aspect scale;
    private Decoder decoder;

    public PlaybackPreferences(Settings settings, Remembered remembered, Target target) {
        this(settings, remembered, target, address -> address);
    }

    /**
     * @param names turns an address into the name under which choices are remembered, for
     *     addresses that change or contain a login
     */
    public PlaybackPreferences(
            Settings settings,
            Remembered remembered,
            Target target,
            UnaryOperator<String> names) {
        this.names = names;
        this.settings = settings;
        this.remembered = remembered;
        this.target = target;
    }

    public boolean resumes() {
        return settings.get(Preferences.RESUME);
    }

    public boolean asks() {
        return Resume.of(settings) == Resume.ASK;
    }

    public void opening(String address) {
        String uri = names.apply(address);
        if (!uri.equals(current))
            own = settings.get(Preferences.REMEMBER) ? remembered.get(uri) : VideoChoices.NONE;
        current = uri;
        restoring = own;
        audio = restoring.audio();
        subtitle = restoring.subtitle();
        attempts = ATTEMPTS;
        target.speed(first(restoring.speed(), speed, settings.get(Preferences.SPEED)));
        target.scale(first(restoring.scale(), scale, settings.get(Preferences.SCALE)));
    }

    private static <T> T first(T own, T session, T fallback) {
        return own != null ? own : session != null ? session : fallback;
    }

    /** Call repeatedly while the current video is playing. */
    public void playing() {
        if (restoring != null) {
            if (restoring.audioDelay() + deviceDelay != 0)
                target.audioDelay(restoring.audioDelay() + deviceDelay);
            if (restoring.subtitleDelay() != 0) target.subtitleDelay(restoring.subtitleDelay());
            restoring = null;
        }
        if (attempts == 0) return;
        attempts--;
        if (audio != null && target.audioTrack(audio)) audio = null;
        if (subtitle != null && target.subtitleTrack(subtitle)) subtitle = null;
    }

    public boolean hardware() {
        return decoder() != Decoder.SOFTWARE;
    }

    public Decoder decoder() {
        return decoder != null ? decoder : Decoder.of(settings);
    }

    /** Takes effect with the next video and lasts until the player is closed. */
    public void chooseHardware(boolean enabled) {
        chooseDecoder(enabled ? Decoder.AUTO : Decoder.SOFTWARE);
    }

    /** The same with a say in what happens if the hardware fails. */
    public void chooseDecoder(Decoder value) {
        decoder = value;
    }

    public void chooseSpeed(float value) {
        speed = value;
        target.speed(value);
        remember(choices -> choices.withSpeed(value));
    }

    public void chooseScale(Aspect value) {
        scale = value;
        target.scale(value);
        remember(choices -> choices.withScale(value));
    }

    /** Whether a track was picked for the current video. */
    public boolean chosen(Track.Kind kind) {
        return (kind == Track.Kind.AUDIO ? own.audio() : own.subtitle()) != null;
    }

    public void chooseAudioTrack(int id) {
        audio = null;
        target.audioTrack(id);
        remember(choices -> choices.withAudio(id));
    }

    public void chooseSubtitleTrack(int id) {
        subtitle = null;
        target.subtitleTrack(id);
        remember(choices -> choices.withSubtitle(id));
    }

    /** Returns whether the delay could be set. */
    public boolean chooseAudioDelay(long millis) {
        if (!target.audioDelay(millis + deviceDelay)) return false;
        remember(choices -> choices.withAudioDelay(millis));
        return true;
    }

    /** What was chosen for the current video, without the delay of the device. */
    public long audioDelay() {
        return own.audioDelay();
    }

    /** Comes on top of what is chosen per video. */
    public void deviceDelay(long millis) {
        if (deviceDelay == millis) return;
        deviceDelay = millis;
        target.audioDelay(own.audioDelay() + millis);
    }

    /** Returns whether the delay could be set. */
    public boolean chooseSubtitleDelay(long millis) {
        if (!target.subtitleDelay(millis)) return false;
        remember(choices -> choices.withSubtitleDelay(millis));
        return true;
    }

    private void remember(UnaryOperator<VideoChoices> change) {
        own = change.apply(own);
        if (current != null
                && settings.get(Preferences.REMEMBER)
                && !settings.get(HistoryPreferences.INCOGNITO))
            remembered.put(current, change.apply(remembered.get(current)));
    }
}

package dev.kadr;

/**
 * What was picked for one video. Null means nothing was picked, so the general default applies.
 *
 * @param audio engine-specific identifier of the audio track
 * @param subtitle engine-specific identifier of the subtitle track
 * @param audioDelay in milliseconds
 * @param subtitleDelay in milliseconds
 */
public record VideoChoices(
        String audio,
        String subtitle,
        long audioDelay,
        long subtitleDelay,
        VideoScale scale,
        Float speed) {
    public static final VideoChoices NONE = new VideoChoices(null, null, 0, 0, null, null);

    VideoChoices withAudio(String id) {
        return new VideoChoices(id, subtitle, audioDelay, subtitleDelay, scale, speed);
    }

    VideoChoices withSubtitle(String id) {
        return new VideoChoices(audio, id, audioDelay, subtitleDelay, scale, speed);
    }

    VideoChoices withAudioDelay(long millis) {
        return new VideoChoices(audio, subtitle, millis, subtitleDelay, scale, speed);
    }

    VideoChoices withSubtitleDelay(long millis) {
        return new VideoChoices(audio, subtitle, audioDelay, millis, scale, speed);
    }

    VideoChoices withScale(VideoScale value) {
        return new VideoChoices(audio, subtitle, audioDelay, subtitleDelay, value, speed);
    }

    VideoChoices withSpeed(float value) {
        return new VideoChoices(audio, subtitle, audioDelay, subtitleDelay, scale, value);
    }
}

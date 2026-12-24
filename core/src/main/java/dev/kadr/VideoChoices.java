package dev.kadr;

/**
 * What was picked for one video. Null means nothing was picked, so the general default applies.
 *
 * @param audio id of the audio track, may be {@link Track#NONE}
 * @param subtitle id of the subtitle track, may be {@link Track#NONE}
 * @param audioDelay in milliseconds
 * @param subtitleDelay in milliseconds
 */
public record VideoChoices(
        Integer audio,
        Integer subtitle,
        long audioDelay,
        long subtitleDelay,
        Aspect scale,
        Float speed) {
    public static final VideoChoices NONE = new VideoChoices(null, null, 0, 0, null, null);

    VideoChoices withAudio(int id) {
        return new VideoChoices(id, subtitle, audioDelay, subtitleDelay, scale, speed);
    }

    VideoChoices withSubtitle(int id) {
        return new VideoChoices(audio, id, audioDelay, subtitleDelay, scale, speed);
    }

    VideoChoices withAudioDelay(long millis) {
        return new VideoChoices(audio, subtitle, millis, subtitleDelay, scale, speed);
    }

    VideoChoices withSubtitleDelay(long millis) {
        return new VideoChoices(audio, subtitle, audioDelay, millis, scale, speed);
    }

    VideoChoices withScale(Aspect value) {
        return new VideoChoices(audio, subtitle, audioDelay, subtitleDelay, value, speed);
    }

    VideoChoices withSpeed(float value) {
        return new VideoChoices(audio, subtitle, audioDelay, subtitleDelay, scale, value);
    }
}

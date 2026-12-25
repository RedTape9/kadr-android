package dev.kadr;

import android.annotation.TargetApi;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.DynamicsProcessing.*;

/** Compressor, limiter and gain per channel on one audio session. */
@TargetApi(28)
final class DynamicsEffect {
    /** Above LibVLC's own effect, which then amplifies by itself. */
    private static final int PRIORITY = 1;

    private static final float DIALOGUE_FROM = 250, DIALOGUE_TO = 4000, HIGHEST = 20_000;
    private final DynamicsProcessing effect;

    DynamicsEffect(int session, boolean night) {
        effect = new DynamicsProcessing(PRIORITY, session, night ? night() : plain());
        effect.setEnabled(true);
    }

    /** Gains in decibels. */
    void balance(float left, float right) {
        effect.setInputGainbyChannel(0, left);
        if (effect.getChannelCount() > 1) effect.setInputGainbyChannel(1, right);
    }

    void release() {
        effect.release();
    }

    private static Config plain() {
        return new Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2, false, 0, false, 0, false, 0, false)
                .build();
    }

    /** Compresses the whole range, but lifts the voices most; the limiter prevents clipping. */
    private static Config night() {
        Mbc bands = new Mbc(true, true, 3);
        bands.setBand(0, band(DIALOGUE_FROM, -32, 5, 5));
        bands.setBand(1, band(DIALOGUE_TO, -38, 3, 13));
        bands.setBand(2, band(HIGHEST, -32, 4, 6));
        return new Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2, false, 0, true, 3, false, 0, true)
                .setMbcAllChannelsTo(bands)
                .setLimiterAllChannelsTo(new Limiter(true, true, 0, 1, 80, 10, -6, 0))
                .build();
    }

    private static MbcBand band(float upTo, float threshold, float ratio, float gain) {
        return new MbcBand(true, upTo, 10, 150, ratio, threshold, 6, -90, 1, 0, gain);
    }
}

package dev.kadr;

/** Counters since the current media was opened; bitrates in bits per second. */
public record Statistics(
        long inputBitrate,
        long demuxBitrate,
        int decodedVideo,
        int decodedAudio,
        int displayedPictures,
        int lostPictures,
        int lostAudio,
        int corrupted,
        int discontinuities) {}

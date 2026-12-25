package dev.kadr;

import android.content.Context;

/** Explains interrupted playback in the app's language. */
final class PlaybackStatus {
    private PlaybackStatus() {}

    /** Empty while everything is fine. */
    static String text(Context context, Session session) {
        if (session == null) return "";
        if (session.failure() != null) return context.getString(failure(session.failure()));
        if (!session.reconnecting()) return "";
        Reconnect reconnect = session.reconnect();
        return context.getString(
                R.string.reconnecting, reconnect.attempt(), reconnect.attempts());
    }

    private static int failure(Failure failure) {
        return switch (failure) {
            case NETWORK -> R.string.failure_network;
            case DENIED -> R.string.failure_denied;
            case NOT_FOUND -> R.string.failure_not_found;
            case FORMAT -> R.string.failure_format;
            case PROTOCOL -> R.string.failure_protocol;
            case AUDIO_BUSY -> R.string.failure_audio_busy;
            case REMOTE_FORMAT -> R.string.failure_remote_format;
            case REMOTE_LOST -> R.string.failure_remote_lost;
        };
    }
}

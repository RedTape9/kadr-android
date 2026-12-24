package dev.kadr;

import android.content.Context;
import android.text.format.Formatter;

import dev.kadr.sources.*;

import java.util.StringJoiner;

/** Names and explanations for servers in the app's language. */
final class NetworkTexts {
    private NetworkTexts() {}

    static int kind(ServerKind kind) {
        return switch (kind) {
            case SMB -> R.string.network_smb;
            case SFTP -> R.string.network_sftp;
            case FTP -> R.string.network_ftp;
            case FTPS -> R.string.network_ftps;
            case WEBDAV -> R.string.network_webdav;
            case NFS -> R.string.network_nfs;
            case DLNA -> R.string.network_dlna;
            case JELLYFIN -> R.string.network_jellyfin;
            case EMBY -> R.string.network_emby;
            case PLEX -> R.string.network_plex;
        };
    }

    static int example(ServerKind kind) {
        return switch (kind) {
            case WEBDAV -> R.string.network_example_web;
            case DLNA -> R.string.network_example_dlna;
            case JELLYFIN, EMBY -> R.string.network_example_media;
            default -> R.string.network_example;
        };
    }

    static int failure(SourceException failure) {
        return switch (failure.reason()) {
            case CANCELLED -> R.string.network_error_cancelled;
            case INVALID_ADDRESS -> R.string.network_error_address;
            case UNREACHABLE -> R.string.network_error_unreachable;
            case TIMEOUT -> R.string.network_error_timeout;
            case UNTRUSTED -> R.string.network_error_untrusted;
            case UNAUTHORIZED -> R.string.network_error_login;
            case NOT_FOUND -> R.string.network_error_not_found;
            case SERVER_ERROR -> R.string.network_error_server;
            case WRONG_FORMAT -> R.string.network_error_format;
            case TOO_LARGE -> R.string.network_error_large;
            case UNSUPPORTED -> R.string.network_error_unsupported;
            case PROTECTED -> R.string.network_error_protected;
            case NO_SPACE -> R.string.network_error_space;
            case STORAGE -> R.string.network_error_storage;
        };
    }

    /** What is known about a video, or empty. */
    static String details(Context context, Entry entry) {
        StringJoiner result = new StringJoiner(" · ");
        if (entry.duration() > 0) result.add(Playback.time(entry.duration()));
        if (entry.size() > 0) result.add(size(context, entry.size()));
        if (entry.progress() != null && entry.progress().finished())
            result.add(context.getString(R.string.network_watched));
        return result.toString();
    }

    static String size(Context context, long bytes) {
        return Formatter.formatShortFileSize(context, bytes);
    }
}

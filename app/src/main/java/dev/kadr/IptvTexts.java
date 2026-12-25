package dev.kadr;

import android.content.Context;
import android.net.Uri;
import android.text.format.Formatter;

import dev.kadr.iptv.Account;
import dev.kadr.iptv.IptvException;
import dev.kadr.iptv.Programme;

import java.util.*;

/** Explains sources in the app's language, without ever revealing an address or login. */
final class IptvTexts {
    private IptvTexts() {}

    static String failure(Context context, IptvException failure) {
        return failure.status() > 0 && failure.reason() == IptvException.Reason.SERVER_ERROR
                ? context.getString(R.string.iptv_error_status, failure.status())
                : reason(context, failure.reason());
    }

    static String reason(Context context, IptvException.Reason reason) {
        return context.getString(
                switch (reason) {
                    case CANCELLED -> R.string.iptv_error_cancelled;
                    case INVALID_ADDRESS -> R.string.iptv_error_address;
                    case UNREACHABLE -> R.string.iptv_error_unreachable;
                    case TIMEOUT -> R.string.iptv_error_timeout;
                    case SERVER_ERROR -> R.string.iptv_error_server;
                    case UNAUTHORIZED -> R.string.iptv_error_login;
                    case EXPIRED -> R.string.iptv_error_expired;
                    case BLOCKED -> R.string.iptv_error_blocked;
                    case TOO_LARGE -> R.string.iptv_error_size;
                    case WRONG_FORMAT -> R.string.iptv_error_format;
                    case SINGLE_STREAM -> R.string.iptv_error_stream;
                    case EMPTY -> R.string.iptv_error_empty;
                    case DAMAGED -> R.string.iptv_error_damaged;
                    case PROTECTED -> R.string.record_error_protected;
                    case SEPARATE_SOUND -> R.string.record_error_sound;
                    case STORAGE -> R.string.iptv_error_storage;
                });
    }

    static String type(Context context, IptvType type) {
        return context.getString(
                switch (type) {
                    case M3U_ADDRESS -> R.string.iptv_type_address;
                    case M3U_FILE -> R.string.iptv_type_file;
                    case M3U_TEXT -> R.string.iptv_type_text;
                    case XTREAM -> R.string.iptv_type_xtream;
                    case PORTAL -> R.string.source_portal_type;
                    case ENIGMA2 -> R.string.source_enigma2;
                    case TVHEADEND -> R.string.source_tvheadend;
                    case HDHOMERUN -> R.string.source_hdhomerun;
                    case FRITZBOX -> R.string.source_fritzbox;
                });
    }

    /** What is worth knowing at a glance. */
    static String status(Context context, IptvSourceInfo source) {
        List<String> lines = new ArrayList<>();
        String type = type(context, source.type());
        lines.add(
                source.enabled() ? type : type + "  ·  " + context.getString(R.string.iptv_off));
        if (source.updated() > 0)
            lines.add(context.getString(R.string.iptv_updated, Texts.dateAndTime(context, source.updated())));
        if (source.failure() != null)
            lines.add(
                    context.getString(
                            R.string.iptv_update_failed, reason(context, source.failure())));
        if (source.account() != null) lines.add(account(context, source.account()));
        return String.join("\n", lines);
    }

    static String account(Context context, Account account) {
        List<String> parts = new ArrayList<>();
        String status =
                switch (account.status().toLowerCase(Locale.ROOT)) {
                    case "active" -> context.getString(R.string.iptv_account_active);
                    case "trial" -> context.getString(R.string.iptv_account_trial);
                    case "expired" -> context.getString(R.string.iptv_account_expired);
                    case "banned", "disabled", "blocked" ->
                            context.getString(R.string.iptv_account_blocked);
                    default -> account.status();
                };
        if (!status.isEmpty()) parts.add(status);
        parts.add(
                account.expires() == 0
                        ? context.getString(R.string.iptv_unlimited)
                        : context.getString(
                                R.string.iptv_expires,
                                Texts.date(context, account.expires())));
        if (account.connections() > 0)
            parts.add(
                    context.getResources()
                            .getQuantityString(
                                    R.plurals.iptv_connections,
                                    account.connections(),
                                    account.connections()));
        return String.join("  ·  ", parts);
    }

    static String progress(Context context, Iptv.Progress progress) {
        if (progress.bytes() == 0) return context.getString(R.string.iptv_updating);
        return context.getString(
                R.string.iptv_loading, Formatter.formatShortFileSize(context, progress.bytes()));
    }

    static String result(Context context, IptvResult result) {
        List<String> parts = new ArrayList<>();
        count(context, parts, R.plurals.iptv_channels, result.channels());
        count(context, parts, R.plurals.iptv_movies, result.movies());
        count(context, parts, R.plurals.iptv_series, result.series());
        String text = String.join(", ", parts);
        return result.skipped() == 0
                ? text
                : text
                        + "\n"
                        + context.getResources()
                                .getQuantityString(
                                        R.plurals.iptv_skipped, result.skipped(), result.skipped());
    }

    private static void count(Context context, List<String> to, int text, int count) {
        if (count > 0) to.add(context.getResources().getQuantityString(text, count, count));
    }

    /** Only tells which server it is. */
    static String masked(String address) {
        Uri uri = Uri.parse(address);
        if (uri.getHost() == null) return "•••";
        return uri.getScheme() + "://" + uri.getHost() + "/•••";
    }

    static boolean unencrypted(String address) {
        return address.trim().toLowerCase(Locale.ROOT).startsWith("http://");
    }

    /**
     * @param milliseconds 0 leaves the choice to the engine
     */
    static String buffer(Context context, int milliseconds) {
        return milliseconds == 0
                ? context.getString(R.string.iptv_buffer_auto)
                : Texts.fromMilliseconds(context, milliseconds);
    }

    /**
     * @param lines of the picture, or 0 for any
     */
    static String limit(Context context, int lines) {
        return lines == 0
                ? context.getString(R.string.iptv_quality_best)
                : context.getString(R.string.iptv_quality_limit, lines);
    }

    /** Picture and sound of what is playing, as far as known. */
    static String technology(Context context, MediaEngine engine) {
        List<String> parts = new ArrayList<>();
        for (Track track : engine.info().tracks()) {
            if (track.id() != engine.selected(track.kind())) continue;
            if (track.kind() == Track.Kind.VIDEO && track.height() > 0)
                parts.add(track.width() + "×" + track.height());
            if (track.kind() == Track.Kind.VIDEO && track.frameRate() > 0)
                parts.add(
                        context.getString(
                                R.string.iptv_frame_rate, Texts.number(context, track.frameRate())));
            if (track.kind() == Track.Kind.SUBTITLE) continue;
            if (!track.codec().isEmpty()) parts.add(track.codec());
            if (track.channels() > 0)
                parts.add(
                        context.getResources()
                                .getQuantityString(
                                        R.plurals.iptv_sound_channels,
                                        track.channels(),
                                        track.channels()));
        }
        return String.join("  ·  ", parts);
    }

    /** Time and title. */
    static String line(Context context, Programme programme) {
        return Texts.clock(context, programme.start()) + "  " + programme.title();
    }

    /** Everything the guide tells. */
    static String programme(Context context, Programme programme) {
        List<String> lines = new ArrayList<>();
        lines.add(
                Texts.date(context, programme.start())
                        + ", "
                        + Texts.clock(context, programme.start())
                        + "–"
                        + Texts.clock(context, programme.stop()));
        for (String text :
                List.of(
                        programme.title(),
                        programme.subtitle(),
                        programme.episode(),
                        programme.category(),
                        programme.description())) if (!text.isEmpty()) lines.add(text);
        return String.join("\n", lines);
    }
}

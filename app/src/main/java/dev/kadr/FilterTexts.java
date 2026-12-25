package dev.kadr;

import android.content.Context;

import java.util.StringJoiner;

/** What views and filters of the library are called. */
final class FilterTexts {
    private FilterTexts() {}

    static String view(Context context, LibraryPreferences.View view) {
        return context.getString(
                switch (view) {
                    case LIST -> R.string.view_list;
                    case GRID -> R.string.view_grid;
                    case FOLDERS -> R.string.view_folders;
                    case POSTERS -> R.string.view_posters;
                });
    }

    static String progress(Context context, Filter.Progress progress) {
        return context.getString(
                switch (progress) {
                    case ANY -> R.string.filter_any;
                    case UNSEEN -> R.string.filter_unseen;
                    case STARTED -> R.string.filter_started;
                    case FINISHED -> R.string.filter_finished;
                });
    }

    static String quality(Context context, Filter.Quality quality) {
        return switch (quality) {
            case ANY -> context.getString(R.string.filter_any);
            case SD -> "SD";
            case HD -> "HD";
            case FULL_HD -> "Full HD";
            case ULTRA_HD -> "4K";
        };
    }

    static String length(Context context, Filter.Length length) {
        return switch (length) {
            case ANY -> context.getString(R.string.filter_any);
            case UNDER_10 -> context.getString(R.string.filter_under, minutes(context, 10));
            case UNDER_30 -> context.getString(R.string.filter_under, minutes(context, 30));
            case FROM_30 -> context.getString(R.string.filter_from, minutes(context, 30));
            case FROM_60 -> context.getString(R.string.filter_from, minutes(context, 60));
        };
    }

    private static String minutes(Context context, int value) {
        return context.getString(R.string.minutes, value);
    }

    /** The parts of a rule that narrow something down. */
    static String summary(Context context, Filter filter) {
        StringJoiner parts = new StringJoiner(" · ");
        if (filter.favorites()) parts.add(context.getString(R.string.favorites));
        if (filter.progress() != Filter.Progress.ANY)
            parts.add(progress(context, filter.progress()));
        if (filter.quality() != Filter.Quality.ANY) parts.add(quality(context, filter.quality()));
        if (filter.length() != Filter.Length.ANY) parts.add(length(context, filter.length()));
        if (!filter.folder().isEmpty()) parts.add(folder(context, filter.folder()));
        return parts.length() == 0 ? context.getString(R.string.all_videos) : parts.toString();
    }

    static String folder(Context context, String uri) {
        MediaFolder folder = ((Kadr) context.getApplicationContext()).files.folder(uri);
        return folder == null ? context.getString(R.string.filter_any) : folder.name();
    }
}

package dev.kadr;

import android.content.Context;
import android.text.BidiFormatter;
import android.text.TextDirectionHeuristics;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Locale;

/** Names and numbers in the language the app is shown in. */
final class Texts {
    private Texts() {}

    static String title(Context context, Video video) {
        if (video == null) return context.getString(R.string.video);
        if (!video.title().trim().isEmpty()) return video.title();
        return context.getString(Library.stream(video.uri()) ? R.string.stream : R.string.video);
    }

    static String speed(Context context, float value) {
        return ltr(context, context.getString(R.string.playback_speed, number(context, value)));
    }

    static String ratio(Context context, double width) {
        return ratio(context, width, 1);
    }

    private static String ratio(Context context, double width, double height) {
        return ltr(context, number(context, width) + "∶" + number(context, height));
    }

    static String scale(Context context, Aspect scale) {
        return switch (scale) {
            case FIT -> context.getString(R.string.scale_fit);
            case CROP -> context.getString(R.string.scale_crop);
            case STRETCH -> context.getString(R.string.scale_stretch);
            case RATIO_16_9 -> ratio(context, 16, 9);
            case RATIO_4_3 -> ratio(context, 4, 3);
            case RATIO_16_10 -> ratio(context, 16, 10);
            case RATIO_5_4 -> ratio(context, 5, 4);
            case RATIO_2_1 -> ratio(context, 2);
            case RATIO_221_1 -> ratio(context, 2.21);
            case RATIO_235_1 -> ratio(context, 2.35);
            case RATIO_239_1 -> ratio(context, 2.39);
            case ORIGINAL -> context.getString(R.string.scale_original);
        };
    }

    static String sort(Context context, Sort sort) {
        return context.getString(
                switch (sort) {
                    case RECENT -> R.string.sort_recent;
                    case TITLE -> R.string.sort_title;
                    case DURATION -> R.string.sort_duration;
                });
    }

    static String shortSeconds(Context context, int value) {
        return context.getString(R.string.seconds_short, number(context, value));
    }

    static String attempts(Context context, int value) {
        return context.getResources().getQuantityString(R.plurals.attempts, value, value);
    }

    static String seconds(Context context, int value) {
        return context.getResources().getQuantityString(R.plurals.seconds, value, value);
    }

    static String percent(Context context, float share) {
        return NumberFormat.getPercentInstance(locale(context)).format(share);
    }

    static String milliseconds(Context context, long value) {
        return context.getString(R.string.milliseconds, signed(context, value));
    }

    static String fromMilliseconds(Context context, long value) {
        return context.getString(R.string.seconds_short, number(context, value / 1000.0));
    }

    static String date(Context context, long time) {
        return DateFormat.getDateInstance(DateFormat.MEDIUM, locale(context)).format(time);
    }

    static String dateAndTime(Context context, long time) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale(context))
                .format(time);
    }

    /** Hours and minutes the way the user has set up the device. */
    static String clock(Context context, long time) {
        return android.text.format.DateFormat.getTimeFormat(context).format(time);
    }

    static String signed(Context context, long value) {
        String sign = value > 0 ? "+" : value < 0 ? "−" : "";
        return ltr(context, sign + number(context, Math.abs(value)));
    }

    /** Keeps signs and symbols on their side of a number in right-to-left text. */
    static String ltr(Context context, String text) {
        return BidiFormatter.getInstance(locale(context))
                .unicodeWrap(text, TextDirectionHeuristics.LTR);
    }

    static String number(Context context, double value) {
        NumberFormat format = NumberFormat.getNumberInstance(locale(context));
        format.setMaximumFractionDigits(2);
        return format.format(value);
    }

    private static Locale locale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }
}

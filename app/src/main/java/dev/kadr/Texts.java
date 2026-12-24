package dev.kadr;

import android.content.Context;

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
        return context.getString(R.string.playback_speed, number(context, value));
    }

    static String ratio(Context context, double width) {
        return number(context, width) + "∶" + number(context, 1);
    }

    static String percent(Context context, float share) {
        return NumberFormat.getPercentInstance(locale(context)).format(share);
    }

    static String milliseconds(Context context, long value) {
        return context.getString(R.string.milliseconds, signed(context, value));
    }

    /** Milliseconds as seconds. */
    static String seconds(Context context, long value) {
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
        return sign + number(context, Math.abs(value));
    }

    private static String number(Context context, double value) {
        NumberFormat format = NumberFormat.getNumberInstance(locale(context));
        format.setMaximumFractionDigits(2);
        return format.format(value);
    }

    private static Locale locale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }
}

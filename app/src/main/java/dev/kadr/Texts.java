package dev.kadr;

import android.content.Context;
import android.text.BidiFormatter;
import android.text.TextDirectionHeuristics;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.StringJoiner;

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
            case RATIO_2_1 -> ratio(context, 18, 9);
            case RATIO_1_1 -> ratio(context, 1);
            case RATIO_21_9 -> ratio(context, 21, 9);
            case CUSTOM -> context.getString(R.string.scale_custom);
            case RATIO_221_1 -> ratio(context, 2.21);
            case RATIO_235_1 -> ratio(context, 2.35);
            case RATIO_239_1 -> ratio(context, 2.39);
            case ORIGINAL -> context.getString(R.string.scale_original);
        };
    }

    static String resume(Context context, Resume resume) {
        return context.getString(
                switch (resume) {
                    case CONTINUE -> R.string.resume_continue;
                    case ASK -> R.string.resume_ask;
                    case START -> R.string.resume_start;
                });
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

    static String degrees(Context context, long value) {
        return ltr(context, context.getString(R.string.degrees, signed(context, value)));
    }

    static String deinterlace(Context context, MediaOptions.Deinterlace value) {
        return switch (value) {
            case AUTO, ON -> context.getString(R.string.deinterlace_auto);
            case OFF -> context.getString(R.string.setting_off);
            // The names of the methods are the same everywhere.
            case BLEND -> "Blend";
            case LINEAR -> "Linear";
            case BOB -> "Bob";
            case YADIF -> "Yadif";
            case YADIF2X -> "Yadif 2×";
        };
    }

    static String decoder(Context context, Decoder decoder) {
        return context.getString(
                switch (decoder) {
                    case AUTO -> R.string.decoder_option_auto;
                    case HARDWARE -> R.string.decoder_option_hardware;
                    case SOFTWARE -> R.string.decoder_option_software;
                });
    }

    static String count(Context context, long value) {
        return NumberFormat.getIntegerInstance(locale(context)).format(value);
    }

    static String frameRate(Context context, float value) {
        return context.getString(R.string.frames_per_second, number(context, value));
    }

    static String bitrate(Context context, long bits) {
        return bits >= 1_000_000
                ? context.getString(
                        R.string.megabits, number(context, Math.round(bits / 100_000f) / 10.0))
                : context.getString(R.string.kilobits, count(context, Math.round(bits / 1000f)));
    }

    static String decibels(Context context, float value) {
        String sign = value > 0 ? "+" : value < 0 ? "−" : "";
        return context.getString(
                R.string.decibels, ltr(context, sign + number(context, Math.abs(value))));
    }

    static String frequency(Context context, float hertz) {
        return hertz < 1000
                ? context.getString(R.string.hertz, number(context, Math.round(hertz)))
                : context.getString(R.string.kilohertz, number(context, hertz / 1000));
    }

    static String balance(Context context, int value) {
        if (value == 0) return context.getString(R.string.balance_center);
        return context.getString(
                value < 0 ? R.string.balance_left : R.string.balance_right,
                percent(context, Math.abs(value) / 100f));
    }

    static String chapter(Context context, Chapter chapter, int index) {
        return chapter.name().isEmpty()
                ? context.getString(R.string.chapter_number, index + 1)
                : chapter.name();
    }

    /** Language, name, format and channels of a track, as far as they are known. */
    static String track(Context context, Track track, int number) {
        StringJoiner parts = new StringJoiner(" · ");
        String tag = Languages.tag(track.language()), title = Languages.title(track.name());
        if (!tag.isEmpty()) {
            String language = Locale.forLanguageTag(tag).getDisplayName(locale(context));
            parts.add(language.isEmpty() ? tag : language);
        }
        if (!title.isEmpty()) parts.add(title);
        if (parts.length() == 0) parts.add(context.getString(R.string.track_number, number));
        if (track.kind() == Track.Kind.AUDIO) {
            String codec = Codecs.name(track.codec()), channels = Codecs.channels(track.channels());
            if (!codec.isEmpty()) parts.add(codec);
            if (!channels.isEmpty()) parts.add(ltr(context, channels));
        }
        return parts.toString();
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

    static Locale locale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }
}

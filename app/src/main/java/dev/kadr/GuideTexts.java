package dev.kadr;

import android.content.Context;
import android.icu.text.SimpleDateFormat;
import android.text.format.DateFormat;

import dev.kadr.iptv.Programme;
import dev.kadr.iptv.Timeline;

import java.time.ZoneId;
import java.util.*;

/** Times and programmes the way a printed guide shows them. */
final class GuideTexts {
    private static final long MINUTE = 60_000;

    private GuideTexts() {}

    /** Short name of a day, such as "Today" or "Thu 24". */
    static String day(Context context, long time, long now) {
        String near = near(context, time, now);
        return near == null ? date(context, time, "EEEd") : near;
    }

    /** The same with room for more. */
    static String longDay(Context context, long time, long now) {
        String near = near(context, time, now);
        String date = date(context, time, "EEEdMMM");
        return near == null ? date : near + "  ·  " + date;
    }

    private static String near(Context context, long time, long now) {
        int[] names = {R.string.guide_yesterday, R.string.guide_today, R.string.guide_tomorrow};
        ZoneId zone = ZoneId.systemDefault();
        for (int i = -1; i <= 1; i++)
            if (time >= Timeline.day(now, i, zone) && time < Timeline.day(now, i + 1, zone))
                return context.getString(names[i + 1]);
        return null;
    }

    private static String date(Context context, long time, String parts) {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        return new SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, parts), locale)
                .format(new Date(time));
    }

    static String period(Context context, Programme programme) {
        return Texts.clock(context, programme.start())
                + "–"
                + Texts.clock(context, programme.stop());
    }

    static String length(Context context, long milliseconds) {
        return minutes(context, (int) (milliseconds / MINUTE));
    }

    static String minutes(Context context, int minutes) {
        return context.getResources().getQuantityString(R.plurals.guide_minutes, minutes, minutes);
    }

    /** When it is on and what kind of programme it is, one line each. */
    static String facts(Context context, Programme programme) {
        List<String> lines = new ArrayList<>();
        lines.add(
                longDay(context, programme.start(), System.currentTimeMillis())
                        + "  ·  "
                        + period(context, programme)
                        + "  ·  "
                        + length(context, programme.stop() - programme.start()));
        List<String> kind = new ArrayList<>();
        for (String part : List.of(programme.episode(), programme.category()))
            if (!part.isEmpty()) kind.add(part);
        if (!programme.rating().isEmpty()) kind.add(rating(context, programme.rating()));
        if (!kind.isEmpty()) lines.add(String.join("  ·  ", kind));
        return String.join("\n", lines);
    }

    private static String rating(Context context, String rating) {
        String age = rating.replaceFirst("^(?i)fsk[ -]?", "").replaceFirst("\\+$", "");
        return age.matches("\\d{1,2}")
                ? context.getString(R.string.guide_age, age)
                : context.getString(R.string.guide_rating, rating);
    }
}

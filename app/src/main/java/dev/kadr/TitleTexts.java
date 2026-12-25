package dev.kadr;

import android.content.Context;

import java.util.*;

/** What films, series and episodes are called on the screen. */
final class TitleTexts {
    private TitleTexts() {}

    static String name(Context context, Titles.Title title) {
        return title.name().isEmpty()
                ? Texts.title(context, title.parts().get(0).video())
                : title.name();
    }

    /** The year of a film, the number of episodes of a series. */
    static String note(Context context, Titles.Title title) {
        int count = title.parts().size();
        if (title.series())
            return context.getResources().getQuantityString(R.plurals.episodes, count, count);
        return title.year() > 0 ? year(title.year()) : length(title.parts().get(0).video());
    }

    static String year(int year) {
        return String.format(Locale.ROOT, "%d", year);
    }

    private static String length(Video video) {
        return video.duration() > 0 ? Playback.time(video.duration()) : "";
    }

    static String nameAndYear(MediaWork work) {
        return work.year() > 0 ? work.title() + " (" + year(work.year()) + ")" : work.title();
    }

    static String season(Context context, int season) {
        return season == 0
                ? context.getString(R.string.season_specials)
                : context.getString(R.string.season, season);
    }

    static String episode(Context context, Titles.Part part) {
        String number =
                part.name().last() > part.name().episode() && part.number() == part.name().episode()
                        ? part.number() + "–" + part.name().last()
                        : "" + part.number();
        return part.episode().title().isEmpty()
                ? context.getString(R.string.episode, number)
                : number + ". " + part.episode().title();
    }

    /** Year, genres and rating in one line. */
    static String facts(Context context, Titles.Title title) {
        StringJoiner facts = new StringJoiner("  ·  ");
        if (title.year() > 0) facts.add(year(title.year()));
        MediaWork work = title.work();
        if (work == null) return facts.toString();
        if (!work.genres().isEmpty()) facts.add(String.join(", ", work.genres()));
        if (work.rating() > 0)
            facts.add("★ " + Texts.number(context, Math.round(work.rating() * 10) / 10.0));
        return facts.toString();
    }

    static String problem(Context context, ServiceException.Reason reason) {
        return context.getString(
                switch (reason) {
                    case KEY -> R.string.online_key_wrong;
                    case LOGIN -> R.string.online_login_needed;
                    case LIMIT -> R.string.online_limit;
                    case NOT_FOUND -> R.string.online_nothing;
                    case SERVER -> R.string.online_unreachable;
                });
    }
}

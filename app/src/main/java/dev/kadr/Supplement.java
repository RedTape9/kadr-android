package dev.kadr;

import dev.kadr.iptv.Details;

/**
 * Completes what a provider tells about a film or series with the entry of the catalogue, if the
 * user asks for it. What the provider says always comes first.
 */
final class Supplement {
    private final Metadata metadata;
    private final Title title;
    private final String id;

    Supplement(Metadata metadata, Title title) {
        this.metadata = metadata;
        this.title = title;
        id = id(title.entry());
    }

    /** Stays the same after an update and contains no address. */
    static String id(IptvEntry entry) {
        return new LiveRequest(null, 0, entry).name();
    }

    /** Null if nothing was found or asked for. */
    MediaWork work() {
        return metadata.work(id);
    }

    /** Whether asking could help. */
    boolean useful() {
        Details known = title.details();
        return metadata.online()
                && !metadata.asked(id)
                && (known.plot().isEmpty()
                        || known.cast().isEmpty()
                        || known.genre().isEmpty()
                        || known.trailer().isEmpty()
                        || known.poster().isEmpty()
                        || unrated(known.rating())
                        || known.year() == 0);
    }

    /** Whether the catalogue does not know the title. */
    boolean unknown() {
        return metadata.asked(id) && work() == null;
    }

    void ask() {
        metadata.request(id, name());
    }

    /** Asks again if the app speaks another language by now. */
    void renew() {
        if (work() != null) ask();
    }

    void remove() {
        metadata.forget(id);
    }

    private MediaName name() {
        MediaName read = MediaName.parse(title.entry().name());
        boolean series = title.entry().kind() == IptvKind.SERIES;
        // Some titles look like the name of a camera file, such as 1917.
        String text = read.title().isEmpty() ? title.entry().name() : read.title();
        return new MediaName(
                series ? MediaName.Kind.SERIES : MediaName.Kind.MOVIE,
                text,
                read.year() > 0 ? read.year() : title.details().year(),
                series ? 0 : -1,
                0,
                0,
                "");
    }

    /** Providers write 0 if nobody has rated it. */
    static boolean unrated(String rating) {
        return rating.matches("0?([.,]0+)?");
    }

    /** What the provider says, with the gaps filled. */
    Details details() {
        Details own = title.details();
        MediaWork work = work();
        if (work == null) return own;
        String trailer = work.trailer().startsWith("https://www.youtube.com/") ? work.trailer() : "";
        String rating = work.rating() > 0 ? "" + Math.round(work.rating() * 10) / 10.0 : "";
        return new Details(
                first(own.plot(), work.plot()),
                first(own.cast(), String.join(", ", work.cast())),
                own.director(),
                first(own.genre(), String.join(", ", work.genres())),
                own.country(),
                unrated(own.rating()) ? rating : own.rating(),
                own.year() > 0 ? own.year() : work.year(),
                own.duration(),
                first(own.trailer(), trailer),
                first(own.poster(), work.poster()),
                own.backdrop());
    }

    private static String first(String preferred, String other) {
        return preferred.isEmpty() ? other : preferred;
    }
}

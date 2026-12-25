package dev.kadr;

import dev.kadr.iptv.*;
import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Finds what a stored download comes from. References contain neither logins nor addresses, which
 * change; a new kind of source only needs another form here.
 */
class Origins {
    private static final Pattern MOVIE = Pattern.compile("iptv://movie/(\\d{1,18})/(.+)", Pattern.DOTALL);
    private final Network network;
    private final Iptv iptv;
    private final Web web = new Web();

    Origins(Network network, Iptv iptv) {
        this.network = network;
        this.iptv = iptv;
    }

    static String movie(IptvEntry entry) {
        return "iptv://movie/" + entry.source() + "/" + entry.key();
    }

    /** The movie a reference stands for, or null. */
    static IptvEntry.Name movie(String reference) {
        var parts = MOVIE.matcher(reference);
        return parts.matches()
                ? new IptvEntry.Name(Long.parseLong(parts.group(1)), parts.group(2))
                : null;
    }

    /** Blocks. The result always has a content that may be copied. */
    Location locate(String reference, Task task) throws SourceException {
        SourceAddress video = SourceAddress.parse(reference);
        Location found =
                video == null
                        ? movie(reference, task)
                        : network.source(video.server()).locate(video.id(), task);
        if (found.content() == null) throw new SourceException(Reason.UNSUPPORTED);
        if (!found.downloadable()) throw new SourceException(Reason.PROTECTED);
        return found;
    }

    private Location movie(String reference, Task task) throws SourceException {
        IptvEntry.Name name = movie(reference);
        if (name == null) throw new SourceException(Reason.NOT_FOUND);
        IptvPlayable movie;
        try {
            movie = iptv.movie(name.source(), name.key());
        } catch (Exception failure) {
            throw SourceException.of(failure, task);
        }
        if (movie == null) throw new SourceException(Reason.NOT_FOUND);
        String address = movie.stream().address();
        return Location.file(web, address, movie.stream().headers());
    }
}

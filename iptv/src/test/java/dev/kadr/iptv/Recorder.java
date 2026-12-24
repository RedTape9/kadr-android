package dev.kadr.iptv;

import java.util.*;

/** Remembers everything it receives. */
final class Recorder implements CatalogSink {
    final List<Group> groups = new ArrayList<>();
    final List<Channel> channels = new ArrayList<>();
    final List<Movie> movies = new ArrayList<>();
    final List<Series> series = new ArrayList<>();
    final Map<String, List<Episode>> episodes = new LinkedHashMap<>();
    final List<String> guides = new ArrayList<>();

    public void group(Group group) {
        groups.add(group);
    }

    public void channel(Channel channel) {
        channels.add(channel);
    }

    public void movie(Movie movie) {
        movies.add(movie);
    }

    public void series(Series entry) {
        series.add(entry);
    }

    public void episode(String key, Episode episode) {
        episodes.computeIfAbsent(key, unused -> new ArrayList<>()).add(episode);
    }

    public void guide(String address) {
        guides.add(address);
    }
}

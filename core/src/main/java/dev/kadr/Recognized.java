package dev.kadr;

import java.util.*;

/**
 * Which film or episode something is. Names are addresses of videos or the stable names of entries
 * of TV sources. Writes every change through to its store. Confined to one thread.
 */
public final class Recognized implements Library.Listener {
    public interface Store {
        void saveWork(MediaWork work, String language);

        /** Replaces the known episodes of one season. */
        void saveEpisodes(MediaWork.Ref series, int season, List<MediaWork.Episode> episodes);

        /** Null removes the entry. */
        void saveLink(String name, Link link);

        void clearLinks(Trust trust);
    }

    /** Who decided. A later decision only replaces one of the same or less weight. */
    public enum Trust {
        FOUND,
        FILE,
        CHOSEN
    }

    /**
     * @param ref null if nothing was found
     * @param key of the {@link MediaName}, so that further episodes follow a choice
     * @param time when it was decided, in milliseconds
     */
    public record Link(
            MediaWork.Ref ref, String key, int season, int episode, Trust trust, long time) {}

    public record Saved(
            Map<MediaWork, String> works,
            Map<MediaWork.Ref, List<MediaWork.Episode>> episodes,
            Map<String, Link> links) {}

    private final Store store;
    private final Map<MediaWork.Ref, MediaWork> works = new HashMap<>();
    private final Map<MediaWork.Ref, String> languages = new HashMap<>();
    private final Map<MediaWork.Ref, Map<Integer, Map<Integer, MediaWork.Episode>>> episodes =
            new HashMap<>();
    private final Map<String, Link> links = new HashMap<>();
    // What has the same name most likely is the same.
    private final Map<String, Link> decided = new HashMap<>();

    public Recognized(Store store) {
        this.store = store;
    }

    public void load(Saved saved) {
        saved.works()
                .forEach(
                        (work, language) -> {
                            works.put(work.ref(), work);
                            languages.put(work.ref(), language);
                        });
        saved.episodes()
                .forEach((ref, list) -> list.forEach(each -> put(ref, each)));
        saved.links()
                .forEach(
                        (name, link) -> {
                            links.put(name, link);
                            decide(link);
                        });
    }

    private void put(MediaWork.Ref series, MediaWork.Episode episode) {
        episodes.computeIfAbsent(series, unused -> new HashMap<>())
                .computeIfAbsent(episode.season(), unused -> new HashMap<>())
                .put(episode.number(), episode);
    }

    private void decide(Link link) {
        if (link.key().isEmpty() || link.ref() == null) return;
        Link present = decided.get(link.key());
        if (present == null || link.trust().compareTo(present.trust()) >= 0)
            decided.put(link.key(), link);
    }

    public Link link(String name) {
        return links.get(name);
    }

    /** What was decided for the same name before, or null. */
    public Link like(String key) {
        return key.isEmpty() ? null : decided.get(key);
    }

    /** Null if it is not known. */
    public MediaWork work(String name) {
        Link link = links.get(name);
        return link == null || link.ref() == null ? null : works.get(link.ref());
    }

    public MediaWork work(MediaWork.Ref ref) {
        return works.get(ref);
    }

    /** The language the texts of a work were asked for in; empty for files. */
    public String language(MediaWork.Ref ref) {
        return languages.getOrDefault(ref, "");
    }

    /** Null if it is not known. */
    public MediaWork.Episode episode(MediaWork.Ref series, int season, int number) {
        return episodes.getOrDefault(series, Map.of())
                .getOrDefault(season, Map.of())
                .get(number);
    }

    public boolean knowsSeason(MediaWork.Ref series, int season) {
        return episodes.getOrDefault(series, Map.of()).containsKey(season);
    }

    public void save(MediaWork work, String language) {
        languages.put(work.ref(), language);
        works.put(work.ref(), work);
        store.saveWork(work, language);
    }

    public void save(MediaWork.Ref series, int season, List<MediaWork.Episode> found) {
        episodes.computeIfAbsent(series, unused -> new HashMap<>()).put(season, new HashMap<>());
        for (MediaWork.Episode episode : found) put(series, episode);
        store.saveEpisodes(series, season, found);
    }

    /** Completes a season piece by piece, as description files do. */
    public void add(MediaWork.Ref series, MediaWork.Episode episode) {
        put(series, episode);
        store.saveEpisodes(
                series,
                episode.season(),
                new ArrayList<>(episodes.get(series).get(episode.season()).values()));
    }

    /** Returns false if somebody more trustworthy has decided already. */
    public boolean link(String name, Link link) {
        Link present = links.get(name);
        if (present != null && present.trust().compareTo(link.trust()) > 0) return false;
        decide(link);
        if (present != null && same(present, link)) return true;
        links.put(name, link);
        store.saveLink(name, link);
        return true;
    }

    private static boolean same(Link a, Link b) {
        return Objects.equals(a.ref(), b.ref())
                && a.ref() != null
                && a.key().equals(b.key())
                && a.season() == b.season()
                && a.episode() == b.episode()
                && a.trust() == b.trust();
    }

    /** Lets it be recognized again from scratch. */
    public void forget(String name) {
        Link link = links.remove(name);
        if (link == null) return;
        decided.remove(link.key(), link);
        store.saveLink(name, null);
    }

    /** Forgets every decision of this kind, for example after the catalogue was changed. */
    public void forgetAll(Trust trust) {
        links.values().removeIf(link -> link.trust() == trust);
        decided.values().removeIf(link -> link.trust() == trust);
        store.clearLinks(trust);
    }

    @Override
    public void added(Collection<String> uris) {}

    @Override
    public void finished(String uri) {}

    @Override
    public void removed(String uri) {
        if (links.remove(uri) != null) store.saveLink(uri, null);
    }
}

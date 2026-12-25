package dev.kadr;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;

/**
 * Finds out which films and episodes the videos are: from description files beside them, then from
 * the catalogue if the user wants that. Used on the main thread, reads in the background.
 *
 * <p>Entries of TV sources can take part too: see {@link #request}.
 */
final class Metadata {
    interface Result {
        /**
         * @param failure null if it worked
         */
        void done(List<MediaWork> found, ServiceException.Reason failure);
    }

    /** What to find for one or more names that mean the same. */
    private record Job(MediaName name, List<Entry> entries) {}

    /**
     * @param side a description file, or null
     * @param series the description of its series, or null
     */
    private record Entry(String id, MediaName name, SideFile side, SideFile series) {}

    private static final long AGAIN = 30L * 24 * 3_600_000, PAUSE = 700;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Kadr app;
    private final Recognized recognized;
    private final Companions companions;
    private final WorkSource source;
    private final Executor worker;
    private final Titles titles;
    private final List<Runnable> listeners = new ArrayList<>();
    private final Map<String, MediaName> names = new HashMap<>();
    private final Map<List<String>, Integer> crowds = new HashMap<>();
    private final Set<Job> jobs = new LinkedHashSet<>();
    private boolean loaded, running, announced;
    private ServiceException.Reason problem;

    /**
     * @param worker runs one task at a time
     */
    Metadata(
            Kadr app,
            Recognized recognized,
            Companions companions,
            WorkSource source,
            Executor worker) {
        this.app = app;
        this.recognized = recognized;
        this.companions = companions;
        this.source = source;
        this.worker = worker;
        titles = new Titles(recognized, this::name);
    }

    void loaded() {
        loaded = true;
        refresh();
    }

    void listen(Runnable listener) {
        listeners.add(listener);
    }

    void unlisten(Runnable listener) {
        listeners.remove(listener);
    }

    /** Several changes in a row lead to one message. */
    private void changed() {
        if (announced) return;
        announced = true;
        main.postDelayed(
                () -> {
                    announced = false;
                    new ArrayList<>(listeners).forEach(Runnable::run);
                },
                PAUSE);
    }

    boolean online() {
        return app.settings.get(OnlinePreferences.TMDB) && app.keys.has(ServiceKeys.TMDB);
    }

    /** Why the catalogue was given up lately, or null. */
    ServiceException.Reason problem() {
        return problem;
    }

    Titles titles() {
        return titles;
    }

    MediaName name(Video video) {
        String path = app.files.get(video.uri()).path();
        return names.computeIfAbsent(
                path + "\n" + video.title(), unused -> MediaName.parse(video.title(), path));
    }

    /** The language of the app as a tag the catalogue understands. */
    private String language() {
        Locale locale = app.getResources().getConfiguration().getLocales().get(0);
        String country = locale.getCountry();
        return locale.getLanguage() + (country.length() == 2 ? "-" + country : "");
    }

    /** Looks for everything that is still unknown. */
    void refresh() {
        if (!loaded) return;
        app.library.whenReady(
                () -> {
                    crowds.clear();
                    List<Video> videos = app.library.list("", false);
                    for (Video video : videos)
                        crowds.merge(place(app.files.get(video.uri())), 1, Integer::sum);
                    Map<String, Job> wanted = new LinkedHashMap<>();
                    for (Video video : videos) want(wanted, entry(video));
                    start(wanted.values());
                });
    }

    /**
     * Looks up something that is not in the library, such as a film of a TV source.
     *
     * @param id stays the same after an update and contains no address
     */
    void request(String id, MediaName name) {
        Map<String, Job> wanted = new LinkedHashMap<>();
        want(wanted, new Entry(id, name, null, null));
        start(wanted.values());
    }

    /** What is known about such an entry, or null. */
    MediaWork work(String id) {
        return recognized.work(id);
    }

    /** Whether anything is being looked up. */
    boolean busy() {
        return running;
    }

    /** Whether the catalogue was asked about such an entry, with or without success. */
    boolean asked(String id) {
        return recognized.link(id) != null;
    }

    /** Drops what was found for such an entry. */
    void forget(String id) {
        recognized.forget(id);
        announceNow();
    }

    private static List<String> place(MediaFile file) {
        return List.of(file.folder(), file.path());
    }

    private boolean alone(MediaFile file) {
        return !file.folder().isEmpty() && crowds.getOrDefault(place(file), 0) <= 1;
    }

    private Entry entry(Video video) {
        MediaFile file = app.files.get(video.uri());
        SideFile side = companions.description(video.title(), file, alone(file));
        SideFile series =
                name(video).kind() == MediaName.Kind.SERIES ? companions.series(file) : null;
        return new Entry(video.uri(), name(video), side, series);
    }

    private void want(Map<String, Job> wanted, Entry entry) {
        Recognized.Link link = recognized.link(entry.id());
        if (link != null && link.trust() == Recognized.Trust.CHOSEN && !outdated(link)) return;
        if (link != null && link.trust() == Recognized.Trust.FILE) return;
        boolean file = entry.side() != null || entry.series() != null;
        String key = entry.name().key();
        if (!file) {
            if (!online() || key.isEmpty()) return;
            boolean lately =
                    link != null && System.currentTimeMillis() - link.time() < AGAIN;
            if (link != null && key.equals(link.key()) && !outdated(link) && (link.ref() != null || lately))
                return;
        }
        wanted.computeIfAbsent(
                        file ? "file " + entry.id() : key,
                        unused -> new Job(entry.name(), new ArrayList<>()))
                .entries()
                .add(entry);
    }

    /** Whether the texts are in a language the app was shown in before. */
    private boolean outdated(Recognized.Link link) {
        return online()
                && link.ref() != null
                && link.ref().origin() == MediaWork.Origin.TMDB
                && !recognized.language(link.ref()).equals(language());
    }

    private void start(Collection<Job> wanted) {
        jobs.addAll(wanted);
        problem = null;
        if (!running) next();
    }

    private void next() {
        running = !jobs.isEmpty();
        if (!running) return;
        Job job = jobs.iterator().next();
        jobs.remove(job);
        Entry first = job.entries().get(0);
        if (first.side() != null || first.series() != null) describe(job, first);
        else if (online()) lookUp(job);
        else next();
    }

    private void describe(Job job, Entry entry) {
        worker.execute(
                () -> {
                    Nfo.Description own = read(entry.side()), series = read(entry.series());
                    main.post(
                            () -> {
                                if (!described(entry, own, series) && online()
                                        && !job.name().key().isEmpty())
                                    jobs.add(
                                            new Job(
                                                    job.name(),
                                                    List.of(
                                                            new Entry(
                                                                    entry.id(),
                                                                    entry.name(),
                                                                    null,
                                                                    null))));
                                next();
                            });
                });
    }

    /** Returns false if the files say nothing useful. */
    private boolean described(Entry entry, Nfo.Description own, Nfo.Description above) {
        MediaWork.Episode episode = own == null ? null : own.episode();
        MediaWork work = own == null ? null : own.work();
        if (work == null && above != null) work = above.work();
        if (work == null || episode != null && work.ref().kind() == MediaWork.Kind.MOVIE)
            return false;
        MediaName name = entry.name();
        int season = episode != null ? episode.season() : Math.max(0, name.season());
        int number = episode != null ? episode.number() : name.episode();
        if (!work.equals(recognized.work(work.ref()))) recognized.save(work, "");
        recognized.link(entry.id(), link(work, "", season, number, Recognized.Trust.FILE));
        if (episode != null
                && !episode.title().isEmpty()
                && !episode.equals(recognized.episode(work.ref(), season, number)))
            recognized.add(work.ref(), episode);
        changed();
        return true;
    }

    private Nfo.Description read(SideFile side) {
        if (side == null) return null;
        try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(side.uri()))) {
            return in == null
                    ? null
                    : Nfo.read(PlaylistReader.text(RemoteText.bytes(in, Nfo.MAX_BYTES)));
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    private static Recognized.Link link(
            MediaWork work, String key, int season, int episode, Recognized.Trust trust) {
        return new Recognized.Link(
                work == null ? null : work.ref(),
                key,
                season,
                episode,
                trust,
                System.currentTimeMillis());
    }

    private void lookUp(Job job) {
        String language = language(), key = job.name().key();
        Recognized.Link known = recognized.like(key);
        MediaWork.Ref ref = known == null ? null : known.ref();
        MediaWork present = ref == null ? null : recognized.work(ref);
        boolean current =
                present != null
                        && (ref.origin() == MediaWork.Origin.FILE
                                || recognized.language(ref).equals(language));
        worker.execute(
                () -> {
                    try {
                        MediaWork work =
                                current
                                        ? present
                                        : ref != null && ref.origin() == MediaWork.Origin.TMDB
                                                ? source.details(ref, language)
                                                : Recognizer.find(source, job.name(), language);
                        Map<Integer, List<MediaWork.Episode>> seasons =
                                seasons(work, job, language, current);
                        main.post(
                                () -> {
                                    found(job, work, current ? null : language, seasons);
                                    next();
                                });
                    } catch (IOException failure) {
                        main.post(() -> failed(failure));
                    }
                });
    }

    private Map<Integer, List<MediaWork.Episode>> seasons(
            MediaWork work, Job job, String language, boolean current) throws IOException {
        Map<Integer, List<MediaWork.Episode>> result = new HashMap<>();
        if (work == null
                || work.ref().kind() != MediaWork.Kind.SERIES
                || work.ref().origin() != MediaWork.Origin.TMDB) return result;
        for (Entry entry : job.entries()) {
            int season = Math.max(0, entry.name().season());
            if (entry.name().episode() == 0 || result.containsKey(season)) continue;
            try {
                result.put(season, source.season(work.ref(), season, language));
            } catch (ServiceException failure) {
                if (failure.reason != ServiceException.Reason.NOT_FOUND) throw failure;
                // Some files count their seasons differently.
                result.put(season, List.of());
            }
        }
        return result;
    }

    private void found(
            Job job,
            MediaWork work,
            String language,
            Map<Integer, List<MediaWork.Episode>> seasons) {
        if (work != null && language != null) recognized.save(work, language);
        seasons.forEach((season, episodes) -> recognized.save(work.ref(), season, episodes));
        for (Entry entry : job.entries()) {
            MediaName name = entry.name();
            recognized.link(
                    entry.id(),
                    link(
                            work,
                            name.key(),
                            Math.max(0, name.season()),
                            name.episode(),
                            Recognized.Trust.FOUND));
        }
        changed();
    }

    /** Nothing gets better by asking for the rest now. */
    private void failed(IOException failure) {
        if (failure instanceof ServiceException known) {
            problem = known.reason;
            if (known.reason == ServiceException.Reason.NOT_FOUND) {
                changed();
                next();
                return;
            }
        }
        jobs.clear();
        running = false;
        changed();
    }

    /** Lets the user look for the right entry. */
    void search(MediaWork.Kind kind, String title, int year, Result result) {
        String language = language();
        worker.execute(
                () -> {
                    List<MediaWork> found = List.of();
                    ServiceException.Reason failure = null;
                    try {
                        found = source.search(kind, title, year, language);
                        if (found.isEmpty() && year > 0)
                            found = source.search(kind, title, 0, language);
                    } catch (ServiceException known) {
                        failure = known.reason;
                    } catch (IOException offline) {
                        failure = ServiceException.Reason.SERVER;
                    }
                    List<MediaWork> works = found;
                    ServiceException.Reason reason = failure;
                    main.post(() -> result.done(works, reason));
                });
    }

    /**
     * Keeps what the user has chosen for all parts of a title, also for further episodes.
     *
     * @param season and episode replace what the name says if there is only one part; negative
     *     to leave that alone
     */
    void choose(Titles.Title title, MediaWork work, int season, int episode) {
        if (recognized.work(work.ref()) == null) recognized.save(work, "");
        for (Titles.Part part : title.parts()) {
            boolean own = title.parts().size() == 1 && episode >= 0;
            recognized.link(
                    part.video().uri(),
                    link(
                            work,
                            part.name().key(),
                            own ? season : Math.max(0, part.season()),
                            own ? episode : part.number(),
                            Recognized.Trust.CHOSEN));
        }
        announceNow();
        completeChoice(title, work);
    }

    /** The list of results lacks the cast and the episodes. */
    private void completeChoice(Titles.Title title, MediaWork work) {
        if (work.ref().origin() != MediaWork.Origin.TMDB || !online()) return;
        String language = language();
        Set<Integer> wanted = new HashSet<>();
        if (work.ref().kind() == MediaWork.Kind.SERIES)
            for (Titles.Part part : title.parts())
                wanted.add(recognized.link(part.video().uri()).season());
        worker.execute(
                () -> {
                    try {
                        MediaWork full = source.details(work.ref(), language);
                        main.post(() -> recognized.save(full, language));
                        for (int season : wanted) {
                            List<MediaWork.Episode> episodes =
                                    source.season(work.ref(), season, language);
                            main.post(() -> recognized.save(work.ref(), season, episodes));
                        }
                    } catch (IOException later) {
                        /* The language stays empty, so the next refresh tries again. */
                    }
                    main.post(this::changed);
                });
    }

    /** Whether the user has chosen what this is. */
    boolean chosen(Titles.Title title) {
        Recognized.Link link = recognized.link(title.parts().get(0).video().uri());
        return link != null && link.trust() == Recognized.Trust.CHOSEN;
    }

    /** Recognizes a title again from scratch. */
    void reset(Titles.Title title) {
        for (Titles.Part part : title.parts()) recognized.forget(part.video().uri());
        announceNow();
        refresh();
    }

    private void announceNow() {
        new ArrayList<>(listeners).forEach(Runnable::run);
    }

    /** Address of a picture beside the video or in the web, or empty. */
    String poster(Titles.Title title) {
        Video video = title.parts().get(0).video();
        MediaFile file = app.files.get(video.uri());
        SideFile side =
                title.series()
                        ? companions.seriesPoster(file)
                        : companions.poster(video.title(), file, alone(file));
        if (side != null) return side.uri();
        return title.work() == null ? "" : title.work().poster();
    }

    /** Learns what lies beside the videos of a folder. */
    void scanned(FolderScan scan) {
        if (companions.scanned(scan)) changed();
    }

    void left(String folder) {
        companions.forget(folder);
    }

    List<SideFile> subtitles(Video video) {
        return companions.subtitles(video.title(), app.files.get(video.uri()));
    }
}

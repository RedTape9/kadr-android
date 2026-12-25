package dev.kadr;

import java.util.List;
import java.util.function.UnaryOperator;

/** Offers to skip intros and leads over to the next episode. */
public final class Episodes {
    static final long COUNTDOWN = 10_000;
    private static final long SHORT_CLIP = 60_000, LONGEST_INTRO = 300_000;

    private final Settings settings;
    private final SeriesMarks marks;
    private final Library library;
    private final Session session;
    private final MediaEngine engine;
    private final UnaryOperator<String> names;
    private String current;
    private long last, left = -1;
    private boolean cancelled, introSkipped;
    private ChapterKind skippable;
    private long skipTo;

    /**
     * @param names replaces addresses that must not be saved
     */
    public Episodes(
            Settings settings,
            SeriesMarks marks,
            Library library,
            Session session,
            MediaEngine engine,
            UnaryOperator<String> names) {
        this.names = names;
        this.settings = settings;
        this.marks = marks;
        this.library = library;
        this.session = session;
        this.engine = engine;
    }

    /** Call several times a second. */
    public void tick(long now) {
        long passed = now - last;
        last = now;
        long position = engine.position(), length = engine.duration();
        if (session.current() == null || session.ended() || position < 0 || length <= 0) {
            if (session.ended()) current = null;
            left = -1;
            skippable = null;
            return;
        }
        if (!session.current().equals(current)) {
            current = session.current();
            cancelled = introSkipped = false;
            left = -1;
        }
        intro(position, length);
        countDown(position, length, engine.playing() ? passed : 0);
    }

    private void intro(long position, long length) {
        skippable = null;
        SeriesMarks.Marks own = marks.get(series());
        if (own.hasIntro()) offer(ChapterKind.INTRO, own.introStart(), own.introEnd(), position);
        else
            for (Chapter chapter : engine.chapters()) {
                ChapterKind kind = ChapterKind.of(chapter.name());
                long end = chapter.start() + chapter.duration();
                boolean usable =
                        (kind == ChapterKind.INTRO || kind == ChapterKind.RECAP)
                                && chapter.duration() <= LONGEST_INTRO
                                && chapter.start() < length / 2;
                if (usable) offer(kind, chapter.start(), end, position);
            }
        if (skippable == null || introSkipped || !settings.get(EpisodePreferences.SKIP_INTRO))
            return;
        introSkipped = skippable == ChapterKind.INTRO;
        skip();
    }

    private void offer(ChapterKind kind, long start, long end, long position) {
        // In the last second it is not worth it any more.
        if (position < start || position >= end - 1000) return;
        skippable = kind;
        skipTo = end;
    }

    private void countDown(long position, long length, long passed) {
        long credits = credits(length);
        boolean known = credits >= 0;
        long untilTheEnd = Math.round((length - position) / Math.max(.1, engine.speed()));
        boolean near = known ? position >= credits : untilTheEnd <= COUNTDOWN;
        if (!near && cancelled) {
            cancelled = false;
            session.stopAfterThis(false);
        }
        if (!near || cancelled || next() == null || length < SHORT_CLIP) {
            left = -1;
            return;
        }
        left = !known ? untilTheEnd : left < 0 ? COUNTDOWN : left - passed;
        left = Math.min(left, untilTheEnd);
        if (left <= 0 && known) proceed();
    }

    /** Where the credits start, or -1 if nobody knows. */
    private long credits(long length) {
        long own = marks.get(series()).credits();
        if (own >= 0) return own < length / 2 ? length - own : -1;
        List<Chapter> chapters = engine.chapters();
        for (int i = chapters.size() - 1; i >= 0; i--) {
            Chapter chapter = chapters.get(i);
            if (chapter.start() > length / 2 && ChapterKind.of(chapter.name()) == ChapterKind.CREDITS)
                return chapter.start();
        }
        return -1;
    }

    /** What is announced after this video, or null. */
    public String next() {
        Playback policy = session.policy();
        if (policy == null || policy.b() >= 0 || !settings.get(EpisodePreferences.ANNOUNCE))
            return null;
        return policy.following();
    }

    /** Seconds until the next video starts, or -1. */
    public int countdown() {
        return left < 0 ? -1 : (int) ((left + 999) / 1000);
    }

    /** Plays the next video now. */
    public void proceed() {
        left = -1;
        session.step(1, true);
    }

    /** This video plays to its end and nothing follows. */
    public void cancel() {
        cancelled = true;
        left = -1;
        session.stopAfterThis(true);
    }

    /** What can be skipped right now, or null. */
    public ChapterKind skippable() {
        return skippable;
    }

    public void skip() {
        if (skippable == null) return;
        skippable = null;
        session.seek(skipTo);
    }

    /** The series of the current video. */
    public String series() {
        String uri = session.current();
        Video video = library.get(uri);
        return SeriesRules.key(names.apply(uri), video == null ? "" : video.title());
    }

    public SeriesMarks.Marks marks() {
        return marks.get(series());
    }

    public void marks(SeriesMarks.Marks value) {
        marks.put(series(), value);
    }
}

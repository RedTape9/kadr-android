package dev.kadr;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.SystemClock;

import dev.kadr.iptv.*;

import java.util.*;

/**
 * Plays entries of TV sources with the player that is there. It knows which channel is on and
 * where it is in its list, switches to another variant if one fails, and never opens a second
 * connection: a new stream only starts after the old one is closed.
 */
final class LiveTv {
    /** Skipping through channels quickly must not open a connection to each of them. */
    static final long SETTLE = 250;

    private static final long PROGRAMMES = 30_000;
    private static final long SAVED = 10_000;
    private static final long MINUTE = 60_000;
    private static final long RENEW = 3000;
    private static final long GREETING = 120_000;
    private static final long DAY = 24 * 3_600_000L;

    /** Shorter pauses are not worth another connection. */
    private static final long PAUSED = 5000;

    private final Context context;
    private final Iptv iptv;
    private final Session session;
    private final MediaEngine engine;
    private final Timeshift timeshift;
    private final Runnable changed;
    private final Kadr app;
    private final LiveShift shift;
    private KidsMode allowance;
    private final Handler handler;
    private final WifiManager.MulticastLock multicast;
    private LiveRequest request, previous, recorded, returning;
    private long recordedSince;
    private List<IptvPlayable> variants = List.of();
    private List<Replay> replays = List.of();
    private Fallback fallback = new Fallback(0);
    private MediaOptions options = MediaOptions.DEFAULT;
    private List<Programme> programmes = List.of();
    private int renewals;
    private long programmesAt, asked, saved, reached, renewed, greeted, switchTime = -1;
    private boolean missing, notified, opened, advancing, over;
    // Whether recordings need every connection, or the buffer cannot hold this channel.
    private boolean occupied, unbuffered;
    private boolean restricted;
    private long heldAt, archiveFrom = -1;

    /**
     * @param changed something to show is different
     */
    LiveTv(
            Context context,
            Iptv iptv,
            Session session,
            Timeshift.Shifted shifted,
            Handler handler,
            Runnable changed) {
        engine = shifted.engine();
        timeshift = shifted.timeshift();
        this.context = context;
        app = (Kadr) context.getApplicationContext();
        shift = new LiveShift(app, engine);
        this.iptv = iptv;
        this.session = session;
        this.changed = changed;
        this.handler = handler;
        multicast =
                context.getApplicationContext()
                        .getSystemService(WifiManager.class)
                        .createMulticastLock("Kadr:Multicast");
        multicast.setReferenceCounted(false);
    }

    /** The entry that is on, or about to be; null while something else is playing. */
    LiveRequest request() {
        return request;
    }

    boolean active() {
        return request != null;
    }

    /** Whether a channel is on, as opposed to a film or a past programme. */
    boolean channel() {
        return active() && request.live();
    }

    boolean radio() {
        return channel() && request.entry().radio();
    }

    /** Whether the entry no longer exists or its login is lost. */
    boolean missing() {
        return missing;
    }

    List<IptvPlayable> variants() {
        return variants;
    }

    int variant() {
        return fallback.current();
    }

    /** Time from the choice of the channel until it plays in milliseconds, or -1. */
    long switchTime() {
        return switchTime;
    }

    /** Programmes of the next hours, starting with the running one. */
    List<Programme> programmes() {
        return programmes;
    }

    /** Under which name choices such as the sound track are remembered. */
    String name(String address) {
        return active() ? request.name() : address;
    }

    /** Leaves the player to other media. */
    void stop() {
        save();
        handler.removeCallbacks(resolve);
        if (channel()) previous = request;
        request = null;
        direct();
        timeshift.show(null);
        variants = List.of();
        missing = false;
        if (multicast.isHeld()) multicast.release();
    }

    void play(LiveRequest next) {
        save();
        if (channel() && !request.same(next)) previous = request;
        boolean quickly = request != null;
        request = next;
        variants = List.of();
        programmes = List.of();
        missing = notified = opened = advancing = over = restricted = false;
        occupied = unbuffered = false;
        heldAt = 0;
        archiveFrom = -1;
        reached = 0;
        asked = SystemClock.elapsedRealtime();
        switchTime = -1;
        changed.run();
        handler.removeCallbacks(resolve);
        if (iptv.parental.refuses(next)) {
            restrict();
            return;
        }
        handler.postDelayed(resolve, quickly ? SETTLE : 0);
        loadProgrammes();
    }

    /** Stops what the active profile must not see. */
    private void restrict() {
        restricted = true;
        handler.removeCallbacks(resolve);
        programmes = List.of();
        direct();
        if (session.current() != null) {
            session.pause();
            engine.close();
        }
        changed.run();
    }

    /** Whether the PIN is needed to go on. */
    boolean restricted() {
        return restricted;
    }

    private final Runnable resolve = this::resolve;

    private void resolve() {
        LiveRequest wanted = request;
        // It may have been chosen before it was locked, or by another profile.
        iptv.locked(
                wanted.entry(),
                locked -> {
                    if (wanted != request || restricted) return;
                    if (locked) restrict();
                    else resolve(wanted);
                });
    }

    /** Another profile is active, or the PIN counts no longer. */
    void reconsider() {
        if (!active() || restricted) return;
        LiveRequest on = request;
        iptv.locked(
                on.entry(),
                locked -> {
                    boolean refused = locked || on.programme() != null && iptv.parental.refuses(on.programme());
                    if (on == request && !restricted && refused) restrict();
                });
        loadProgrammes();
    }

    private void resolve(LiveRequest wanted) {
        if (wanted.programme() != null)
            iptv.replays(
                    wanted.entry(),
                    limit(),
                    new IptvListener<>() {
                        public void done(List<Replay> found) {
                            replay(wanted, found);
                        }

                        public void failed(IptvException failure) {
                            replay(wanted, List.of());
                        }
                    });
        else if (wanted.episode() != null)
            iptv.stream(wanted.entry(), wanted.episode(), found -> start(wanted, found));
        else iptv.streams(wanted.entry(), limit(), found -> start(wanted, found));
    }

    private int limit() {
        boolean metered =
                SystemServices.lasting(context, ConnectivityManager.class).isActiveNetworkMetered();
        return iptv.settings.get(
                metered ? IptvPreferences.LIMIT_METERED : IptvPreferences.LIMIT);
    }

    private void replay(LiveRequest wanted, List<Replay> found) {
        if (wanted != request) return;
        long now = System.currentTimeMillis();
        replays = new ArrayList<>(found);
        replays.removeIf(each -> each.address(from(wanted), until(wanted), now) == null);
        List<IptvPlayable> live = new ArrayList<>();
        for (Replay each : replays) live.add(each.live());
        start(wanted, live);
    }

    private long from(LiveRequest wanted) {
        return wanted.programme().start() - iptv.settings.get(IptvPreferences.BEFORE) * MINUTE;
    }

    private long until(LiveRequest wanted) {
        return wanted.programme().stop() + iptv.settings.get(IptvPreferences.AFTER) * MINUTE;
    }

    private void start(LiveRequest wanted, List<IptvPlayable> found) {
        // Another channel may have been chosen meanwhile.
        if (wanted != request || restricted) return;
        variants = found;
        fallback = new Fallback(found.size());
        missing = found.isEmpty();
        if (missing) {
            session.pause();
            changed.run();
            return;
        }
        if (archiveFrom >= 0) {
            long from = archiveFrom - (wanted.programme() == null ? 0 : from(wanted));
            archiveFrom = -1;
            open(Math.max(0, from));
        } else if (wanted.live() || wanted.fresh() || !iptv.settings.get(Preferences.RESUME)) open(0);
        else resume(wanted);
        if (iptv.settings.get(HistoryPreferences.INCOGNITO)) return;
        iptv.lists(
                lists -> {
                    lists.watched(wanted.entry(), System.currentTimeMillis());
                    return true;
                },
                false,
                done -> {});
    }

    private void resume(LiveRequest wanted) {
        iptv.progress(
                progress -> progress.of(wanted.entry(), wanted.part()).position(),
                0L,
                position -> {
                    if (wanted == request) open(position);
                });
    }

    /** Another variant or other settings, at the same place. */
    private void open() {
        open(channel() ? 0 : reached);
    }

    private void open(long position) {
        IptvPlayable chosen = variants.get(fallback.current());
        reached = position;
        renewed = SystemClock.elapsedRealtime();
        if (!chosen.temporary()) {
            open(chosen, position);
            return;
        }
        LiveRequest wanted = request;
        iptv.fresh(
                chosen,
                new IptvListener<>() {
                    public void done(IptvPlayable found) {
                        if (wanted == request) open(found, position);
                    }

                    public void failed(IptvException failure) {
                        if (wanted != request) return;
                        missing = !opened;
                        changed.run();
                    }
                });
    }

    private void open(IptvPlayable chosen, long position) {
        String address = Protocols.relayed(chosen.stream().address(), chosen.options().udpxy());
        if (Protocols.multicast(address)) multicast.acquire();
        else if (multicast.isHeld()) multicast.release();
        options = options(iptv.settings, chosen, limit());
        if (!connect(chosen, address)) return;
        timeshift.show(request.programme() == null ? null : window(address));
        timeshift.startAt(address, position);
        opened = true;
        saved = SystemClock.elapsedRealtime();
        session.start(List.of(address), address);
        changed.run();
    }

    /**
     * Makes sure that the source has a connection left.
     *
     * @return false if recordings need all of them
     */
    private boolean connect(IptvPlayable chosen, String address) {
        IptvEntry entry = request.entry();
        Recording same = channel() ? app.recordings.of(entry) : null;
        boolean full = app.recordings.full(chosen.source(), chosen.connections());
        occupied = false;
        boolean always = iptv.settings.get(LiveShift.MODE) == LiveShift.Mode.ALWAYS;
        // One connection for both, if there is no second one.
        boolean needed = same != null && (full || shift.on());
        boolean shared = false;
        if (channel() && !unbuffered && (needed || always && !full && !archived())) {
            if (needed) app.recordings.reconnect(same.id());
            shared = buffer(chosen, address, needed);
        }
        if (!shared) direct();
        if (full && !shared) {
            giveWay();
            return false;
        }
        app.recordings.watching(List.of(chosen.source()));
        return true;
    }

    /** Recordings need every connection. */
    private void giveWay() {
        occupied = true;
        direct();
        session.pause();
        engine.close();
        changed.run();
    }

    private void direct() {
        shift.end();
        timeshift.relay(null, null);
        app.recordings.watching(List.of());
    }

    /**
     * @param patient whether another connection has to end first
     */
    private boolean buffer(IptvPlayable chosen, String address, boolean patient) {
        IptvPlayable original = variants.get(fallback.current());
        int limit = limit();
        RecordingRun.Origin origin =
                (attempt, task) -> {
                    boolean renewed = attempt > 0 && original.temporary();
                    Stream stream =
                            renewed
                                    ? iptv.renew(original, task).stream()
                                    : chosen.stream().withAddress(address);
                    return new StreamCopy.Access(iptv.http(chosen), stream, limit);
                };
        if (!fetchable() || !shift.begin(request.entry(), origin, patient ? 15_000 : 0)) {
            timeshift.relay(null, null);
            return false;
        }
        // The address on this device needs no proxy.
        options = options.withProxy("");
        timeshift.relay(address, shift::address);
        return true;
    }

    /** Whether the provider keeps what is running now, which is better than keeping it here. */
    private boolean archived() {
        return !programmes.isEmpty()
                && new Broadcast(request.entry(), programmes.get(0))
                        .replayable(System.currentTimeMillis());
    }

    /** The user has paused. */
    void held() {
        if (!channel() || !opened) return;
        heldAt = System.currentTimeMillis();
        if (shift.on()) {
            shift.hold();
            return;
        }
        if (iptv.settings.get(LiveShift.MODE) == LiveShift.Mode.OFF || archived()) return;
        IptvPlayable chosen = variants.get(fallback.current());
        // An address that is only valid once has to be asked for first; the feed does so.
        String address = session.current();
        if (unbuffered || !buffer(chosen.at(new Stream(address)), address, false)) return;
        shift.hold();
        // The engine closes the connection of its own and waits at the start of the buffer.
        engine.load(address, 0, app.player.opening());
    }

    /**
     * Continues where the user has paused, if the provider keeps it.
     *
     * @return false if playback simply goes on
     */
    boolean continueFromArchive() {
        boolean lasting = heldAt > 0 && System.currentTimeMillis() - heldAt > PAUSED;
        if (!channel() || shift.on() || !lasting || !archived()) return false;
        if (iptv.settings.get(LiveShift.MODE) == LiveShift.Mode.OFF) return false;
        archive(heldAt);
        return true;
    }

    private void archive(long time) {
        LiveRequest from = request;
        Broadcast running = new Broadcast(from.entry(), programmes.get(0));
        play(LiveRequest.replay(running, false));
        returning = from;
        archiveFrom = time;
    }

    /** What the buffer holds, or null. */
    LiveShift.State shifted() {
        return channel() ? shift.state() : null;
    }

    /** Whether it is possible to go back from what is broadcast now. */
    boolean rewindable() {
        return channel() && (shift.state() != null || archived() && !radio());
    }

    /**
     * Moves within the buffer, or into the provider's archive.
     *
     * @param milliseconds negative to go back
     */
    void rewind(long milliseconds) {
        LiveShift.State state = shifted();
        if (state != null) moveTo(state.played() + milliseconds);
        else if (channel() && archived() && milliseconds < 0)
            archive(System.currentTimeMillis() + milliseconds);
    }

    /**
     * @param time see {@link LiveShift.State}
     */
    void moveTo(long time) {
        shift.aim(time);
        session.reload();
    }

    /** Whether something other than the running broadcast of this channel is on. */
    boolean behind() {
        if (shifted() != null) return shifted().behind() > 0;
        return active() && request.programme() != null;
    }

    void backToLive() {
        if (shifted() != null) {
            moveTo(Long.MAX_VALUE);
            return;
        }
        if (!active() || request.programme() == null) return;
        LiveRequest known = returning;
        boolean same = known != null && known.entry().key().equals(request.entry().key());
        play(same ? known : ScreenHost.live(request.entry()));
    }

    /** Whether recordings need every connection of this source. */
    boolean occupied() {
        return occupied;
    }

    /**
     * Recording is what the user has planned, so it comes first: the player shows the same
     * channel, reading along.
     */
    void yieldTo(Recording recording) {
        if (!active()) return;
        boolean same =
                channel()
                        && request.entry().source() == recording.source()
                        && request.entry().key().equals(recording.key());
        if (same) {
            restart();
            return;
        }
        iptv.read(
                catalog -> catalog.find(IptvKind.CHANNEL, recording.source(), recording.key()),
                null,
                found -> {
                    if (!active()) return;
                    if (found != null) play(ScreenHost.live(found));
                    // Locked, but still wanted by whoever has planned it.
                    else giveWay();
                });
    }

    /** The programme as if it was a file; the address of the channel stands for it. */
    private Timeshift.Window window(String uri) {
        LiveRequest wanted = request;
        Replay replay = replays.get(fallback.current());
        long from = from(wanted), until = until(wanted);
        return new Timeshift.Window(
                uri,
                until - from,
                CatchupAddress.precision(replay.catchup()),
                offset -> replay.address(from + offset, until, System.currentTimeMillis()),
                () -> Math.min(until, System.currentTimeMillis()) - from);
    }

    /** Remembers how far a film or programme has been watched. */
    private void save() {
        if (!opened || !active() || channel()) return;
        if (iptv.settings.get(HistoryPreferences.INCOGNITO)) return;
        long duration = engine.duration();
        long position = session.ended() ? duration : reached;
        if (duration <= 0) return;
        saved = SystemClock.elapsedRealtime();
        LiveRequest watched = request;
        iptv.progress(
                progress -> {
                    progress.save(
                            watched.entry(),
                            watched.part(),
                            position,
                            duration,
                            System.currentTimeMillis());
                    return true;
                },
                false,
                done -> {});
    }

    /**
     * What the engine needs to know to play a stream.
     *
     * @param limit most lines of the picture, or 0
     */
    static MediaOptions options(Settings settings, IptvPlayable chosen, int limit) {
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.putAll(chosen.stream().headers());
        int buffer = chosen.options().buffer();
        if (buffer == 0) buffer = number(chosen.stream().options().get("network-caching"));
        if (buffer == 0) buffer = settings.get(IptvPreferences.BUFFER);
        return MediaOptions.DEFAULT
                .withUserAgent(headers.get("User-Agent"))
                .withReferer(headers.get("Referer"))
                .withNetworkBuffer(buffer)
                .withProxy(chosen.options().proxy())
                .withMaxHeight(limit);
    }

    private static int number(String text) {
        return text != null && text.matches("\\d{1,6}") ? Integer.parseInt(text) : 0;
    }

    /** Adds what this source needs to the settings of the player. */
    MediaOptions options(MediaOptions general) {
        return active()
                ? options.withDecoder(general.decoder())
                        .withDeinterlace(general.deinterlace())
                : general;
    }

    /** Headers the stream asks for but the engine cannot send. */
    List<String> unsupportedHeaders() {
        if (variants.isEmpty()) return List.of();
        List<String> result = new ArrayList<>();
        for (String name : variants.get(fallback.current()).stream().headers().keySet())
            if (!name.equalsIgnoreCase("User-Agent") && !name.equalsIgnoreCase("Referer"))
                result.add(name);
        return result;
    }

    /** True once if the engine cannot send everything the stream asks for. */
    boolean notice() {
        if (notified || unsupportedHeaders().isEmpty()) return false;
        notified = true;
        return true;
    }

    /** Whether asking the server a question of our own could exceed what the source allows. */
    boolean exclusive() {
        return active()
                && !variants.isEmpty()
                && variants.get(fallback.current()).connections() == 1;
    }

    /** Whether the running stream can be fetched a second time to record it. */
    boolean fetchable() {
        if (variants.isEmpty()) return false;
        IptvPlayable playing = variants.get(fallback.current());
        return Protocols.relayed(playing.stream().address(), playing.options().udpxy())
                .toLowerCase(Locale.ROOT)
                .startsWith("http");
    }

    boolean playable() {
        return !variants.isEmpty();
    }

    /** Lets the engine record what it plays, for everything that only it can receive. */
    boolean record(String folder) {
        recorded = request;
        recordedSince = System.currentTimeMillis();
        return engine.startRecording(folder);
    }

    /**
     * @param file finished by the engine, or null when it has started
     */
    void recorded(String file) {
        if (file == null || recorded == null) return;
        String title = programmes.isEmpty() ? recorded.title() : programmes.get(0).title();
        app.recordings.adopt(title, recorded.entry(), recordedSince, file);
        recorded = null;
    }

    /** Plays another variant. */
    void choose(int variant) {
        if (variant >= variants.size()) return;
        fallback.choose(variant);
        open();
    }

    /** Opens the current variant again, for example with other settings. */
    void restart() {
        if (!variants.isEmpty()) open();
    }

    void playing(long now) {
        fallback.playing(now);
        if (active() && switchTime < 0) switchTime = now - asked;
    }

    /** Called regularly and after every failure. */
    void check(long now) {
        if (!active() || restricted) return;
        if (engine.playing()) reached = Math.max(0, engine.position());
        shift.check();
        if (engine.playing() && now - saved >= SAVED) save();
        if (engine.playing()) greet(now);
        if (session.ended() && opened && !over) end();
        boolean lost = session.failure() != null || session.reconnect().waiting();
        boolean worthIt = session.failure() != Failure.AUDIO_BUSY;
        if (lost && worthIt && !variants.isEmpty()) {
            if (shift.unsuitable()) {
                unbuffered = true;
                open();
            } else if (fallback.next(now)) open();
            else renew(now);
        }
        if (channel() && now - programmesAt >= PROGRAMMES) loadProgrammes();
    }

    private void loadProgrammes() {
        programmesAt = SystemClock.elapsedRealtime();
        if (!channel()) return;
        LiveRequest wanted = request;
        long now = System.currentTimeMillis();
        iptv.<List<Programme>>guides(
                guides -> guides.unlimited().programmes(wanted.entry(), now, now + DAY),
                List.of(),
                found -> {
                    if (wanted != request || restricted) return;
                    if (!found.isEmpty()
                            && found.get(0).start() <= now
                            && iptv.parental.refuses(found.get(0))) {
                        restrict();
                        return;
                    }
                    List<Programme> allowed = new ArrayList<>(found);
                    allowed.removeIf(iptv.parental::refuses);
                    if (allowed.equals(programmes)) return;
                    programmes = allowed;
                    changed.run();
                });
    }

    /** One channel up or down, starting over at the ends of the list. */
    void zap(int direction) {
        if (!active()) return;
        if (request.programme() != null) neighbour(direction);
        if (request.episode() != null) episode(direction);
        if (request.filter() == null || !channel()) return;
        LiveRequest from = request;
        iptv.read(
                catalog -> {
                    IptvFilter list = from.filter();
                    int total = catalog.count(list);
                    if (total == 0) {
                        // An update may have replaced the group meanwhile.
                        list = IptvFilter.of(IptvKind.CHANNEL).in(from.entry().source());
                        total = catalog.count(list);
                    }
                    if (total == 0) return null;
                    int index = Math.floorMod(from.index() + direction, total);
                    List<IptvEntry> page = catalog.page(list, index, 1);
                    return page.isEmpty() ? null : new LiveRequest(list, index, page.get(0));
                },
                null,
                next -> {
                    if (next != null && request == from) play(next);
                });
    }

    /** Trying the same address again is no use if it was only valid once. */
    private void renew(long now) {
        boolean temporary = variants.get(fallback.current()).temporary();
        // The pause grows, so that a dead server is not asked all the time.
        if (!temporary || now - renewed < RENEW << Math.min(renewals, 5)) return;
        renewals++;
        open();
    }

    /** Some servers end a session that says nothing. */
    private void greet(long now) {
        if (now - renewed > Fallback.STABLE) renewals = 0;
        if (now - greeted < GREETING || variants.isEmpty()) return;
        greeted = now;
        IptvPlayable playing = variants.get(fallback.current());
        if (playing.temporary()) iptv.keepAlive(playing.source());
    }

    /** A film or programme has played to its end; episodes go on. */
    private void end() {
        over = true;
        save();
        advancing = request.episode() != null && iptv.settings.get(IptvPreferences.NEXT);
        if (advancing && allowance != null && !allowance.next()) advancing = false;
        if (advancing) episode(1);
    }

    /** Limits how many episodes follow each other. */
    void allowance(KidsMode kids) {
        allowance = kids;
    }

    /** Whether something else is about to play. */
    boolean advancing() {
        return advancing;
    }

    private void episode(int direction) {
        LiveRequest from = request;
        iptv.read(
                catalog ->
                        Season.step(
                                catalog.seasons(from.entry()), from.episode().key(), direction),
                null,
                next -> {
                    if (request != from) return;
                    advancing = false;
                    if (next != null) play(new LiveRequest(null, 0, from.entry(), next));
                });
    }

    /** The past programme before or after this one. */
    private void neighbour(int direction) {
        LiveRequest from = request;
        long start = from.programme().start(), stop = from.programme().stop();
        long now = System.currentTimeMillis();
        iptv.<List<Programme>>guides(
                guides -> guides.programmes(from.entry(), start - DAY, stop + DAY),
                List.of(),
                found -> {
                    if (request != from) return;
                    Broadcast next = null;
                    for (Programme each : found) {
                        Broadcast candidate = new Broadcast(from.entry(), each);
                        if (!candidate.replayable(now)) continue;
                        if (direction < 0 && each.start() < start) next = candidate;
                        if (direction > 0 && each.start() > start && next == null)
                            next = candidate;
                    }
                    if (next != null) play(LiveRequest.replay(next, false));
                });
    }

    /** Back to the channel before this one; false if there is none. */
    boolean last() {
        if (previous == null) return false;
        play(previous);
        return true;
    }

    /**
     * Plays the channel with a number: that of the user or provider, or else the place in the
     * list.
     *
     * @param unknown called if there is none
     */
    void number(int number, Runnable unknown) {
        IptvFilter filter =
                active() && request.filter() != null
                        ? request.filter()
                        : IptvFilter.of(IptvKind.CHANNEL);
        iptv.read(
                catalog -> catalog.numbered(filter, number),
                null,
                next -> {
                    if (next == null) unknown.run();
                    else play(next);
                });
    }
}

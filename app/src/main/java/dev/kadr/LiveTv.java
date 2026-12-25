package dev.kadr;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.SystemClock;

import dev.kadr.iptv.Programme;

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
    private static final long DAY = 24 * 3_600_000L;
    private final Context context;
    private final Iptv iptv;
    private final Session session;
    private final Runnable changed;
    private final Handler handler;
    private final WifiManager.MulticastLock multicast;
    private LiveRequest request, previous;
    private List<IptvPlayable> variants = List.of();
    private Fallback fallback = new Fallback(0);
    private MediaOptions options = MediaOptions.DEFAULT;
    private List<Programme> programmes = List.of();
    private long programmesAt, asked, switchTime = -1;
    private boolean missing, notified;

    /**
     * @param changed something to show is different
     */
    LiveTv(Context context, Iptv iptv, Session session, Handler handler, Runnable changed) {
        this.context = context;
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

    boolean channel() {
        return active() && request.entry().kind() == IptvKind.CHANNEL;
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
        handler.removeCallbacks(resolve);
        if (request != null) previous = request;
        request = null;
        variants = List.of();
        missing = false;
        if (multicast.isHeld()) multicast.release();
    }

    void play(LiveRequest next) {
        if (request != null && !request.same(next)) previous = request;
        boolean quickly = request != null;
        request = next;
        variants = List.of();
        programmes = List.of();
        missing = notified = false;
        asked = SystemClock.elapsedRealtime();
        switchTime = -1;
        changed.run();
        handler.removeCallbacks(resolve);
        handler.postDelayed(resolve, quickly ? SETTLE : 0);
        loadProgrammes();
    }

    private final Runnable resolve = this::resolve;

    private void resolve() {
        LiveRequest wanted = request;
        if (wanted.episode() != null)
            iptv.stream(wanted.entry(), wanted.episode(), found -> start(wanted, found));
        else iptv.streams(wanted.entry(), limit(), found -> start(wanted, found));
    }

    private int limit() {
        boolean metered =
                context.getSystemService(ConnectivityManager.class).isActiveNetworkMetered();
        return iptv.settings.get(
                metered ? IptvPreferences.LIMIT_METERED : IptvPreferences.LIMIT);
    }

    private void start(LiveRequest wanted, List<IptvPlayable> found) {
        // Another channel may have been chosen meanwhile.
        if (wanted != request) return;
        variants = found;
        fallback = new Fallback(found.size());
        missing = found.isEmpty();
        if (missing) {
            session.pause();
            changed.run();
            return;
        }
        open();
        if (iptv.settings.get(HistoryPreferences.INCOGNITO)) return;
        iptv.lists(
                lists -> {
                    lists.watched(wanted.entry(), System.currentTimeMillis());
                    return true;
                },
                false,
                done -> {});
    }

    private void open() {
        IptvPlayable chosen = variants.get(fallback.current());
        String address = Protocols.relayed(chosen.stream().address(), chosen.options().udpxy());
        if (Protocols.multicast(address)) multicast.acquire();
        else if (multicast.isHeld()) multicast.release();
        options = options(chosen);
        session.start(List.of(address), address);
        changed.run();
    }

    private MediaOptions options(IptvPlayable chosen) {
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.putAll(chosen.stream().headers());
        int buffer = chosen.options().buffer();
        if (buffer == 0) buffer = number(chosen.stream().options().get("network-caching"));
        if (buffer == 0) buffer = iptv.settings.get(IptvPreferences.BUFFER);
        return MediaOptions.DEFAULT
                .withUserAgent(headers.get("User-Agent"))
                .withReferer(headers.get("Referer"))
                .withNetworkBuffer(buffer)
                .withProxy(chosen.options().proxy())
                .withMaxHeight(limit());
    }

    private static int number(String text) {
        return text != null && text.matches("\\d{1,6}") ? Integer.parseInt(text) : 0;
    }

    /** Adds what this source needs to the settings of the player. */
    MediaOptions options(MediaOptions general) {
        return active()
                ? options.withHardware(general.hardware())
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
        if (!active()) return;
        boolean lost = session.failure() != null || session.reconnect().waiting();
        boolean worthIt = session.failure() != Failure.AUDIO_BUSY;
        if (lost && worthIt && !variants.isEmpty() && fallback.next(now)) open();
        if (channel() && now - programmesAt >= PROGRAMMES) loadProgrammes();
    }

    private void loadProgrammes() {
        programmesAt = SystemClock.elapsedRealtime();
        if (!channel()) return;
        LiveRequest wanted = request;
        long now = System.currentTimeMillis();
        iptv.<List<Programme>>guides(
                guides -> guides.programmes(wanted.entry(), now, now + DAY),
                List.of(),
                found -> {
                    if (wanted != request || found.equals(programmes)) return;
                    programmes = found;
                    changed.run();
                });
    }

    /** One channel up or down, starting over at the ends of the list. */
    void zap(int direction) {
        if (!active() || request.filter() == null) return;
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

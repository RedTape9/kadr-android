package dev.kadr;

import dev.kadr.iptv.AgeRating;
import dev.kadr.iptv.Programme;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Decides what may be seen right now. The PIN opens everything until the app is left. Used from
 * several threads.
 */
final class Parental {
    private final Iptv iptv;
    private volatile Profile profile;
    private volatile boolean unlocked;
    /** Null until it has been read. */
    private volatile Set<String> concealed;
    /** Called on the main thread when something else may be seen than before. */
    Runnable changed = () -> {};

    Parental(Iptv iptv) {
        this.iptv = iptv;
    }

    /** Whether locked entries are left out. */
    boolean concealing() {
        return !unlocked;
    }

    boolean unlocked() {
        return unlocked;
    }

    void unlock() {
        unlocked = true;
    }

    void lock() {
        if (!unlocked) return;
        unlocked = false;
        changed.run();
    }

    /**
     * Whether a file in the library, a recording or a download belongs to something locked.
     *
     * @param name address or {@link Recording#name}
     */
    boolean hides(String name) {
        return !unlocked && protects(name);
    }

    /** The same regardless of the PIN, for notifications: they stay when the app is left. */
    boolean protects(String name) {
        Set<String> known = concealed;
        if (name == null) return false;
        return known == null ? RecordingProvider.own(name) : known.contains(name);
    }

    /** Highest age that is allowed at the moment, or 0 for all. */
    int age() {
        return unlocked || profile == null ? 0 : profile.age();
    }

    /** Whether locked entries stay in the lists. */
    boolean listed() {
        return unlocked || profile != null && profile.listed();
    }

    /** Null until it has been read. */
    Profile profile() {
        return profile;
    }

    boolean refuses(LiveRequest request) {
        return !unlocked && request.entry().locked()
                || request.programme() != null && refuses(request.programme());
    }

    boolean refuses(Programme programme) {
        return tooOld(programme, age());
    }

    static boolean tooOld(Programme programme, int allowed) {
        return allowed > 0 && AgeRating.of(programme.rating()) > allowed;
    }

    /** Reads the active profile again. */
    void load(Runnable done) {
        iptv.profiles(
                profiles -> {
                    // Set here, because the next query may need it already.
                    profile = profiles.active();
                    concealed = profiles.concealed();
                    return true;
                },
                false,
                read -> {
                    changed.run();
                    done.run();
                });
    }

    private void change(Consumer<Profiles> change, Runnable done) {
        iptv.profiles(
                profiles -> {
                    change.accept(profiles);
                    return true;
                },
                false,
                changed -> load(done));
    }

    void change(Profile changed, Runnable done) {
        change(profiles -> profiles.change(changed), done);
    }

    void create(String name, Runnable done) {
        change(profiles -> profiles.create(name), done);
    }

    void rename(Profile renamed, String name, Runnable done) {
        change(profiles -> profiles.rename(renamed.id(), name), done);
    }

    void delete(Profile deleted, Runnable done) {
        change(profiles -> profiles.delete(deleted.id()), done);
    }

    void lock(List<IptvEntry> entries, boolean locked, Runnable done) {
        change(profiles -> profiles.lock(entries, locked), done);
    }

    /** The next one must not profit from the PIN of the one before. */
    void activate(Profile next, Runnable done) {
        lock();
        change(profiles -> profiles.activate(next.id()), done);
    }

    /**
     * Asks for the PIN unless that has happened already; a first one is created. Fingerprints do
     * not count, because the device may know that of the child as well.
     */
    void ask(Screen screen, Runnable action) {
        Runnable open =
                () -> {
                    unlock();
                    action.run();
                };
        if (unlocked) action.run();
        else if (!screen.app().pin.exists()) new PinDialog(screen).create(open);
        else new PinDialog(screen).unlock(open);
    }

    /** Leaving a profile without limits is free, others need the PIN. */
    void choose(Screen screen, Profile next, Runnable done) {
        permit(screen, () -> activate(next, done));
    }

    /** Asks for the PIN if the action could get around the limits of this profile. */
    void permit(Screen screen, Runnable action) {
        if (profile == null || !profile.restricted() || !screen.app().pin.exists()) action.run();
        else ask(screen, action);
    }

    /**
     * Asks for the PIN if something is hidden.
     *
     * @param refused called if it was not entered
     */
    void open(Screen screen, String name, Runnable action, Runnable refused) {
        if (!hides(name)) action.run();
        else
            new PinDialog(screen)
                    .unlock(
                            () -> {
                                unlock();
                                action.run();
                            },
                            refused);
    }

    /** Keeps a screen empty until the PIN was entered, if the profile demands it. */
    void guard(Screen screen) {
        android.view.View content = screen.findViewById(android.R.id.content);
        if (unlocked || !screen.app().pin.exists()) return;
        content.setVisibility(android.view.View.INVISIBLE);
        load(
                () -> {
                    if (screen.isDestroyed()) return;
                    if (profile == null || !profile.settings()) {
                        content.setVisibility(android.view.View.VISIBLE);
                        return;
                    }
                    new PinDialog(screen)
                            .unlock(
                                    () -> {
                                        unlock();
                                        content.setVisibility(android.view.View.VISIBLE);
                                    },
                                    screen::finish);
                });
    }
}

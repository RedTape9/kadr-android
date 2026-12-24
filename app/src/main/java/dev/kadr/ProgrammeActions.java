package dev.kadr;

import java.util.*;
import java.util.function.Consumer;

/**
 * What can be done with a programme. A feature takes part by adding a {@link Provider} to {@link
 * #PROVIDERS}; buttons, focus and texts follow from that.
 */
final class ProgrammeActions {
    /**
     * @param run called after the details are closed
     */
    record Action(String label, Runnable run) {}

    /** Where the guide is shown decides what watching means. */
    interface Host {
        Screen screen();

        void play(LiveRequest request);

        /** Shows all programmes of a channel, or null if they are visible already. */
        Consumer<IptvEntry> day();

        /** Marks have to be drawn again. */
        void changed();
    }

    interface Provider {
        /**
         * Adds what is possible at the moment.
         *
         * @param live how to watch the channel, or null
         */
        void add(Host host, Broadcast broadcast, LiveRequest live, Consumer<Action> to);
    }

    private static final List<Provider> PROVIDERS = List.of(ProgrammeActions::watch);

    private ProgrammeActions() {}

    static List<Action> of(Host host, Broadcast broadcast, LiveRequest live) {
        List<Action> result = new ArrayList<>();
        for (Provider provider : PROVIDERS) provider.add(host, broadcast, live, result::add);
        return result;
    }

    private static void watch(
            Host host, Broadcast broadcast, LiveRequest live, Consumer<Action> to) {
        Screen screen = host.screen();
        if (live != null)
            to.accept(
                    new Action(
                            screen.getString(R.string.guide_watch), () -> host.play(live)));
        if (host.day() != null)
            to.accept(
                    new Action(
                            screen.getString(R.string.guide_channel_day),
                            () -> host.day().accept(broadcast.channel())));
    }
}

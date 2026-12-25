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

    /**
     * What the actions depend on.
     *
     * @param live how to watch the channel
     * @param progress how far the programme has been watched
     * @param reminder null if there is none
     * @param recording null if none is planned
     */
    record Situation(
            Broadcast broadcast,
            LiveRequest live,
            IptvProgress.State progress,
            Appointment reminder,
            Appointment recording) {}

    interface Provider {
        /** Adds what is possible at the moment. */
        void add(Host host, Situation situation, Consumer<Action> to);
    }

    private static final List<Provider> PROVIDERS = 
            List.of(
                    ProgrammeActions::watch,
                    ProgrammeActions::replay,
                    ReminderActions::add,
                    RecordingActions::add,
                    ProgrammeActions::day);

    private ProgrammeActions() {}

    static List<Action> of(Host host, Situation situation) {
        List<Action> result = new ArrayList<>();
        for (Provider provider : PROVIDERS) provider.add(host, situation, result::add);
        return result;
    }

    private static void watch(Host host, Situation situation, Consumer<Action> to) {
        to.accept(
                new Action(
                        host.screen().getString(R.string.guide_watch),
                        () -> host.play(situation.live())));
    }

    private static void replay(Host host, Situation situation, Consumer<Action> to) {
        Broadcast broadcast = situation.broadcast();
        if (!broadcast.replayable(System.currentTimeMillis())) return;
        long position = situation.progress().position();
        if (position > 0)
            to.accept(
                    new Action(
                            host.screen()
                                    .getString(R.string.replay_continue, Playback.time(position)),
                            () -> host.play(LiveRequest.replay(broadcast, false))));
        to.accept(
                new Action(
                        host.screen().getString(R.string.replay_start),
                        () -> host.play(LiveRequest.replay(broadcast, true))));
    }

    private static void day(Host host, Situation situation, Consumer<Action> to) {
        Consumer<IptvEntry> day = host.day();
        if (day != null)
            to.accept(
                    new Action(
                            host.screen().getString(R.string.guide_channel_day),
                            () -> day.accept(situation.broadcast().channel())));
    }
}

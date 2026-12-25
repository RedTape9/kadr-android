package dev.kadr;

import java.util.function.Consumer;

/** Shows details of a programme on any screen outside of the guide. */
record ScreenHost(Screen screen, Runnable change) implements ProgrammeActions.Host {
    /** Watching a channel that was found by itself: zaps through its source. */
    static LiveRequest live(IptvEntry channel) {
        return new LiveRequest(IptvFilter.of(IptvKind.CHANNEL).in(channel.source()), 0, channel);
    }

    public void play(LiveRequest request) {
        LiveLayer.open(screen, request);
    }

    public Consumer<IptvEntry> day() {
        return null;
    }

    public void changed() {
        change.run();
    }
}

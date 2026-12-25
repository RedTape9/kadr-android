package dev.kadr.iptv;

import java.io.IOException;
import java.util.*;

/**
 * The cable tuner of a FRITZ!Box or its repeater. It offers one list each for television in SD
 * and HD and for radio, which become groups of one source.
 */
public final class FritzBoxSource implements IptvSource {
    private static final Map<String, String> LISTS = new LinkedHashMap<>();

    static {
        LISTS.put("tvhd", "HD");
        LISTS.put("tvsd", "SD");
        LISTS.put("radio", "Radio");
    }

    private final Http http;
    private final String server;
    private final Map<String, String> headers;

    /**
     * @param server such as http://fritz.box, without a slash at the end
     */
    public FritzBoxSource(Http http, String server, Map<String, String> headers) {
        this.http = http;
        this.server = server;
        this.headers = headers;
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.LIVE);
    }

    public int load(CatalogSink sink, Task task) throws IOException {
        int skipped = 0, found = 0;
        IptvException first = null;
        for (Map.Entry<String, String> list : LISTS.entrySet()) {
            String address = server + "/dvb/m3u/" + list.getKey() + ".m3u";
            Group group = new Group(Group.Kind.CHANNEL, list.getKey(), list.getValue());
            try {
                skipped +=
                        new M3uSource(http, address, headers)
                                .load(new Grouped(sink, group), task);
                found++;
            } catch (IptvException failure) {
                task.check();
                // Not every device has all lists, and a list may be empty.
                if (first == null) first = failure;
            }
        }
        if (found == 0) throw first;
        return skipped;
    }

    /** Puts all channels into one group, which only exists if there are any. */
    private static final class Grouped implements CatalogSink {
        private final CatalogSink sink;
        private final Group group;
        private boolean announced;

        Grouped(CatalogSink sink, Group group) {
            this.sink = sink;
            this.group = group;
        }

        public void group(Group other) {}

        public void channel(Channel channel) throws IOException {
            if (!announced) sink.group(group);
            announced = true;
            sink.channel(
                    new Channel(
                            group.key() + "/" + channel.key(),
                            channel.name(),
                            List.of(group.key()),
                            channel.logo(),
                            channel.number(),
                            group.key().equals("radio"),
                            channel.guideId(),
                            channel.guideName(),
                            channel.shiftMinutes(),
                            null,
                            channel.streams()));
        }

        public void movie(Movie movie) {}

        public void series(Series series) {}

        public void episode(String seriesKey, Episode episode) {}

        public void guide(String address) {}
    }
}

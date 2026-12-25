package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.os.Looper;

import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

/** Sources, channels and servers of two devices with real databases. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class IptvSyncTest {
    private static final IptvFilter ALL = IptvFilter.of(IptvKind.CHANNEL);
    private static final char[] WORD = "ein langes Wort".toCharArray();
    private final Context context = RuntimeEnvironment.getApplication();
    private String file;
    private int writes;
    private long now = System.currentTimeMillis();
    private Device phone, tv;

    private final Syncer.Store cloud =
            new Syncer.Store() {
                public Syncer.Copy read() {
                    return file == null ? null : new Syncer.Copy(file, "" + writes);
                }

                public boolean write(String text, Syncer.Copy replaced) {
                    file = text;
                    writes++;
                    return true;
                }
            };

    private final class Device implements AutoCloseable {
        final IptvFixture tv;
        final NetworkServers servers;
        final SyncJournal journal;

        Device(String name, Context context) throws Exception {
            tv = new IptvFixture(context);
            servers = new NetworkServers(tv.database.getWritableDatabase(), tv.secrets);
            journal = new SyncJournal(name);
        }

        Syncer.Result sync() throws Exception {
            now += 1000;
            List<SyncPart> parts = List.of(new ServersSync(servers, () -> {}), tv.iptv.sync());
            Syncer.Result result = new Syncer(parts, () -> now).run(journal, cloud, WORD);
            shadowOf(Looper.getMainLooper()).idle();
            return result;
        }

        List<IptvSourceInfo> sources() {
            return tv.<List<IptvSourceInfo>>await(tv.iptv::sources);
        }

        IptvEntry entry(String name) {
            return tv.page(ALL.withHidden().search(name)).get(0);
        }

        void change(java.util.function.Consumer<IptvCustom> change) {
            tv.iptv.change(change, () -> {});
            shadowOf(Looper.getMainLooper()).idle();
        }

        List<String> group() {
            List<IptvList> lists =
                    tv.<List<IptvList>>await(r -> tv.iptv.lists(IptvLists::list, List.of(), r));
            return tv.names(ALL.list(lists.get(0).id()));
        }

        IptvProgress.State state(String name) {
            return tv.<IptvProgress.State>await(
                    r -> tv.iptv.progress(p -> p.of(entry(name), "x"), null, r));
        }

        void watch(String name, long position) {
            IptvEntry entry = entry(name);
            tv.iptv.progress(
                    p -> {
                        p.save(entry, "x", position, 100_000, now);
                        return true;
                    },
                    false,
                    done -> {});
        }

        public void close() {
            tv.close();
        }
    }

    @Before
    public void open() throws Exception {
        phone = new Device("phone", context);
        tv = new Device("tv", new OtherDevice(context));
        phone.tv.page(
                "/a",
                "#EXTM3U\n#EXTINF:-1,A\nhttp://h/1\n#EXTINF:-1,B\nhttp://h/2\n#EXTINF:-1,C\nhttp://h/3");
        phone.tv.add(IptvDraft.text("Nur hier", "#EXTM3U\n#EXTINF:-1,E\nhttp://h/5"));
        phone.tv.add(
                IptvDraft.address(
                        "Eins",
                        new IptvAccess(phone.tv.root + "/a", "", "", Map.of("Cookie", "topsecret"))));
    }

    @After
    public void close() {
        phone.close();
        tv.close();
    }

    private void both() throws Exception {
        phone.sync();
        tv.sync();
        phone.sync();
    }

    @Test
    public void channelsLookTheSameOnBothDevices() throws Exception {
        IptvEntry a = phone.entry("A"), b = phone.entry("B"), c = phone.entry("C");
        phone.change(
                custom -> {
                    custom.favorite(b, true);
                    custom.rename(a, "Mein Sender");
                    custom.renumber(a, 7);
                    custom.hide(c, true);
                    custom.reorder(List.of(b, a));
                });
        phone.tv.iptv.lists(
                lists -> {
                    lists.add(
                            lists.create("Abends"),
                            List.of(phone.entry("E"), b, a));
                    return true;
                },
                false,
                done -> {});
        phone.watch("Mein", 30_000);
        both();
        assertFalse(file.contains("topsecret"));

        assertEquals(List.of("Eins"), tv.sources().stream().map(IptvSourceInfo::name).toList());
        assertEquals(List.of("B", "Mein Sender"), tv.tv.names(ALL));
        assertEquals(List.of("B"), tv.tv.names(ALL.onlyFavorites()));
        assertEquals(7, tv.entry("Mein").number());
        assertEquals(List.of("B", "Mein Sender"), tv.group());
        assertEquals(30_000, tv.state("Mein").position());
        assertEquals(3, phone.group().size());
        int before = writes;
        assertEquals(new Syncer.Result(0, false), tv.sync());
        assertEquals(new Syncer.Result(0, false), phone.sync());
        assertEquals(before, writes);
    }

    @Test
    public void changesAndRemovalsGoBothWays() throws Exception {
        phone.change(custom -> custom.favorite(phone.entry("B"), true));
        both();
        tv.change(
                custom -> {
                    custom.favorite(tv.entry("B"), false);
                    custom.favorite(tv.entry("A"), true);
                });
        tv.watch("A", 40_000);
        tv.sync();
        phone.sync();
        assertEquals(List.of("A"), phone.tv.names(ALL.onlyFavorites()));
        assertEquals(40_000, phone.state("A").position());

        tv.tv.iptv.remove(tv.sources().get(0).id(), () -> {});
        shadowOf(Looper.getMainLooper()).idle();
        both();
        assertEquals(List.of("Nur hier"), phone.sources().stream().map(IptvSourceInfo::name).toList());
        assertTrue(tv.sources().isEmpty());
    }

    private void child(Device device) {
        Parental parental = device.tv.iptv.parental;
        parental.load(() -> {});
        parental.create("Kind", () -> {});
        shadowOf(Looper.getMainLooper()).idle();
        List<Profile> all =
                device.tv.<List<Profile>>await(r -> device.tv.iptv.profiles(Profiles::list, null, r));
        parental.activate(all.get(all.size() - 1), () -> {});
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void whatChildrenWatchStaysOnTheDevice() throws Exception {
        phone.change(custom -> custom.favorite(phone.entry("B"), true));
        phone.watch("B", 20_000);
        both();
        child(tv);
        tv.change(custom -> custom.favorite(tv.entry("C"), true));
        tv.watch("B", 70_000);
        phone.change(custom -> custom.favorite(phone.entry("A"), true));
        both();
        assertEquals(List.of("A", "B"), phone.tv.names(ALL.onlyFavorites()));
        assertEquals(20_000, phone.state("B").position());
        assertEquals("Favourites of the child", List.of("C"), tv.tv.names(ALL.onlyFavorites()));
        assertEquals(70_000, tv.state("B").position());
        tv.tv.iptv.parental.activate(
                tv.tv.<List<Profile>>await(r -> tv.tv.iptv.profiles(Profiles::list, null, r)).get(0),
                () -> {});
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of("A", "B"), tv.tv.names(ALL.onlyFavorites()));
        assertEquals(20_000, tv.state("B").position());
    }

    @Test
    public void unreadableLoginDoesNotRemoveTheSourceElsewhere() throws Exception {
        both();
        phone.tv.iptv.sources(
                sources -> phone.tv.secrets.remove("iptv/" + sources.get(1).id()));
        shadowOf(Looper.getMainLooper()).idle();
        both();
        assertEquals(1, tv.sources().size());
    }

    @Test
    public void serversAreJoinedInsteadOfDoubled() throws Exception {
        Login login = new Login("anna", "topsecret");
        phone.servers.save(new Server(5, ServerKind.WEBDAV, "NAS", "https://nas.example/dav"), login);
        phone.servers.save(new Server(6, ServerKind.SMB, "Filme", "smb://nas/filme"), login);
        phone.sync();
        assertFalse(file.contains("topsecret"));
        tv.servers.save(new Server(9, ServerKind.WEBDAV, "Mein NAS", "https://nas.example/dav"), login);
        Map<Long, Long> joined =
                new ServersSync(tv.servers, () -> {})
                        .join(Syncer.peek(cloud.read(), WORD), Set.of());
        assertEquals(Map.of(9L, 5L), joined);
        both();
        assertEquals(List.of("Filme", "NAS"), tv.servers.list().stream().map(Server::name).toList());
        assertEquals(login, tv.servers.login(6));
        tv.servers.remove(6);
        both();
        assertEquals(1, phone.servers.list().size());
    }
}

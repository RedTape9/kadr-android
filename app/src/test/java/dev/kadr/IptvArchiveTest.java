package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.os.Looper;

import dev.kadr.iptv.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class IptvArchiveTest {
    private static final IptvFilter ALL = IptvFilter.of(IptvKind.CHANNEL);
    private final Context context = RuntimeEnvironment.getApplication();
    private IptvFixture tv;

    @Before
    public void open() throws Exception {
        tv = new IptvFixture(context);
        tv.page("/a", "#EXTM3U\n#EXTINF:-1,A\nhttp://h/1\n#EXTINF:-1,B\nhttp://h/2\n#EXTINF:-1,C\nhttp://h/3");
        tv.page("/b", "#EXTM3U\n#EXTINF:-1,D\nhttp://h/4");
        add(IptvDraft.address("Eins", new IptvAccess(tv.root + "/a", "", "", Map.of("Cookie", "geheim"))));
        add(IptvDraft.address("Zwei", new IptvAccess(tv.root + "/b")));
        add(IptvDraft.text("Text", "#EXTM3U\n#EXTINF:-1,E\nhttp://h/5"));
    }

    @After
    public void close() {
        tv.close();
    }

    private void add(IptvDraft draft) {
        tv.iptv.add(draft, new SourcesActivity.Silent<>());
        settle();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private IptvEntry entry(String name) {
        return tv.page(ALL.withHidden().search(name)).get(0);
    }

    private void customize() {
        IptvEntry a = entry("A"), b = entry("B"), c = entry("C"), d = entry("D");
        tv.iptv.change(
                custom -> {
                    custom.favorite(b, true);
                    custom.rename(a, "Mein Sender");
                    custom.renumber(a, 7);
                    custom.hide(c, true);
                },
                () -> {});
        tv.iptv.lists(
                lists -> {
                    lists.add(lists.create("Abends"), List.of(d, b));
                    return true;
                },
                false,
                done -> {});
        tv.iptv.changeOptions(
                b.source(),
                new IptvOptions(12, true, 30, 0, 0, "http://10.0.0.1:4022", "", false),
                () -> {});
        settle();
    }

    private String save(String password) {
        IptvArchive.Content content = tv.<IptvArchive.Content>await(tv.iptv::archive);
        return Backup.collect(List.of(new IptvBackup(tv.iptv, content)), 1)
                .write(password == null ? null : password.toCharArray());
    }

    private void restore(String text, String password, boolean replace) throws Exception {
        Backup backup = Backup.read(text);
        if (password != null) backup.unlock(password.toCharArray());
        BackupPart part = new IptvBackup(tv.iptv, null);
        assertEquals(2, backup.count(part));
        backup.restore(part, replace);
        settle();
    }

    private List<IptvSourceInfo> sources() {
        return tv.<List<IptvSourceInfo>>await(tv.iptv::sources);
    }

    private void removeAll() {
        for (IptvSourceInfo source : sources()) tv.iptv.remove(source.id(), () -> {});
        settle();
        assertTrue(sources().isEmpty());
    }

    private void complete() {
        assertEquals(List.of("Mein Sender", "B", "D"), tv.names(ALL));
        assertEquals(List.of("B"), tv.names(ALL.onlyFavorites()));
        assertEquals(7, entry("Mein").number());
        IptvList list = tv.<List<IptvList>>await(r -> tv.iptv.lists(IptvLists::list, List.of(), r)).get(0);
        assertEquals("Abends", list.name());
        assertEquals(List.of("D", "B"), tv.names(ALL.list(list.id())));
    }

    @Test
    public void sourcesReturnWithFavoritesAndLogins() throws Exception {
        customize();
        String text = save("langes Passwort");
        for (String secret : List.of("geheim", tv.root, "10.0.0.1"))
            assertFalse(secret, text.contains(secret));
        removeAll();
        restore(text, "langes Passwort", false);
        assertEquals(List.of("Eins", "Zwei"), sources().stream().map(IptvSourceInfo::name).toList());
        complete();
        assertEquals("http://10.0.0.1:4022", sources().get(0).options().udpxy());
        assertEquals(12, sources().get(0).options().refreshHours());
        IptvAccess access = tv.<IptvAccess>await(r -> tv.iptv.access(sources().get(0).id(), r));
        assertEquals(Map.of("Cookie", "geheim"), access.headers());
        restore(text, "langes Passwort", true);
        assertEquals(2, sources().size());
        complete();
    }

    @Test
    public void mergingKeepsWhatWasChangedSince() throws Exception {
        customize();
        String text = save("langes Passwort");
        IptvEntry a = entry("Mein"), b = entry("B");
        tv.iptv.change(
                custom -> {
                    custom.rename(a, "Neu");
                    custom.favorite(b, false);
                },
                () -> {});
        settle();
        restore(text, "langes Passwort", false);
        assertEquals(3, sources().size());
        assertEquals(List.of("Neu", "B", "D", "E"), tv.names(ALL));
        assertEquals(List.of("B"), tv.names(ALL.onlyFavorites()));
    }

    @Test
    public void withoutPasswordTheLoginHasToBeEnteredAgain() throws Exception {
        customize();
        String text = save(null);
        assertFalse(text.contains("geheim") || text.contains(tv.root));
        removeAll();
        restore(text, null, false);
        IptvSourceInfo first = sources().get(0);
        assertEquals(IptvException.Reason.UNAUTHORIZED, first.failure());
        assertNull(tv.<IptvAccess>await(r -> tv.iptv.access(first.id(), r)));
        tv.iptv.changeAccess(first.id(), new IptvAccess(tv.root + "/a"), () -> {});
        tv.iptv.update(first.id(), new SourcesActivity.Silent<>());
        settle();
        assertEquals(List.of("Mein Sender", "B"), tv.names(ALL));
        assertEquals(List.of("B"), tv.names(ALL.onlyFavorites()));
    }

    @Test
    public void ownGuidesReturnAndForeignFilesDoNot() throws Exception {
        String login = "{\"sources\":{\"1\":{\"address\":\"%s\"}},\"guides\":{\"4\":{\"address\":\"%s\"}}}";
        Object open =
                Json.read(
                        "{\"sources\":[{\"id\":1,\"type\":\"M3U_FILE\",\"name\":\"X\"},7,"
                                + "{\"id\":2,\"type\":\"NEW\"}],\"guides\":[{\"id\":4,\"name\":\"G\"}],"
                                + "\"lists\":[{\"name\":\"L\",\"items\":[{\"source\":9},{}]}]}");
        for (String bad : List.of("file:///etc/hosts", "content://" + context.getPackageName() + ".x/1")) {
            removeAll();
            tv.iptv.restore(open, Json.read(String.format(login, bad, bad)), false);
            settle();
            assertNull(tv.<IptvAccess>await(r -> tv.iptv.access(sources().get(0).id(), r)));
            assertTrue(tv.<List<GuideInfo>>await(r -> tv.iptv.guides(IptvGuides::list, null, r)).isEmpty());
        }
        tv.iptv.restore(open, Json.read(String.format(login, "content://o/1", tv.root + "/g")), true);
        settle();
        assertEquals("content://o/1", tv.<IptvAccess>await(r -> tv.iptv.access(sources().get(0).id(), r)).address());
        assertEquals("G", tv.<List<GuideInfo>>await(r -> tv.iptv.guides(IptvGuides::list, null, r)).get(0).name());
    }
}

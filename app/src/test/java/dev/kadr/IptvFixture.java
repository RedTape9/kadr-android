package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import dev.kadr.iptv.*;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

/** {@link Iptv} without threads, with a local server and readable secrets. */
final class IptvFixture implements AutoCloseable {
    final MemorySecrets secrets = new MemorySecrets();
    final Database database;
    final Settings settings;
    final Iptv iptv;
    final PageServer server = new PageServer();
    final Map<String, java.util.function.Function<String, String>> pages = server.pages;
    final String root = server.root;

    IptvFixture(Context context) throws IOException {
        this(context, new Settings(new PreferenceStore(context)));
    }

    IptvFixture(Context context, Settings settings) throws IOException {
        this.settings = settings;
        database = new Database(context, () -> new Contents(List.of(), Map.of()));
        iptv =
                new Iptv(
                        context,
                        settings,
                        database,
                        secrets,
                        new Http(2000, 5000),
                        Runnable::run,
                        Runnable::run,
                        Runnable::run);
    }

    void page(String path, String text) {
        server.page(path, text);
    }

    /** What a callback has received. */
    <T> T await(Consumer<Consumer<T>> call) {
        List<T> result = new ArrayList<>();
        call.accept(result::add);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Callbacks", 1, result.size());
        return result.get(0);
    }

    static <T> IptvListener<T> listener(Consumer<Object> result) {
        return new IptvListener<>() {
            public void done(T value) {
                result.accept(value);
            }

            public void failed(IptvException failure) {
                result.accept(failure.reason());
            }
        };
    }

    /** An {@link IptvResult} or the reason of the failure. */
    Object add(IptvDraft draft) {
        return this.<Object>await(result -> iptv.add(draft, listener(result)));
    }

    Object update(long source) {
        return this.<Object>await(result -> iptv.update(source, listener(result)));
    }

    List<IptvEntry> page(IptvFilter filter) {
        return this.<List<IptvEntry>>await(
                result -> iptv.read(c -> c.page(filter, 0, 100), null, result));
    }

    List<String> names(IptvFilter filter) {
        return page(filter).stream().map(IptvEntry::name).toList();
    }

    public void close() {
        server.close();
        database.close();
    }
}

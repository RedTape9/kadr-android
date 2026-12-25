package dev.kadr;

import static org.junit.Assert.*;

import android.app.Application;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.IOException;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class IptvProgressTest {
    private IptvFixture fixture;
    private IptvProgress progress;

    @Before
    public void open() throws IOException {
        fixture = new IptvFixture(RuntimeEnvironment.getApplication());
        fixture.add(
                IptvDraft.text(
                        "TV",
                        "#EXTM3U\n#EXTINF:-1,Film 1\nhttp://h/movie/1.mp4\n"
                                + "#EXTINF:-1,Film 2\nhttp://h/movie/2.mp4\n"));
        progress = new IptvProgress(fixture.database.getWritableDatabase());
    }

    @After
    public void close() {
        fixture.close();
    }

    private IptvEntry film() {
        return fixture.page(IptvFilter.of(IptvKind.MOVIE)).get(0);
    }

    @Test
    public void positionIsKeptUntilTheEnd() {
        progress.save(film(), "", 5_000, 100_000, 1);
        assertEquals("Just a look", IptvProgress.State.NONE, progress.of(film(), ""));
        progress.save(film(), "", 50_000, 100_000, 2);
        assertEquals(50, progress.of(film(), "").share());
        assertFalse(progress.of(film(), "").finished());
        progress.save(film(), "", 96_000, 100_000, 3);
        assertTrue(progress.of(film(), "").finished());
        assertEquals(0, progress.of(film(), "").position());
        progress.save(film(), "", 20_000, 100_000, 4);
        assertTrue("Watched again", progress.of(film(), "").finished());
        assertEquals(20_000, progress.of(film(), "").position());
        assertEquals(1, progress.of(film()).size());
    }

    @Test
    public void userDecidesWhatIsFinished() {
        progress.finish(film(), "", true, 1);
        assertTrue(progress.of(film(), "").finished());
        progress.finish(film(), "", false, 2);
        assertEquals(IptvProgress.State.NONE, progress.of(film(), ""));
    }

    @Test
    public void updateKeepsItAndRemovalDeletesIt() {
        progress.save(film(), "", 50_000, 100_000, 2);
        long source = film().source();
        fixture.<Boolean>await(done -> fixture.iptv.remove(source, () -> done.accept(true)));
        assertEquals(
                0,
                android.database.DatabaseUtils.queryNumEntries(
                        fixture.database.getReadableDatabase(), "iptv_progress"));
    }
}

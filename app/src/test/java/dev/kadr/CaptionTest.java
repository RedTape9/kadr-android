package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.annotation.Config;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CaptionTest {
    private static final String FILM = "Filme/Film.mkv", GERMAN = "Filme/Film.de.srt", ENGLISH = "Filme/Film.en.srt";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private FakeDocuments documents;
    private FakeVideoEngine engine;
    private List<Track> sounds = List.of(track(Track.Kind.AUDIO, 1, "eng"));
    private List<Track> inside = List.of();
    private ServiceController<PlaybackService> services;
    private ActivityController<PlayerActivity> player;
    private PlaybackService service;
    private PlayerActivity screen;

    private static Track track(Track.Kind kind, int id, String language) {
        return new Track(kind, id, "Track " + id, language, "", 0, 0, 0, 0, 0, 0);
    }

    @Before
    public void prepare() {
        Startup.finish(app);
        app.open(Runnable::run);
        Startup.finish(app);
        app.sync = new FolderSync(app, Runnable::run, Runnable::run);
        app.engines =
                (context, listener) -> {
                    engine = new FakeVideoEngine(listener);
                    engine.tracks.clear();
                    engine.tracks.addAll(sounds);
                    engine.tracks.addAll(inside);
                    return engine;
                };
        documents = FakeDocuments.install(FILM, GERMAN, ENGLISH);
        content(GERMAN, "Größe");
        content(ENGLISH, "Size");
        app.sync.add(FakeDocuments.TREE, added -> {});
        Views.idle();
    }

    private void content(String file, String text) {
        byte[] data = ("1\n00:00:01,000 --> 00:00:05,000\n" + text).getBytes(Charset.forName("windows-1252"));
        shadowOf(app.getContentResolver())
                .registerInputStreamSupplier(
                        Uri.parse(FakeDocuments.uri(file)), () -> new ByteArrayInputStream(data));
    }

    private void play() {
        services = Robolectric.buildService(PlaybackService.class).create();
        service = services.get();
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        String uri = FakeDocuments.uri(FILM);
        app.queue = List.of(uri);
        player =
                Robolectric.buildActivity(
                                PlayerActivity.class,
                                new Intent(app, PlayerActivity.class).setData(Uri.parse(uri)))
                        .setup();
        screen = player.get();
        pass(400);
        pass(400);
        pass(400);
    }

    private void pass(long milliseconds) {
        engine.advance(milliseconds);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
        engine.advance(0);
    }

    private void stop() {
        player.pause().stop().destroy();
        services.destroy();
        Views.idle();
    }

    private String text(int slot) {
        List<Cue> cues = service.captions.now(slot);
        return cues.isEmpty() ? "" : cues.get(0).text();
    }

    private void pick(String row) {
        var rows = Views.dialog().getListView().getAdapter();
        List<String> all = new ArrayList<>();
        for (int i = 0; i < rows.getCount(); i++) {
            all.add(rows.getItem(i).toString());
            if (!all.get(i).startsWith(row)) continue;
            Views.choose(i);
            return;
        }
        fail(row + " is not in " + all);
    }

    private void menu() {
        Views.row(screen.getWindow().getDecorView(), screen.getString(R.string.subtitles)).performClick();
        Views.idle();
    }

    @Test
    @Config(qualifiers = "de")
    public void subtitlesBesideTheVideoAppearForForeignSound() {
        play();
        Views.until(() -> !text(CaptionDeck.FIRST).isEmpty());
        assertEquals("Größe", text(CaptionDeck.FIRST));
        assertEquals("", text(CaptionDeck.SECOND));
        assertFalse(service.captions.deck.decided());
    }

    @Test
    @Config(qualifiers = "en")
    public void nothingAppearsForSoundThatIsUnderstood() {
        play();
        pass(1000);
        assertNull(service.captions.deck.source(CaptionDeck.FIRST));
        assertEquals(Track.NONE, engine.selected(Track.Kind.SUBTITLE));
    }

    @Test
    public void preferredSoundAndTracksInsideTheVideoAreSelected() {
        sounds = List.of(track(Track.Kind.AUDIO, 1, "eng"), track(Track.Kind.AUDIO, 2, "jpn"));
        inside = List.of(track(Track.Kind.SUBTITLE, 5, "fre"), track(Track.Kind.SUBTITLE, 6, "spa"));
        app.settings.set(CaptionPreferences.AUDIO_LANGUAGES, "ja");
        app.settings.set(CaptionPreferences.LANGUAGES, "es,fr");
        play();
        assertEquals(2, engine.selected(Track.Kind.AUDIO));
        assertEquals(6, engine.selected(Track.Kind.SUBTITLE));
    }

    @Test
    @Config(qualifiers = "en")
    public void twoSubtitlesAndTheirTimingAreRemembered() {
        play();
        menu();
        pick("Film.de.srt");
        menu();
        pick(screen.getString(R.string.captions_second));
        pick("Film.en.srt");
        Views.until(() -> !text(CaptionDeck.FIRST).isEmpty() && !text(CaptionDeck.SECOND).isEmpty());
        assertEquals("Size", text(CaptionDeck.SECOND));
        int loads = engine.loaded.size();
        service.captions.timing(CaptionDeck.SECOND, Timing.NONE.withDelay(60_000));
        assertEquals("", text(CaptionDeck.SECOND));
        assertEquals("Größe", text(CaptionDeck.FIRST));
        assertEquals("Nothing was opened again", loads, engine.loaded.size());
        stop();
        app.open(Runnable::run);
        Startup.finish(app);
        app.sync = new FolderSync(app, Runnable::run, Runnable::run);
        play();
        Views.until(() -> !text(CaptionDeck.FIRST).isEmpty());
        assertEquals("Film.en.srt", service.captions.deck.source(CaptionDeck.SECOND).name());
        assertEquals(60_000, service.captions.timing(CaptionDeck.SECOND).delay());
    }

    @Test
    @Config(qualifiers = "en")
    public void turningOffIsRespectedNextTime() {
        app.settings.set(CaptionPreferences.MODE, TrackRule.Mode.ALWAYS);
        play();
        assertNotNull(service.captions.deck.source(CaptionDeck.FIRST));
        menu();
        pick(screen.getString(R.string.turn_off));
        assertNull(service.captions.deck.source(CaptionDeck.FIRST));
        stop();
        play();
        assertNull(service.captions.deck.source(CaptionDeck.FIRST));
    }

    @Test
    @Config(qualifiers = "en")
    public void aPickedFileIsCopiedAndGoesWithTheVideo() throws Exception {
        play();
        Uri picked = Uri.parse("content://files/other.srt");
        shadowOf(app.getContentResolver())
                .registerInputStream(
                        picked,
                        new ByteArrayInputStream("1\n00:00:01,000 --> 00:00:09,000\nMine".getBytes(StandardCharsets.UTF_8)));
        menu();
        pick(screen.getString(R.string.subtitles_open));
        shadowOf(screen)
                .receiveResult(
                        shadowOf(screen).getNextStartedActivityForResult().intent,
                        Activity.RESULT_OK,
                        new Intent().setData(picked));
        Views.until(() -> text(CaptionDeck.FIRST).equals("Mine"));
        File folder = new File(app.getFilesDir(), "subtitles");
        assertEquals(1, folder.list().length);
        assertTrue("The engine has nothing to do with it", engine.selected(Track.Kind.SUBTITLE) == Track.NONE);
        app.forget(FakeDocuments.uri(FILM));
        assertEquals(0, folder.list().length);
    }

    @Test
    public void onlyFilesOfTheAppCanBeReadByPath() throws Exception {
        for (String address : List.of("file:///etc/passwd", Uri.fromFile(app.getDatabasePath("kadr.db")).toString(), Uri.fromFile(new File(app.getFilesDir(), "subtitles/../../databases/kadr.db")).toString()))
            try {
                CaptionFiles.read(app, address);
                fail(address);
            } catch (IOException expected) {
                assertEquals("Foreign file", expected.getMessage());
            }
    }

    @Test
    public void timingIsSetToTheHundredthOnTheRunningVideo() {
        play();
        service.captions.choose(CaptionDeck.FIRST, service.captions.deck.sources().get(0));
        menu();
        pick(screen.getString(R.string.captions_sync));
        assertTrue(screen.panel.open());
        View root = screen.getWindow().getDecorView();
        android.widget.SeekBar fine = (android.widget.SeekBar) Views.all(root, screen.getString(R.string.captions_shift_fine)).stream().filter(v -> v instanceof android.widget.SeekBar).findFirst().get();
        fine.requestFocus();
        fine.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(10, service.captions.timing(CaptionDeck.FIRST).delay());
        Views.row(root, screen.getString(R.string.captions_rate)).performClick();
        Views.choose(1);
        assertEquals(Timing.Rate.FILM_TO_PAL, service.captions.timing(CaptionDeck.FIRST).rate());
        assertEquals(10, service.captions.timing(CaptionDeck.FIRST).delay());
        screen.onBackPressed();
        assertFalse(screen.panel.open());
        assertFalse(screen.isFinishing());
    }

    private void style() {
        menu();
        pick(screen.getString(R.string.captions_style));
    }

    @Test
    public void theLookIsSeenAtOnceWithoutOpeningTheVideoAgain() {
        play();
        service.captions.choose(CaptionDeck.FIRST, service.captions.deck.sources().get(0));
        Views.until(() -> !text(CaptionDeck.FIRST).isEmpty());
        int loads = engine.loaded.size();
        style();
        View root = screen.getWindow().getDecorView();
        Views.row(root, screen.getString(R.string.captions_color)).performClick();
        Views.choose(1);
        Views.row(root, screen.getString(R.string.captions_bold)).performClick();
        screen.onBackPressed();
        CaptionStyle now = CaptionStyle.of(app.settings);
        assertEquals(0xffff00, now.color());
        assertTrue(now.bold());
        assertEquals("The engine learns it for the next video", now, engine.captions);
        assertEquals(loads, engine.loaded.size());
    }

    @Test
    public void tracksInsideTheVideoAreOpenedAgainAtTheirPosition() {
        inside = List.of(track(Track.Kind.SUBTITLE, 5, "ger"));
        play();
        service.captions.choose(5);
        engine.time = 30_000;
        pass(400);
        int loads = engine.loaded.size();
        style();
        assertEquals("A sample stands in", screen.getString(R.string.captions_sample), screen.subtitles.text());
        app.settings.set(CaptionStyle.SIZE, 150);
        screen.onBackPressed();
        assertEquals(loads + 1, engine.loaded.size());
        assertEquals(30_400, engine.offsets.get(loads), 400);
        assertEquals(150, engine.captions.size());
        assertEquals("", screen.subtitles.text());
    }

    private void touch(int action, float y) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 100, y, 0);
        screen.subtitles.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test
    public void textIsDraggedAnywhereOnTheScreen() {
        play();
        View view = screen.subtitles;
        view.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 400, 1000);
        style();
        Views.row(screen.getWindow().getDecorView(), screen.getString(R.string.captions_drag)).performClick();
        assertTrue(screen.subtitles.moving());
        assertFalse(screen.panel.open());
        touch(MotionEvent.ACTION_DOWN, 500);
        touch(MotionEvent.ACTION_MOVE, 990);
        touch(MotionEvent.ACTION_UP, 990);
        assertTrue("Into the black bar", app.settings.get(CaptionStyle.HEIGHT) >= 99);
        assertTrue(screen.subtitles.moving());
        touch(MotionEvent.ACTION_DOWN, 300);
        touch(MotionEvent.ACTION_UP, 300);
        assertFalse(screen.subtitles.moving());
        assertFalse("Touches reach the video again", screen.subtitles.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 1, 1, 0)));
    }

    @Test
    public void styledFilesAreDrawnByTheEngineOrTakeTheOwnLook() throws Exception {
        play();
        byte[] data = "[Events]\nFormat: Start, End, Text\nDialogue: 0:00:00.00,0:00:50.00,{\\i1}Ja".getBytes(StandardCharsets.UTF_8);
        CaptionDeck.Source file = CaptionFiles.keep(app, "x.ass", "", data);
        service.captions.add(service.captions.video(), file);
        Views.until(() -> engine.selected(Track.Kind.SUBTITLE) != Track.NONE);
        assertTrue(service.captions.drawn());
        assertEquals("", text(CaptionDeck.FIRST));
        app.settings.set(CaptionPreferences.ORIGINAL, false);
        Views.until(() -> text(CaptionDeck.FIRST).equals("Ja"));
        assertEquals(Track.NONE, engine.selected(Track.Kind.SUBTITLE));
        app.settings.set(CaptionPreferences.ORIGINAL, true);
        Views.until(() -> service.captions.drawn());
    }

    @Test
    public void theEncodingCanBeForced() {
        play();
        service.captions.choose(CaptionDeck.FIRST, service.captions.deck.sources().get(0));
        Views.until(() -> text(CaptionDeck.FIRST).equals("Größe"));
        app.settings.set(CaptionPreferences.ENCODING, "windows-1251");
        service.captions.restyle(true);
        Views.until(() -> !text(CaptionDeck.FIRST).isEmpty() && !text(CaptionDeck.FIRST).equals("Größe"));
        assertEquals("windows-1251", engine.encoding);
    }

    @Test
    public void damagedFontsAreRefused() {
        assertNull(CaptionStyles.own(app, "file:../../x"));
        assertNull(CaptionStyles.own(app, "file:none"));
        app.settings.set(CaptionStyle.FONT, "file:none");
        play();
        screen.subtitles.sample("a");
        assertEquals("a", screen.subtitles.text());
    }

    @Test
    public void nothingAboutPrivateVideosIsRemembered() {
        app.privacy = new Privacy(app, new MemorySecrets());
        app.privacy.load();
        app.privacy.videos.add(
                PrivateVideos.Entry.hidden("1", FakeDocuments.uri(FILM), "Film", 5));
        app.privacy.unlock();
        play();
        assertFalse(service.captions.remembers());
        service.captions.choose(CaptionDeck.FIRST, null);
        app.captions.open("other", List.of(), true);
        app.captions.open(FakeDocuments.uri(FILM), List.of(), true);
        assertFalse(app.captions.decided());
    }

    /** A real file: German text and English signs in SubStation Alpha. */
    private void container() throws IOException {
        File file = new File(app.getCacheDir(), "film.mkv");
        try (InputStream in = FakeEngine.class.getResourceAsStream("/text.mkv")) {
            Files.write(file.toPath(), in.readAllBytes());
        }
        documents.contents.put(FILM, file);
        inside = List.of(track(Track.Kind.SUBTITLE, 4, "ger"), track(Track.Kind.SUBTITLE, 5, "eng"));
    }

    private List<String> names() {
        return service.captions.deck.sources().stream().map(CaptionDeck.Source::name).toList();
    }

    private CaptionDeck.Source inside(int index) {
        return service.captions.deck.sources().stream()
                .filter(source -> InsideTracks.index(source) == index)
                .findFirst()
                .orElseThrow();
    }

    @Test
    @Config(qualifiers = "de")
    public void twoTextTracksInsideTheVideoRunAtOnceInTheOwnLook() throws Exception {
        container();
        app.settings.set(CaptionPreferences.ORIGINAL, false);
        play();
        Views.until(() -> service.captions.deck.sources().size() == 4);
        engine.time = 1500;
        Views.until(
                () -> {
                    service.captions.playing();
                    return text(CaptionDeck.FIRST).startsWith("Hallo") || text(CaptionDeck.FIRST).startsWith("Gr");
                });
        service.captions.choose(CaptionDeck.FIRST, inside(0));
        service.captions.choose(CaptionDeck.SECOND, inside(1));
        Views.until(() -> text(CaptionDeck.SECOND).equals("Hello Größe"));
        assertEquals("Hallo Größe", text(CaptionDeck.FIRST));
        assertEquals("The engine shows none of them", Track.NONE, engine.selected(Track.Kind.SUBTITLE));
        menu();
        var rows = Views.dialog().getListView().getAdapter();
        long german = 0;
        for (int i = 0; i < rows.getCount(); i++) if (rows.getItem(i).toString().contains("Deutsch")) german++;
        assertEquals("Offered once", 1, german);
        stop();
        play();
        Views.until(() -> text(CaptionDeck.SECOND).isEmpty() == false || service.captions.deck.source(CaptionDeck.SECOND) != null);
        assertEquals(1, InsideTracks.index(service.captions.deck.source(CaptionDeck.SECOND)));
    }

    @Test
    public void originalStyleInsideTheVideoStaysWithTheEngine() throws Exception {
        container();
        play();
        Views.until(() -> names().size() == 4);
        service.captions.choose(CaptionDeck.FIRST, inside(1));
        assertEquals(5, engine.selected(Track.Kind.SUBTITLE));
        assertTrue(service.captions.shows(inside(1)));
        app.settings.set(CaptionPreferences.ORIGINAL, false);
        engine.time = 1500;
        Views.until(() -> text(CaptionDeck.FIRST).equals("Hello Größe"));
        assertEquals(Track.NONE, engine.selected(Track.Kind.SUBTITLE));
    }

    @Test
    public void tracksThatDoNotMatchAreLeftToTheEngine() throws Exception {
        container();
        inside = List.of(track(Track.Kind.SUBTITLE, 4, "fre"), track(Track.Kind.SUBTITLE, 5, "eng"));
        play();
        for (int i = 0; i < 25; i++) pass(250);
        assertEquals(2, names().size());
        assertFalse(service.captions.covers(4));
    }
}

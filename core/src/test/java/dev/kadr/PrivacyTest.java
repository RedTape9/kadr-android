package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;

public class PrivacyTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final byte[] key = SealedFile.newKey();

    private static byte[] film(int size) {
        byte[] data = new byte[size];
        new Random(size).nextBytes(data);
        return data;
    }

    private Path seal(byte[] data) throws IOException {
        Path file = folder.newFile().toPath();
        try (OutputStream out = Files.newOutputStream(file)) {
            byte[] sum = SealedFile.write(new ByteArrayInputStream(data), out, key, bytes -> {});
            assertArrayEquals(sum, SealedFile.sum(new ByteArrayInputStream(data)));
        }
        return file;
    }

    private byte[] read(Path file, byte[] key) throws IOException {
        try (SealedFile sealed = new SealedFile(FileChannel.open(file), key)) {
            byte[] result = new byte[(int) sealed.length()];
            int done = 0;
            while (done < result.length)
                done += sealed.read(done, result, done, Math.min(100_000, result.length - done));
            assertEquals(0, sealed.read(result.length, new byte[5], 0, 5));
            return result;
        }
    }

    @Test
    public void everySizeComesBack() throws IOException {
        int chunk = SealedFile.CHUNK;
        for (int size : new int[] {0, 1, chunk - 1, chunk, chunk + 1, 3 * chunk, 3 * chunk + 77})
            assertArrayEquals("" + size, film(size), read(seal(film(size)), key));
    }

    @Test
    public void anyPlaceCanBeRead() throws IOException {
        byte[] data = film(5 * SealedFile.CHUNK + 1234);
        Random random = new Random(1);
        try (SealedFile sealed = new SealedFile(FileChannel.open(seal(data)), key)) {
            for (int i = 0; i < 300; i++) {
                int from = random.nextInt(data.length), size = 1 + random.nextInt(9000);
                byte[] part = new byte[size];
                int count = 0, more;
                while (count < size
                        && (more = sealed.read(from + count, part, count, size - count)) > 0)
                    count += more;
                assertEquals(Math.min(size, data.length - from), count);
                assertArrayEquals(
                        Arrays.copyOfRange(data, from, from + count), Arrays.copyOf(part, count));
            }
        }
    }

    @Test
    public void nothingOfTheFilmIsVisible() throws IOException {
        byte[] data = new byte[200_000];
        byte[] first = Files.readAllBytes(seal(data));
        assertTrue(first.length > data.length);
        int zeros = 0;
        for (byte value : first) if (value == 0) zeros++;
        assertTrue("" + zeros, zeros < 3000);
    }

    private void assertRefused(Path file, byte[] key) {
        assertThrows(IOException.class, () -> read(file, key));
    }

    @Test
    public void changesAreNoticed() throws IOException {
        byte[] data = film(3 * SealedFile.CHUNK + 9);
        Path file = seal(data);
        assertRefused(file, SealedFile.newKey());
        byte[] sealed = Files.readAllBytes(file);
        for (int place : new int[] {0, 6, 100, sealed.length - 1}) {
            byte[] changed = sealed.clone();
            changed[place] ^= 1;
            Files.write(file, changed);
            assertRefused(file, key);
        }
        int block = SealedFile.CHUNK + 16;
        int header = sealed.length - 3 * block - 9 - 16;
        Files.write(file, Arrays.copyOf(sealed, header + 2 * block));
        assertRefused(file, key);
        byte[] swapped = sealed.clone();
        System.arraycopy(sealed, header, swapped, header + block, block);
        System.arraycopy(sealed, header + block, swapped, header, block);
        Files.write(file, swapped);
        assertRefused(file, key);
        Files.write(file, new byte[3]);
        assertRefused(file, key);
    }

    private static final class Memory implements PrivateVideos.Store {
        String text;
        boolean broken;

        public String read() throws IOException {
            if (broken) throw new IOException();
            return text;
        }

        public void write(String value) {
            text = value;
        }
    }

    private final Memory memory = new Memory();

    @Test
    public void entriesSurviveARestart() throws IOException {
        PrivateVideos videos = new PrivateVideos(memory);
        videos.load();
        videos.add(PrivateVideos.Entry.hidden("1", "content://a", "Über \"uns\"", 5));
        videos.add(PrivateVideos.Entry.sealed("2", "content://b", "Film", 9, key));
        PrivateVideos later = new PrivateVideos(memory);
        assertFalse(later.ready());
        later.load();
        assertTrue(later.ready());
        assertEquals(2, later.all().size());
        assertFalse(later.get("1").sealed());
        assertTrue(later.get("2").sealed());
        assertArrayEquals(key, later.get("2").key());
        assertEquals("Über \"uns\"", later.get("1").title());
        assertTrue(later.excludes("content://a"));
        assertTrue("the original stays out of the library as well", later.excludes("content://b"));
        assertFalse(later.excludes("content://c"));
        later.remove("1");
        assertFalse(later.excludes("content://a"));
        later.load();
        assertEquals(1, later.all().size());
    }

    @Test
    public void unreadableListsAreNeverOverwritten() throws IOException {
        PrivateVideos videos = new PrivateVideos(memory);
        videos.load();
        videos.add(PrivateVideos.Entry.hidden("1", "content://a", "A", 5));
        String before = memory.text;
        memory.broken = true;
        PrivateVideos later = new PrivateVideos(memory);
        assertThrows(IOException.class, later::load);
        assertFalse(later.ready());
        assertThrows(
                IllegalStateException.class,
                () -> later.add(PrivateVideos.Entry.hidden("2", "content://b", "B", 5)));
        memory.broken = false;
        memory.text = "{damaged";
        assertThrows(IOException.class, later::load);
        memory.text = before;
        later.load();
        assertEquals(1, later.all().size());
    }

    @Test
    public void libraryLeavesOutWhatIsPrivate() {
        Library library = new MemoryStore().open();
        library.add("a", "A");
        library.exclude(uri -> uri.equals("b"));
        library.addAll(Map.of("b", "B", "c", "C"));
        library.restore(List.of(new Video("b", "B", 0, 0, false, List.of(), 0)));
        assertNull(library.get("b"));
        assertNotNull(library.get("c"));
    }

    @Test
    public void appLocksAfterAWhileInTheBackground() {
        LockTimer lock = new LockTimer();
        assertTrue("a fresh start is locked", lock.locked());
        lock.unlock();
        lock.shown(1000, 30_000);
        lock.hidden(2000);
        lock.shown(20_000, 30_000);
        assertFalse(lock.locked());
        lock.hidden(30_000);
        lock.shown(60_000, 30_000);
        assertTrue(lock.locked());
        lock.unlock();
        lock.hidden(70_000);
        lock.shown(70_000, 0);
        assertTrue("at once", lock.locked());
    }
}

package dev.kadr;

import static org.junit.Assert.*;

import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;

public class FileCacheTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void keepsFilesAcrossRestartsWithoutRevealingKeys() throws Exception {
        File directory = new File(folder.getRoot(), "new/cache");
        new FileCache(directory, 100).write("https://secret/a", new byte[] {1, 2});
        FileCache cache = new FileCache(directory, 100);
        assertArrayEquals(new byte[] {1, 2}, cache.read("https://secret/a"));
        assertNull(cache.read("other"));
        for (String name : directory.list()) assertFalse(name.contains("secret"));
        cache.remove("https://secret/a");
        assertNull(cache.read("https://secret/a"));
    }

    @Test
    public void leastRecentlyUsedFilesMakeRoom() throws Exception {
        FileCache cache = new FileCache(folder.getRoot(), 100);
        for (int i = 0; i < 10; i++) cache.write("k" + i, new byte[10]);
        for (File file : folder.getRoot().listFiles()) file.setLastModified(1000);
        assertNotNull(cache.read("k0"));
        cache.write("k10", new byte[10]);
        assertNotNull(cache.read("k0"));
        assertNotNull(cache.read("k10"));
        long total = 0;
        for (File file : folder.getRoot().listFiles()) total += file.length();
        assertEquals(80, total);
    }

    @Test
    public void replacingDoesNotCountTwice() throws Exception {
        FileCache cache = new FileCache(folder.getRoot(), 100);
        cache.write("keep", new byte[40]);
        for (int i = 0; i < 20; i++) cache.write("same", new byte[40]);
        assertNotNull(cache.read("keep"));
    }
}

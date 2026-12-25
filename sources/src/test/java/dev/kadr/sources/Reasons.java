package dev.kadr.sources;

import static org.junit.Assert.*;

import org.junit.function.ThrowingRunnable;

final class Reasons {
    private Reasons() {}

    static void fails(SourceException.Reason reason, ThrowingRunnable action) {
        assertEquals(reason, assertThrows(SourceException.class, action).reason());
    }

    static java.util.List<String> titles(java.util.List<Entry> entries) {
        return entries.stream().map(Entry::title).toList();
    }

    static byte[] sample(int size) {
        byte[] result = new byte[size];
        new java.util.Random(7).nextBytes(result);
        return result;
    }
}

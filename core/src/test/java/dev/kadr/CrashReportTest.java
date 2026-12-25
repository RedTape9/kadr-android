package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.*;
import java.util.*;

public class CrashReportTest {
    private static final Map<String, String> FACTS = new LinkedHashMap<>(Map.of("App", "0.2.0 (2)"));

    private static String report(Throwable crash) {
        return CrashReport.of(crash, "main", FACTS);
    }

    @Test
    public void saysWhereItHappened() {
        String text = report(new IllegalStateException("x", new NullPointerException()));
        assertTrue(text, text.contains("App: 0.2.0 (2)"));
        assertTrue(text, text.contains("Thread: main"));
        assertTrue(text, text.contains("java.lang.IllegalStateException"));
        assertTrue(text, text.contains("Caused by: java.lang.NullPointerException"));
        assertTrue(text, text.contains("CrashReportTest.saysWhereItHappened"));
    }

    @Test
    public void nothingPrivateGetsIn() {
        String address = "https://anna" + ":" + "geheim" + "@h.example/live/anna/geheim/1.ts";
        for (String message :
                new String[] {
                    address,
                    "Unable to open content://com.android.externalstorage/Urlaub%20Rom.mkv",
                    "/storage/emulated/0/Movies/Urlaub Rom.mkv: open failed: ENOENT",
                    "No row for Urlaub Rom",
                    "For input string: \"geheim\"",
                    "Index 3 out of bounds for length 3 in Urlaub Rom",
                    "h.example",
                }) {
            var crash = new RuntimeException(message, new IOException(message));
            crash.addSuppressed(new IOException(message));
            String text = report(crash);
            for (String secret : new String[] {"anna", "geheim", "Rom", "h.example", "content:"})
                assertFalse(message + "\n" + text, text.contains(secret));
        }
        assertFalse(CrashReport.of(new Error(), "load https://h.example/a", FACTS).contains("://"));
    }

    @Test
    public void harmlessMessagesHelp() {
        for (String message :
                new String[] {
                    "Index 3 out of bounds for length 3",
                    "length=2; index=5",
                    "java.lang.String cannot be cast to java.lang.Long",
                    "Attempt to invoke virtual method 'int java.lang.String.length()' on a null"
                            + " object reference",
                    "Attempt to read from field 'android.view.View dev.kadr.Skips.a' on a null"
                            + " object reference",
                }) assertEquals(message, CrashReport.message(message));
    }

    @Test
    public void endlessChainsEnd() {
        Exception a = new Exception(), b = new Exception(a);
        a.initCause(b);
        StackTraceElement[] deep = new StackTraceElement[5000];
        Arrays.fill(deep, new StackTraceElement("a.B", "c", "B.java", 1));
        a.setStackTrace(deep);
        assertTrue(report(a).length() < 20_000);
    }
}

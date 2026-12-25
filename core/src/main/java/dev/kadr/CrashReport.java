package dev.kadr;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Describes a crash without anything about the user. Messages of exceptions often contain
 * addresses, logins or names of files, so only those of a known harmless form are taken over.
 */
public final class CrashReport {
    private static final int CAUSES = 6, FRAMES = 60;
    private static final String TYPE = "[A-Za-z0-9_$.\\[\\];]{1,200}";

    /** What Java and Android say about mistakes in the code; numbers and types only. */
    private static final List<Pattern> HARMLESS =
            List.of(
                    Pattern.compile("Attempt to (invoke|read|write|get|throw)[A-Za-z ]* "
                                    + "'[A-Za-z0-9_$.\\[\\](), <>]{1,400}' [a-z ]*on a null[a-z ]*"),
                    Pattern.compile("[Ii]ndex:? -?\\d+,? (out of bounds for length|Size:|requested,"
                                    + " with a size of) ?\\d+"),
                    Pattern.compile("length=\\d+; index=-?\\d+"),
                    Pattern.compile(TYPE + " cannot be cast to " + TYPE),
                    Pattern.compile("Failed to allocate a \\d+ byte allocation [A-Za-z0-9 ,;()]*"),
                    Pattern.compile("Only the original thread that created a view hierarchy can"
                                    + " touch its views\\.?"));

    private CrashReport() {}

    /**
     * @param facts about app and device, chosen by the caller
     */
    public static String of(Throwable crash, String thread, Map<String, String> facts) {
        StringBuilder out = new StringBuilder("Kadr crash report\n");
        facts.forEach((name, value) -> out.append(name).append(": ").append(value).append('\n'));
        out.append("Thread: ").append(thread.replaceAll("[^A-Za-z0-9 #_-]", "")).append("\n\n");
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable each = crash;
                each != null && seen.size() < CAUSES && seen.add(each);
                each = each.getCause()) {
            if (each != crash) out.append("Caused by: ");
            describe(each, out);
        }
        return out.toString();
    }

    private static void describe(Throwable each, StringBuilder out) {
        out.append(each.getClass().getName());
        String message = message(each.getMessage());
        if (!message.isEmpty()) out.append(": ").append(message);
        out.append('\n');
        StackTraceElement[] frames = each.getStackTrace();
        for (int i = 0; i < Math.min(FRAMES, frames.length); i++)
            out.append("    at ").append(frames[i]).append('\n');
        if (frames.length > FRAMES)
            out.append("    ... ").append(frames.length - FRAMES).append(" more\n");
    }

    static String message(String text) {
        if (text == null) return "";
        for (Pattern form : HARMLESS) if (form.matcher(text).matches()) return text;
        return "(message left out)";
    }
}

package dev.kadr;

import java.io.IOException;
import java.util.List;

/** Finds the entry of a catalogue that belongs to a name, or none rather than a wrong one. */
public final class Recognizer {
    private static final double SIMILAR = .8;

    private Recognizer() {}

    /** Null if nothing fits well enough. */
    public static MediaWork find(WorkSource source, MediaName name, String language)
            throws IOException {
        if (name.key().isEmpty()) return null;
        MediaWork.Kind kind =
                name.kind() == MediaName.Kind.SERIES
                        ? MediaWork.Kind.SERIES
                        : MediaWork.Kind.MOVIE;
        MediaWork best = best(name, source.search(kind, name.title(), name.year(), language));
        if (best == null && name.year() > 0)
            best = best(name, source.search(kind, name.title(), 0, language));
        return best == null ? null : source.details(best.ref(), language);
    }

    static MediaWork best(MediaName name, List<MediaWork> found) {
        MediaWork best = null;
        double most = 0;
        for (int i = 0; i < found.size(); i++) {
            MediaWork work = found.get(i);
            double alike =
                    Math.max(alike(name.title(), work.title()), alike(name.title(), work.original()));
            int apart = Math.abs(name.year() - work.year());
            boolean dated = name.year() > 0 && work.year() > 0;
            // Release dates differ between countries.
            if (dated && apart > 1) continue;
            // Search also knows titles in other languages; the year confirms them.
            boolean confirmed = i == 0 && dated && apart == 0;
            if (alike < SIMILAR && !confirmed) continue;
            double score = alike + (dated ? .2 - apart * .1 : 0) - i * .001;
            if (score > most) {
                most = score;
                best = work;
            }
        }
        return best;
    }

    /** 1 for the same title, 0 for one that has nothing in common. */
    static double alike(String a, String b) {
        String x = SearchText.key(a), y = SearchText.key(b);
        int longest = Math.max(x.length(), y.length());
        if (longest == 0) return 0;
        if (longest > 200) return x.equals(y) ? 1 : 0;
        int[] row = new int[y.length() + 1];
        for (int j = 0; j <= y.length(); j++) row[j] = j;
        for (int i = 1; i <= x.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= y.length(); j++) {
                int change = diagonal + (x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1);
                diagonal = row[j];
                row[j] = Math.min(change, Math.min(row[j], row[j - 1]) + 1);
            }
        }
        return 1 - (double) row[y.length()] / longest;
    }
}

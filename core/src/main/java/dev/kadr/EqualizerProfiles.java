package dev.kadr;

import java.util.*;

/** Equalizers with names of their own, sorted by name. */
public final class EqualizerProfiles {
    static final int MOST = 50;
    private static final int LONGEST_NAME = 40;
    private static final Setting<String> SAVED =
            Setting.text("equalizer_profiles", "", MOST * 250);
    private final Settings settings;

    public EqualizerProfiles(Settings settings) {
        this.settings = settings;
    }

    public Map<String, Equalizer> all() {
        Map<String, Equalizer> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String line : settings.get(SAVED).split("\n")) {
            int tab = line.indexOf('\t');
            Equalizer value = tab < 1 ? null : Equalizer.parse(line.substring(tab + 1));
            if (value != null) result.put(line.substring(0, tab), value);
        }
        return result;
    }

    /**
     * Replaces a profile of the same name.
     *
     * @param value null removes the profile
     * @return false if the name is empty or there are too many profiles
     */
    public boolean save(String name, Equalizer value) {
        String clean = name.replaceAll("\\s+", " ").trim();
        if (clean.length() > LONGEST_NAME) clean = clean.substring(0, LONGEST_NAME).trim();
        if (clean.isEmpty()) return false;
        Map<String, Equalizer> profiles = all();
        profiles.remove(clean);
        if (value != null) profiles.put(clean, value);
        if (profiles.size() > MOST) return false;
        StringJoiner lines = new StringJoiner("\n");
        profiles.forEach((key, equalizer) -> lines.add(key + "\t" + equalizer.text()));
        settings.set(SAVED, lines.toString());
        return true;
    }

    public void delete(String name) {
        save(name, null);
    }
}

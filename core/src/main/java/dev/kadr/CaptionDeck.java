package dev.kadr;

import java.util.*;

/**
 * The subtitle files of the current video: which there are, which one or two are shown, and how
 * they are moved in time. Tracks inside the video are left to the engine. Confined to one thread.
 */
public final class CaptionDeck {
    public static final int FIRST = 0, SECOND = 1;

    public interface Store {
        /** {@link Choice#NONE} removes the entry. */
        void saveChoice(String video, Choice choice);

        void saveSource(String video, Source source);

        /** Forgets files and choices. */
        void forgetCaptions(String video);
    }

    /**
     * @param language a tag, or empty if unknown
     * @param kept whether the app has a copy of its own
     */
    public record Source(String uri, String name, String language, boolean kept) {}

    /** Addresses are null if nothing was picked and empty if none is wanted. */
    public record Choice(String first, String second, Timing timing, Timing secondTiming) {
        public static final Choice NONE = new Choice(null, null, Timing.NONE, Timing.NONE);
    }

    private final Store store;
    private final Map<String, List<Source>> kept = new HashMap<>();
    private final Map<String, Choice> choices = new HashMap<>();
    private final Map<String, Captions> loaded = new HashMap<>();
    private final List<Source> sources = new ArrayList<>();
    private String video = "";
    private Choice choice = Choice.NONE;
    // Shown by rule, so nothing the user would expect to be remembered.
    private String automatic;
    private boolean remembers;

    public CaptionDeck(Store store) {
        this.store = store;
    }

    public void load(Map<String, List<Source>> saved, Map<String, Choice> chosen) {
        saved.forEach((name, list) -> kept.put(name, new ArrayList<>(list)));
        choices.putAll(chosen);
    }

    /**
     * @param beside files that lie next to the video
     * @param remember whether earlier choices apply and new ones are kept
     */
    public void open(String name, List<Source> beside, boolean remember) {
        if (!name.equals(video)) choice = remember ? choices.getOrDefault(name, Choice.NONE) : Choice.NONE;
        video = name;
        remembers = remember;
        automatic = null;
        sources.clear();
        loaded.clear();
        sources.addAll(kept.getOrDefault(name, List.of()));
        sources.addAll(beside);
    }

    public String video() {
        return video;
    }

    public List<Source> sources() {
        return Collections.unmodifiableList(sources);
    }

    /** Whether the user has decided about the first subtitles, even against any. */
    public boolean decided() {
        return choice.first() != null;
    }

    /** Null if a slot is empty. */
    public Source source(int slot) {
        String uri = slot == SECOND ? choice.second() : choice.first() != null ? choice.first() : automatic;
        for (Source source : sources) if (source.uri().equals(uri)) return source;
        return null;
    }

    /** Shows something without the user having asked for it. */
    public void suggest(Source source) {
        automatic = source == null ? null : source.uri();
    }

    /**
     * @param source null for none
     */
    public void choose(int slot, Source source) {
        String uri = source == null ? "" : source.uri();
        change(
                slot == FIRST
                        ? new Choice(uri, choice.second(), Timing.NONE, choice.secondTiming())
                        : new Choice(choice.first(), uri, choice.timing(), Timing.NONE));
    }

    public Timing timing(int slot) {
        return slot == FIRST ? choice.timing() : choice.secondTiming();
    }

    /** Also confirms subtitles that appeared by rule. */
    public void timing(int slot, Timing timing) {
        String first = choice.first() == null ? automatic : choice.first();
        change(
                slot == FIRST
                        ? new Choice(first, choice.second(), timing, choice.secondTiming())
                        : new Choice(choice.first(), choice.second(), choice.timing(), timing));
    }

    private void change(Choice changed) {
        choice = changed;
        if (!remembers) return;
        choices.put(video, changed);
        store.saveChoice(video, changed);
    }

    /**
     * Adds a file of the app itself.
     *
     * @param keep whether it still belongs to the video next time
     */
    public void add(String name, Source source, boolean keep) {
        if (keep) {
            kept.computeIfAbsent(name, unused -> new ArrayList<>()).add(source);
            store.saveSource(name, source);
        }
        if (name.equals(video)) sources.add(source);
    }

    /** Adds what was found inside the video. */
    public void offer(List<Source> inside) {
        for (Source source : inside) if (!sources.contains(source)) sources.add(source);
    }

    /** Files of the app that belong to a video. */
    public List<Source> kept(String name) {
        return new ArrayList<>(kept.getOrDefault(name, List.of()));
    }

    public void forget(String name) {
        boolean known = kept.remove(name) != null;
        if (choices.remove(name) != null || known) store.forgetCaptions(name);
    }

    /** What is shown but was not read yet. */
    public List<Source> missing() {
        List<Source> result = new ArrayList<>();
        for (int slot : new int[] {FIRST, SECOND}) {
            Source source = source(slot);
            if (source != null && !loaded.containsKey(source.uri())) result.add(source);
        }
        return result;
    }

    public void loaded(Source source, Captions captions) {
        if (sources.contains(source)) loaded.put(source.uri(), captions);
    }

    /** Lets files be read again, for example with another encoding. */
    public void reload() {
        loaded.clear();
    }

    public boolean active() {
        return source(FIRST) != null || source(SECOND) != null;
    }

    /** What is to be seen at a time of the video. */
    public List<Cue> at(int slot, long time) {
        Source source = source(slot);
        Captions captions = source == null ? null : loaded.get(source.uri());
        return captions == null ? List.of() : captions.at(timing(slot).inside(time));
    }
}

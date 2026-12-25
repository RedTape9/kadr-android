package dev.kadr;

import dev.kadr.MediaWork.*;

import java.util.*;

/** Writes what is known about films and series through {@link Storage}. */
final class MetaStore
        implements Recognized.Store, Companions.Store, CaptionDeck.Store, History.Store {
    private final Storage storage;

    MetaStore(Storage storage) {
        this.storage = storage;
    }

    public void saveWork(MediaWork work, String language) {
        storage.write(db -> MetaTables.saveWork(db, work, language));
    }

    public void saveEpisodes(Ref series, int season, List<Episode> episodes) {
        storage.write(db -> MetaTables.saveEpisodes(db, series, season, episodes));
    }

    public void saveLink(String name, Recognized.Link link) {
        storage.write(db -> MetaTables.saveLink(db, name, link));
    }

    public void clearLinks(Recognized.Trust trust) {
        storage.write(db -> MetaTables.clearLinks(db, trust));
    }

    public void saveSides(String folder, List<SideFile> sides) {
        storage.write(db -> MetaTables.saveSides(db, folder, sides));
    }

    public void saveChoice(String video, CaptionDeck.Choice choice) {
        storage.write(db -> MetaTables.saveCaptionChoice(db, video, choice));
    }

    public void saveSource(String video, CaptionDeck.Source source) {
        storage.write(db -> MetaTables.saveCaption(db, video, source));
    }

    public void forgetCaptions(String video) {
        storage.write(db -> MetaTables.forgetCaptions(db, video));
    }

    public void saveEntry(History.Entry entry) {
        storage.write(db -> MetaTables.saveEntry(db, entry));
    }

    public void deleteEntry(long id) {
        storage.write(db -> MetaTables.deleteEntry(db, id));
    }

    public void clearHistory() {
        storage.write(MetaTables::clearHistory);
    }
}

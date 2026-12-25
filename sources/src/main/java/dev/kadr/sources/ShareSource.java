package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.util.*;

/** Folders that only the video engine can read, such as those of Windows shares. */
public final class ShareSource extends FolderSource {
    /** The part that the engine has to do. */
    public interface Browser {
        /**
         * @param address of a folder, with a slash at the end
         */
        List<Item> list(String address, Login login, Task task) throws SourceException;
    }

    /**
     * @param address complete and encoded
     */
    public record Item(String address, String title, boolean folder) {}

    private final Browser browser;
    private final String root;
    private final Login login;

    /**
     * @param address of the topmost folder, such as smb://nas/films
     */
    public ShareSource(Browser browser, String address, Login login) {
        this.browser = browser;
        root = address.endsWith("/") ? address : address + "/";
        this.login = login;
    }

    /** The engine does not hand out files. */
    public Set<Capability> capabilities() {
        return EnumSet.noneOf(Capability.class);
    }

    List<Entry> read(String folder, Task task) throws SourceException {
        List<Entry> result = new ArrayList<>();
        for (Item item : browser.list(root + folder, login, task)) {
            String name = Paths.encode(Paths.decode(Paths.name(item.address)));
            String title = item.title.isEmpty() ? Paths.decode(name) : item.title;
            if (name.isEmpty() || Paths.climbs(name) || title.startsWith(".")) continue;
            result.add(
                    new Entry(
                            folder + name + (item.folder ? "/" : ""),
                            title,
                            item.folder ? Entry.Kind.FOLDER : Files.kind(title),
                            0));
        }
        return result;
    }

    Location file(String id) {
        return new Location(root + id, login, null, Paths.decode(Paths.name(id)), List.of(), false, null);
    }
}

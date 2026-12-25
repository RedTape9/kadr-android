package dev.kadr.sources;

import dev.kadr.iptv.Task;

/** The same bytes under another MIME type, for devices that are picky about it. */
public record TypedContent(Content content, String type) implements Content {
    public Part open(long from, Task task) throws SourceException {
        Part part = content.open(from, task);
        return new Part(part.in(), part.from(), part.size(), type, part.version());
    }

    @Override
    public String toString() {
        return "TypedContent";
    }
}

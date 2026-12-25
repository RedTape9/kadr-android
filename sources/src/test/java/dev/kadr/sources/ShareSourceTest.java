package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;

import org.junit.Test;

import java.util.*;

public class ShareSourceTest {
    private final Login login = new Login("anna", "secret");

    /** Answers in the form that LibVLC uses, with its double slashes. */
    private List<ShareSource.Item> browse(String address, Login used, Task task) {
        assertEquals(login, used);
        return switch (address) {
            case "smb://nas/" -> List.of(new ShareSource.Item("smb://nas//Medien", "Medien", true));
            case "smb://nas/Medien/" ->
                    List.of(
                            new ShareSource.Item(
                                    "smb://nas/Medien//Gr%C3%B6%C3%9Fe%20%282020%29.mkv", "Größe (2020).mkv", false),
                            new ShareSource.Item("smb://nas/Medien//Gr%C3%B6%C3%9Fe%20%282020%29.srt", "", false),
                            new ShareSource.Item("smb://nas/Medien//..", "..", true));
            default -> throw new AssertionError(address);
        };
    }

    @Test
    public void walksThroughFoldersAndFindsSubtitles() throws Exception {
        ShareSource source = new ShareSource(this::browse, "smb://nas", login);
        Entry share = source.list(Source.ROOT, new Task()).get(0);
        assertEquals("Medien/", share.id());
        List<Entry> files = source.list(share.id(), new Task());
        assertEquals(List.of("Größe (2020).mkv", "Größe (2020).srt"), titles(files));
        Location location = source.locate(files.get(0).id(), new Task());
        assertEquals("smb://nas/Medien/Gr%C3%B6%C3%9Fe%20%282020%29.mkv", location.address());
        assertEquals(login, location.login());
        assertNull(location.content());
        assertEquals(
                "smb://nas/Medien/Gr%C3%B6%C3%9Fe%20%282020%29.srt", location.subtitles().get(0).address());
        assertFalse((location + " " + login).contains("secret"));
    }

    @Test
    public void addressForTheLibraryHoldsNeitherServerNorLogin() {
        SourceAddress address = new SourceAddress(12, "Medien/Größe & ü.mkv");
        assertEquals("kadr://12/Medien%2FGr%C3%B6%C3%9Fe%20%26%20%C3%BC.mkv", address.toString());
        assertEquals(address, SourceAddress.parse(address.toString()));
        assertNull(SourceAddress.parse("http://12/a"));
        assertNull(SourceAddress.parse("kadr://x/a"));
    }
}

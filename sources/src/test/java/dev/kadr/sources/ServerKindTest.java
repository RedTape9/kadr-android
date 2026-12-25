package dev.kadr.sources;

import static dev.kadr.sources.Reasons.fails;
import static org.junit.Assert.*;

import dev.kadr.sources.SourceException.Reason;

import org.junit.Test;

import java.util.List;

public class ServerKindTest {
    @Test
    public void completesWhatIsTyped() throws Exception {
        assertEquals("smb://nas/Filme", ServerKind.SMB.address(" \\\\nas\\Filme\\ "));
        assertEquals("smb://192.168.1.5", ServerKind.SMB.address("192.168.1.5"));
        assertEquals("sftp://mein_nas:2222/a%20%C3%BC", ServerKind.SFTP.address("mein_nas:2222/a ü/"));
        assertEquals("https://h/dav/a%20b", ServerKind.WEBDAV.address("h/dav/a%20b"));
        assertEquals("http://h:8080", ServerKind.WEBDAV.address("dav://h:8080"));
        assertEquals("https://h/x", ServerKind.WEBDAV.address("davs://h/x"));
        assertEquals("nfs://[fe80::1]/a", ServerKind.NFS.address("[fe80::1]/a"));
        assertEquals("nas", ServerKind.SMB.host("smb://nas/Filme"));
        assertEquals("mein_nas", ServerKind.SFTP.host("sftp://mein_nas/a"));
    }

    @Test
    public void refusesLoginsAndOtherProtocols() {
        for (String typed : List.of("", "http://nas", "user:pw@nas", "nas/../x", "nas nas", "smb://"))
            fails(Reason.INVALID_ADDRESS, () -> ServerKind.SMB.address(typed));
        fails(Reason.INVALID_ADDRESS, () -> ServerKind.WEBDAV.address("file:///etc"));
    }

    @Test
    public void opensEveryKind() throws Exception {
        for (ServerKind kind : ServerKind.values())
            assertNotNull(kind.open(kind.address("nas/a"), Login.NONE, new Web(), (a, b, c) -> List.of()));
    }
}

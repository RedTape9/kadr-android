package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.sources.ServerKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ServerFinderTest {
    @Test
    public void showsEveryServerOnceAndIgnoresNonsense() {
        int[] changes = {0};
        ServerFinder finder =
                new ServerFinder(RuntimeEnvironment.getApplication(), () -> changes[0]++);
        finder.add(new Found(ServerKind.SMB, "NAS", "smb://192.168.1.5:445"));
        finder.add(new Found(ServerKind.SMB, "nas", "smb://nas"));
        finder.add(new Found(ServerKind.SFTP, "NAS", "sftp://192.168.1.5:22"));
        finder.add(new Found(ServerKind.WEBDAV, "", "http://192.168.1.5:5005/dav"));
        finder.add(new Found(ServerKind.WEBDAV, "Evil", "file:///sdcard"));
        finder.add(new Found(ServerKind.SMB, "Evil", "smb://a:b@h"));
        assertEquals(3, changes[0]);
        assertEquals(
                List.of("NAS", "NAS", "192.168.1.5:5005"),
                finder.found().stream().map(Found::name).toList());
    }
}

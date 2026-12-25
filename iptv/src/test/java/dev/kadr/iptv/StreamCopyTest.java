package dev.kadr.iptv;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Cipher;
import javax.crypto.spec.*;

public class StreamCopyTest {
    private final Kept kept = new Kept();
    private final Task task = new Task();
    private final StreamCopy copy = new StreamCopy();
    private final Http http = new Http(2000, 2000);
    private StreamServer server;

    @Before
    public void start() throws Exception {
        server = new StreamServer();
    }

    @After
    public void stop() {
        server.close();
    }

    private static byte[] packets(int content) {
        return StreamServer.packets(20, content);
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) all.write(part, 0, part.length);
        return all.toByteArray();
    }

    private boolean copy(String path) throws IptvException {
        return copy(new Stream(server.root + path), 0);
    }

    private boolean copy(Stream stream, int limit) throws IptvException {
        return copy.run(new StreamCopy.Access(http, stream, limit), kept, task);
    }

    private Reason failure(String path) {
        return assertThrows(IptvException.class, () -> copy(path)).reason();
    }

    private void list(String path, String... lines) {
        server.text(path, "#EXTM3U\n#EXT-X-TARGETDURATION:1\n" + String.join("\n", lines) + "\n");
    }

    private static byte[] encrypt(byte[] key, byte[] iv, byte[] text) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(text);
    }

    @Test
    public void transportStreamIsCopiedAsItIs() throws Exception {
        server.bytes("/a", packets(7));
        assertFalse("A broadcast may go on", copy("/a"));
        assertEquals(List.of("ts"), kept.extensions);
        assertArrayEquals(packets(7), kept.file(0));
    }

    @Test
    public void headersOfTheListAreSent() throws Exception {
        server.bytes("/a", packets(7));
        Stream stream =
                new Stream(server.root + "/a", "", Map.of("User-Agent", "Box", "X-Key", "7"), Map.of());
        copy(stream, 0);
        assertEquals(List.of("Box"), server.sent.get("/a").get("User-Agent"));
        assertEquals(List.of("7"), server.sent.get("/a").get("X-key"));
    }

    @Test
    public void containerFollowsFromTheContent() {
        assertEquals("ts", StreamCopy.extension(packets(0)));
        assertEquals("mp4", StreamCopy.extension("\0\0\0\u0018ftypisom".getBytes(UTF_8)));
        assertEquals("aac", StreamCopy.extension(new byte[] {-1, (byte) 0xf1, 0, 0, 0, 0, 0, 0}));
        assertEquals("mp3", StreamCopy.extension(new byte[] {-1, (byte) 0xfb, 0, 0, 0, 0, 0, 0}));
        assertEquals("flv", StreamCopy.extension("FLV\1\5\0\0\0".getBytes(UTF_8)));
        assertEquals(
                "mkv",
                StreamCopy.extension(new byte[] {0x1a, 0x45, (byte) 0xdf, (byte) 0xa3, 0, 0, 0, 0}));
    }

    @Test
    public void pagesAreNoStreams() {
        server.text("/a", "<html>Please log in</html>");
        assertEquals(Reason.WRONG_FORMAT, failure("/a"));
        server.text("/b", "");
        assertEquals(Reason.EMPTY, failure("/b"));
        assertEquals(Reason.SERVER_ERROR, failure("/c"));
        assertTrue(kept.files.isEmpty());
    }

    @Test
    public void finishedPlaylistIsCopiedCompletely() throws Exception {
        list("/x/a.m3u8", "#EXTINF:1,", "1.ts", "#EXTINF:1,", "/2.ts", "#EXT-X-ENDLIST");
        server.bytes("/x/1.ts", packets(1));
        server.bytes("/2.ts", packets(2));
        assertTrue("There is nothing more to come", copy("/x/a.m3u8"));
        assertArrayEquals(join(packets(1), packets(2)), kept.file(0));
    }

    @Test
    public void runningPlaylistIsFollowedWithoutGapsOrRepeats() throws Exception {
        AtomicInteger round = new AtomicInteger();
        server.pages.put(
                "/a.m3u8",
                (request, to) -> {
                    int first = round.getAndIncrement();
                    StringBuilder text = new StringBuilder("#EXTM3U\n#EXT-X-TARGETDURATION:1\n");
                    text.append("#EXT-X-MEDIA-SEQUENCE:" + (10 + first) + "\n");
                    for (int i = 0; i < 5; i++) text.append("#EXTINF:1,\n" + (10 + first + i) + ".ts\n");
                    if (first == 2) text.append("#EXT-X-ENDLIST\n");
                    to.write(text.toString().getBytes(UTF_8));
                });
        for (int i = 10; i < 20; i++) server.bytes("/" + i + ".ts", packets(i));
        assertTrue(copy("/a.m3u8"));
        assertArrayEquals(
                "Starts close to the running broadcast",
                join(packets(12), packets(13), packets(14), packets(15), packets(16)),
                kept.file(0));
    }

    @Test
    public void continuesWhereItWasInterrupted() throws Exception {
        String[] start = {"#EXTINF:1,", "0.ts", "#EXTINF:1,", "1.ts"};
        list("/a.m3u8", start);
        server.bytes("/0.ts", packets(0));
        assertEquals("Segment is missing", Reason.SERVER_ERROR, failure("/a.m3u8"));
        server.bytes("/1.ts", packets(1));
        list("/a.m3u8", String.join("\n", start), "#EXT-X-ENDLIST");
        copy("/a.m3u8");
        assertEquals(2, kept.files.size());
        assertArrayEquals(packets(0), kept.file(0));
        assertArrayEquals(packets(1), kept.file(1));
    }

    @Test
    public void choosesTheBestAllowedVariantWithSound() throws Exception {
        String master =
                "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"far\",NAME=\"de\",URI=\"sound.m3u8\"\n"
                        + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"near\",NAME=\"de\"\n"
                        + "#EXT-X-STREAM-INF:BANDWIDTH=9000,RESOLUTION=3840x2160,AUDIO=\"far\"\n4k.m3u8\n"
                        + "#EXT-X-STREAM-INF:BANDWIDTH=5000,RESOLUTION=1920x1080,AUDIO=\"near\"\nhd.m3u8\n"
                        + "#EXT-X-STREAM-INF:BANDWIDTH=1000,RESOLUTION=640x360\nsd.m3u8\n";
        server.text("/m.m3u8", master);
        list("/hd.m3u8", "#EXTINF:1,", "hd.ts", "#EXT-X-ENDLIST");
        list("/sd.m3u8", "#EXTINF:1,", "sd.ts", "#EXT-X-ENDLIST");
        server.bytes("/hd.ts", packets(1));
        server.bytes("/sd.ts", packets(2));
        copy("/m.m3u8");
        assertArrayEquals(packets(1), kept.file(0));
        copy(new Stream(server.root + "/m.m3u8"), 576);
        assertArrayEquals(packets(2), kept.file(1));
        server.text("/m.m3u8", master.substring(0, master.indexOf("#EXT-X-STREAM-INF:BANDWIDTH=5")));
        assertEquals(Reason.SEPARATE_SOUND, failure("/m.m3u8"));
    }

    @Test
    public void ordinaryEncryptionIsUndoneWithTheKeyOfTheList() throws Exception {
        byte[] key = "0123456789abcdef".getBytes(UTF_8);
        byte[] iv = new byte[16];
        iv[15] = 5;
        byte[] own = new byte[16];
        own[0] = (byte) 0xab;
        server.bytes("/key", key);
        server.bytes("/5.ts", encrypt(key, iv, packets(1)));
        server.bytes("/6.ts", encrypt(key, own, packets(2)));
        server.bytes("/7.ts", packets(3));
        list(
                "/a.m3u8",
                "#EXT-X-MEDIA-SEQUENCE:5",
                "#EXT-X-KEY:METHOD=AES-128,URI=\"key\"",
                "#EXTINF:1,",
                "5.ts",
                "#EXT-X-KEY:METHOD=AES-128,URI=\"key\",IV=0xAB000000000000000000000000000000",
                "#EXTINF:1,",
                "6.ts",
                "#EXT-X-KEY:METHOD=NONE",
                "#EXTINF:1,",
                "7.ts",
                "#EXT-X-ENDLIST");
        copy("/a.m3u8");
        assertArrayEquals(join(packets(1), packets(2), packets(3)), kept.file(0));
        assertEquals("Asked once", 1, Collections.frequency(server.asked, "/key"));
    }

    @Test
    public void protectedContentIsLeftAlone() {
        for (String key :
                List.of(
                        "METHOD=SAMPLE-AES,URI=\"key\"",
                        "METHOD=SAMPLE-AES-CTR,URI=\"data:x\","
                                + "KEYFORMAT=\"urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed\"",
                        "METHOD=AES-128,URI=\"skd://x\",KEYFORMAT=\"com.apple.streamingkeydelivery\"",
                        "METHOD=AES-128,URI=\"x\",KEYFORMAT=\"com.microsoft.playready\"")) {
            list("/a.m3u8", "#EXT-X-KEY:" + key, "#EXTINF:1,", "1.ts");
            assertEquals(key, Reason.PROTECTED, failure("/a.m3u8"));
        }
        assertFalse("Not even fetched", server.asked.contains("/1.ts"));
        assertFalse(server.asked.contains("/key"));
        server.bytes("/init", "\0\0\0\u0018ftypisom moov encv pssh".getBytes(UTF_8));
        server.bytes("/1.m4s", new byte[100]);
        list("/b.m3u8", "#EXT-X-MAP:URI=\"init\"", "#EXTINF:1,", "1.m4s", "#EXT-X-ENDLIST");
        assertEquals(Reason.PROTECTED, failure("/b.m3u8"));
        assertTrue(kept.files.isEmpty());
    }

    @Test
    public void scrambledBroadcastIsLeftAlone() {
        byte[] scrambled = StreamServer.packets(5000, 9);
        for (int i = 0; i < scrambled.length; i += 188) scrambled[i + 3] = (byte) 0xd0;
        server.bytes("/a", scrambled);
        assertEquals(Reason.PROTECTED, failure("/a"));
    }

    @Test
    public void fragmentsFollowTheirHeader() throws Exception {
        byte[] header = "\0\0\0\u0018ftypisom moov".getBytes(UTF_8);
        server.bytes("/init", header);
        server.bytes("/1.m4s", new byte[] {1, 1});
        server.bytes("/2.m4s", new byte[] {2, 2});
        list(
                "/a.m3u8",
                "#EXT-X-MAP:URI=\"init\"",
                "#EXTINF:1,",
                "1.m4s",
                "#EXTINF:1,",
                "2.m4s",
                "#EXT-X-ENDLIST");
        copy("/a.m3u8");
        assertEquals(List.of("mp4"), kept.extensions);
        assertArrayEquals(join(header, new byte[] {1, 1, 2, 2}), kept.file(0));
    }

    @Test
    public void partsOfOneFileAreAskedForByRange() throws Exception {
        server.pages.put(
                "/all.ts",
                (request, to) -> {
                    String range = request.getFirst("Range");
                    to.write(packets(range.equals("bytes=0-3759") ? 1 : 2));
                });
        list(
                "/a.m3u8",
                "#EXTINF:1,",
                "#EXT-X-BYTERANGE:3760@0",
                "all.ts",
                "#EXTINF:1,",
                "#EXT-X-BYTERANGE:3760",
                "all.ts",
                "#EXT-X-ENDLIST");
        copy("/a.m3u8");
        assertArrayEquals(join(packets(1), packets(2)), kept.file(0));
        assertEquals(List.of("bytes=3760-7519"), server.sent.get("/all.ts").get("Range"));
    }

    @Test
    public void listsCannotReachFilesOrLogins() throws Exception {
        list("/a.m3u8", "#EXTINF:1,", "file:///etc/passwd", "#EXT-X-ENDLIST");
        assertEquals(Reason.INVALID_ADDRESS, failure("/a.m3u8"));
        try (StreamServer other = new StreamServer()) {
            other.bytes("/1.ts", packets(1));
            list("/b.m3u8", "#EXTINF:1,", other.root + "/1.ts", "#EXT-X-ENDLIST");
            Stream stream =
                    new Stream(server.root + "/b.m3u8", "", Map.of("Cookie", "a=b"), Map.of());
            copy(stream, 0);
            assertNull(other.sent.get("/1.ts").get("Cookie"));
            assertNotNull(server.sent.get("/b.m3u8").get("Cookie"));
        }
    }

    @Test
    public void endlessStreamCanBeStopped() {
        server.endless("/a");
        kept.written = task::cancel;
        assertEquals(Reason.CANCELLED, failure("/a"));
        assertEquals(1, kept.files.size());
    }
}

package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class MediaOptionsTest {
    @Test
    public void headersCannotSmuggleFurtherHeaders() {
        MediaOptions options =
                MediaOptions.DEFAULT
                        .withUserAgent(" TV\r\nX-Evil: 1 ")
                        .withReferer("https://a.example\n");
        assertEquals("TV X-Evil: 1", options.userAgent());
        assertEquals("https://a.example", options.referer());
        assertEquals("", MediaOptions.DEFAULT.withUserAgent(null).userAgent());
    }

    @Test
    public void bufferStaysInRange() {
        assertEquals(0, MediaOptions.DEFAULT.withNetworkBuffer(-5).networkBuffer());
        assertEquals(60_000, MediaOptions.DEFAULT.withNetworkBuffer(900_000).networkBuffer());
    }

    @Test
    public void changingOneOptionKeepsTheOthers() {
        MediaOptions options =
                MediaOptions.DEFAULT
                        .withHardware(false)
                        .withUserAgent("TV")
                        .withReferer("r")
                        .withNetworkBuffer(3000)
                        .withRtspOverTcp(true)
                        .withDeinterlace(MediaOptions.Deinterlace.ON);
        assertEquals(
                new MediaOptions(false, "TV", "r", 3000, true, MediaOptions.Deinterlace.ON),
                options);
    }
}

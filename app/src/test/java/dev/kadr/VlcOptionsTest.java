package dev.kadr;

import static dev.kadr.MediaOptions.DEFAULT;
import static org.junit.Assert.*;

import dev.kadr.sources.Login;

import org.junit.Test;

import java.util.List;

public class VlcOptionsTest {
    @Test
    public void defaultsLeaveEverythingToLibVlc() {
        assertEquals(List.of(), VlcOptions.media(DEFAULT));
        assertEquals(
                List.of("--audio-time-stretch", "--no-video-title-show"),
                VlcOptions.instance(DEFAULT.deinterlace()));
        assertTrue(VlcOptions.hardware(DEFAULT));
    }

    @Test
    public void passesSourceOptions() {
        assertEquals(
                List.of(
                        ":http-user-agent=My TV",
                        ":http-referrer=https://a.example/",
                        ":network-caching=3000",
                        ":rtsp-tcp"),
                VlcOptions.media(
                        DEFAULT.withUserAgent("My TV")
                                .withReferer("https://a.example/")
                                .withNetworkBuffer(3000)
                                .withRtspOverTcp(true)));
    }

    @Test
    public void passesProxyAndQualityLimit() {
        assertEquals(
                List.of(
                        ":http-proxy=http://p:80",
                        ":preferred-resolution=720",
                        ":adaptive-maxheight=720"),
                VlcOptions.media(DEFAULT.withProxy("p:80").withMaxHeight(720)));
    }

    @Test
    public void deinterlacingNeedsSoftwareDecoding() {
        MediaOptions on = DEFAULT.withDeinterlace(MediaOptions.Deinterlace.ON);
        assertTrue(VlcOptions.instance(on.deinterlace()).contains("--deinterlace=1"));
        assertFalse(VlcOptions.hardware(on));
        MediaOptions off = DEFAULT.withDeinterlace(MediaOptions.Deinterlace.OFF);
        assertTrue(VlcOptions.instance(off.deinterlace()).contains("--deinterlace=0"));
        assertTrue(VlcOptions.hardware(off));
    }

    @Test
    public void captionStylesBecomeOptionsOnlyWhereTheyDiffer() {
        assertEquals(List.of(), VlcOptions.captions(CaptionStyle.DEFAULT, ""));
        CaptionStyle style =
                new CaptionStyle("serif", 150, 0xffff00, 50, true, 0, 0xff, 0, 0, 100, 90);
        assertEquals(
                List.of(
                        "--subsdec-encoding=windows-1251",
                        "--sub-text-scale=150",
                        "--freetype-color=16776960",
                        "--freetype-opacity=128",
                        "--freetype-bold",
                        "--freetype-outline-thickness=0",
                        "--freetype-outline-color=255",
                        "--freetype-shadow-opacity=0",
                        "--freetype-background-opacity=255",
                        "--freetype-background-color=0",
                        "--freetype-font=serif"),
                VlcOptions.captions(style, "windows-1251"));
    }

    @Test
    public void loginsOfSharesAreOptionsAndNeverPartOfTheAddress() {
        Login login = new Login("HOME\\anna", "a b:@/");
        assertEquals(
                List.of(":smb-domain=HOME", ":smb-user=anna", ":smb-pwd=a b:@/"),
                VlcOptions.login("smb://nas/a", login));
        assertEquals(
                List.of(":sftp-user=HOME\\anna", ":sftp-pwd=a b:@/"),
                VlcOptions.login("sftp://nas/a", login));
        assertEquals(List.of(), VlcOptions.login("http://nas/a", login));
        assertEquals(List.of(), VlcOptions.login("smb://nas/a", Login.NONE));
    }

    @Test
    public void convertsForOtherDevicesWithoutAskingFirst() {
        assertEquals(
                List.of("--x", "--sout-chromecast-show-perf-warning=0"),
                VlcOptions.withRenderers(List.of("--x")));
    }

    @Test
    public void processingAddsFiltersToTheInstance() {
        var auto = MediaOptions.Deinterlace.AUTO;
        assertEquals(
                VlcOptions.instance(auto), VlcOptions.instance(auto, Processing.NONE, 0));
        List<String> options =
                VlcOptions.instance(auto, new Processing(150, true, true), 17);
        assertTrue(
                options.containsAll(
                        List.of(
                                "--audiotrack-session-id=17",
                                "--stereo-mode=7",
                                "--video-filter=adjust",
                                "--gamma=1.5")));
    }
}

package dev.kadr;

/**
 * How one source is opened. Empty texts and a buffer of 0 leave the choice to the engine.
 *
 * @param networkBuffer in milliseconds
 */
public record MediaOptions(
        boolean hardware,
        String userAgent,
        String referer,
        int networkBuffer,
        boolean rtspOverTcp,
        Deinterlace deinterlace) {
    public static final int MAX_BUFFER = 60_000;
    public static final MediaOptions DEFAULT =
            new MediaOptions(true, "", "", 0, false, Deinterlace.AUTO);

    /** Whether and how fields are merged. ON leaves the method to the engine. */
    public enum Deinterlace {
        AUTO,
        ON,
        OFF,
        BLEND,
        LINEAR,
        BOB,
        YADIF,
        /** One picture per field, for smooth motion. */
        YADIF2X;

        /** Hardware frames never pass through the filter. */
        public boolean needsSoftware() {
            return this != AUTO && this != OFF;
        }
    }

    public MediaOptions {
        userAgent = header(userAgent);
        referer = header(referer);
        networkBuffer = Math.max(0, Math.min(MAX_BUFFER, networkBuffer));
    }

    /** Imported lists supply these values, so they must not be able to add further headers. */
    private static String header(String value) {
        return value == null ? "" : value.replaceAll("\\p{Cntrl}+", " ").trim();
    }

    public MediaOptions withHardware(boolean value) {
        return new MediaOptions(
                value, userAgent, referer, networkBuffer, rtspOverTcp, deinterlace);
    }

    public MediaOptions withUserAgent(String value) {
        return new MediaOptions(hardware, value, referer, networkBuffer, rtspOverTcp, deinterlace);
    }

    public MediaOptions withReferer(String value) {
        return new MediaOptions(
                hardware, userAgent, value, networkBuffer, rtspOverTcp, deinterlace);
    }

    public MediaOptions withNetworkBuffer(int milliseconds) {
        return new MediaOptions(
                hardware, userAgent, referer, milliseconds, rtspOverTcp, deinterlace);
    }

    public MediaOptions withRtspOverTcp(boolean value) {
        return new MediaOptions(hardware, userAgent, referer, networkBuffer, value, deinterlace);
    }

    public MediaOptions withDeinterlace(Deinterlace value) {
        return new MediaOptions(hardware, userAgent, referer, networkBuffer, rtspOverTcp, value);
    }
}

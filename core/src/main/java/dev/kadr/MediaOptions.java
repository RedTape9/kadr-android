package dev.kadr;

/**
 * How one source is opened. Empty texts and a buffer of 0 leave the choice to the engine.
 *
 * @param networkBuffer in milliseconds
 * @param proxy for HTTP, such as host:8080
 * @param strict leaves software out even if the hardware fails
 * @param maxHeight most lines of the picture where a stream offers several qualities
 */
public record MediaOptions(
        boolean hardware,
        String userAgent,
        String referer,
        int networkBuffer,
        boolean rtspOverTcp,
        Deinterlace deinterlace,
        String proxy,
        int maxHeight,
        boolean strict) {
    public static final int MAX_BUFFER = 60_000;
    public static final MediaOptions DEFAULT =
            new MediaOptions(true, "", "", 0, false, Deinterlace.AUTO);

    public MediaOptions(
            boolean hardware,
            String userAgent,
            String referer,
            int networkBuffer,
            boolean rtspOverTcp,
            Deinterlace deinterlace) {
        this(hardware, userAgent, referer, networkBuffer, rtspOverTcp, deinterlace, "", 0, false);
    }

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
        proxy = header(proxy);
        maxHeight = Math.max(0, maxHeight);
        networkBuffer = Math.max(0, Math.min(MAX_BUFFER, networkBuffer));
    }

    /** Imported lists supply these values, so they must not be able to add further headers. */
    private static String header(String value) {
        return value == null ? "" : value.replaceAll("\\p{Cntrl}+", " ").trim();
    }

    public Decoder decoder() {
        if (!hardware) return Decoder.SOFTWARE;
        return strict ? Decoder.HARDWARE : Decoder.AUTO;
    }

    public MediaOptions withHardware(boolean value) {
        return new MediaOptions(
                value,
                userAgent,
                referer,
                networkBuffer,
                rtspOverTcp,
                deinterlace,
                proxy,
                maxHeight,
                strict);
    }

    public MediaOptions withUserAgent(String value) {
        return new MediaOptions(
                hardware,
                value,
                referer,
                networkBuffer,
                rtspOverTcp,
                deinterlace,
                proxy,
                maxHeight,
                strict);
    }

    public MediaOptions withReferer(String value) {
        return new MediaOptions(
                hardware,
                userAgent,
                value,
                networkBuffer,
                rtspOverTcp,
                deinterlace,
                proxy,
                maxHeight,
                strict);
    }

    public MediaOptions withNetworkBuffer(int value) {
        return new MediaOptions(
                hardware,
                userAgent,
                referer,
                value,
                rtspOverTcp,
                deinterlace,
                proxy,
                maxHeight,
                strict);
    }

    public MediaOptions withRtspOverTcp(boolean value) {
        return new MediaOptions(
                hardware,
                userAgent,
                referer,
                networkBuffer,
                value,
                deinterlace,
                proxy,
                maxHeight,
                strict);
    }

    public MediaOptions withDeinterlace(Deinterlace value) {
        return new MediaOptions(
                hardware,
                userAgent,
                referer,
                networkBuffer,
                rtspOverTcp,
                value,
                proxy,
                maxHeight,
                strict);
    }

    public MediaOptions withProxy(String value) {
        return new MediaOptions(
                hardware,
                userAgent,
                referer,
                networkBuffer,
                rtspOverTcp,
                deinterlace,
                value,
                maxHeight,
                strict);
    }

    public MediaOptions withMaxHeight(int value) {
        return new MediaOptions(
                hardware,
                userAgent,
                referer,
                networkBuffer,
                rtspOverTcp,
                deinterlace,
                proxy,
                value,
                strict);
    }

    public MediaOptions withDecoder(Decoder value) {
        return new MediaOptions(
                value != Decoder.SOFTWARE,
                userAgent,
                referer,
                networkBuffer,
                rtspOverTcp,
                deinterlace,
                proxy,
                maxHeight,
                value == Decoder.HARDWARE);
    }
}

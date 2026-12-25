package dev.kadr;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Predicate;

/**
 * Videos for the row "Continue watching" on the home screen of a TV. Other apps can read it, so it
 * gets neither addresses nor anything private; videos are named by a fingerprint instead.
 */
public final class WatchNext {
    /**
     * @param title empty if there is none that may be shown
     */
    public record Item(String id, String title, long position, long duration) {}

    private WatchNext() {}

    /**
     * @param videos most recent first
     * @param secret whether a video belongs to the private area
     */
    public static List<Item> of(List<Video> videos, Predicate<String> secret, int most) {
        List<Item> result = new ArrayList<>();
        for (Video video : videos) {
            if (result.size() == most) break;
            boolean halfway = video.position() > 0 && video.duration() > 0;
            if (halfway && !secret.test(video.uri()) && !Links.confidential(video.uri()))
                result.add(
                        new Item(
                                id(video.uri()),
                                title(video.title()),
                                video.position(),
                                video.duration()));
        }
        return result;
    }

    /** A list without names can have left an address as the title. */
    private static String title(String title) {
        return title.contains("://") ? "" : title.trim();
    }

    public static String id(String uri) {
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(uri.getBytes(StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 16; i++) text.append(String.format("%02x", hash[i]));
            return text.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The address of a video that was named before, or null. */
    public static String find(List<Video> videos, String id) {
        for (Video video : videos) if (id(video.uri()).equals(id)) return video.uri();
        return null;
    }
}

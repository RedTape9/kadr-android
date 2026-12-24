package dev.kadr;

import java.util.List;

/**
 * What the media says about itself; missing texts are empty.
 *
 * @param nowPlaying the running programme or song of a live stream
 */
public record MediaInfo(String title, String artist, String nowPlaying, List<Track> tracks) {
    public MediaInfo {
        title = title == null ? "" : title;
        artist = artist == null ? "" : artist;
        nowPlaying = nowPlaying == null ? "" : nowPlaying;
        tracks = List.copyOf(tracks);
    }
}

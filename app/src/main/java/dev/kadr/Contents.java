package dev.kadr;

import java.util.List;
import java.util.Map;

/** Everything the database holds: videos with the least recent first, and playlists by name. */
record Contents(List<Video> videos, Map<String, List<String>> playlists) {}

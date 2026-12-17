package dev.kadr;
import android.content.Context;
import java.util.*;
final class VideoStore implements Library.Store {
    VideoStore(Context context) {}
    public List<Video> read() { return Collections.emptyList(); }
    public void save(List<Video> videos) {}
}

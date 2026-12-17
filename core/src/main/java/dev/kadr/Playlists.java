package dev.kadr;
import java.util.*;
public final class Playlists {
    public Playlists(Map<String,List<String>> saved) {}
    public void add(String name,String uri) {}
    public void remove(String name,String uri) {}
    public void forget(String uri) {}
    public List<String> names() { return Collections.emptyList(); }
    public List<String> items(String name) { return Collections.emptyList(); }
}

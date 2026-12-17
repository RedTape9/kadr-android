package dev.kadr;
import java.util.*;
public class Library {
    public interface Store { List<Video> read(); void save(List<Video> items); }
    public Library(Store store) {}
    public void add(String uri,String title) {}
    public void progress(String uri,long time,long length) {}
    public void star(String uri) {}
    public void remove(String uri) {}
    public void mark(String uri,long time) {}
    public Video get(String uri) { return new Video(uri,"",0,0,false,List.of()); }
    public List<Video> list(String query,boolean favorites) { return List.of(); }
    public static boolean isVideo(String name,String mime) { return false; }
    public static boolean stream(String url) { return false; }
}

package dev.kadr;
import java.util.List;

public final class Session {
    public interface Engine {
        void load(String uri,long offset);
        void pause();
        void play();
        boolean playing();
        long position();
        long duration();
        void seek(long value);
    }
    public Session(Library library,Engine engine) {}
    public void start(List<String> items,String uri) {}
    public Playback policy() { return null; }
    public String current() { return null; }
    public boolean ended() { return false; }
    public void step(int direction,boolean auto) {}
    public void seek(long time) {}
    public void toggle() {}
    public void tick(long now) {}
}

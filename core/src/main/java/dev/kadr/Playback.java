package dev.kadr;
import java.util.*;
public class Playback {
    public enum Repeat { OFF, ONE, ALL }
    public Repeat repeat;
    public Playback(List<String> items, String first) {}
    public String advance(int direction,boolean automatic) { return null; }
    public List<String> queue() { return List.of("a"); }
    public void shuffle(Random random) {}
    public void loopPoint(long position) {}
    public long a() { return 0; }
    public long b() { return 0; }
    public long loopTarget(long position) { return 0; }
    public void timer(long now, int minutes) {}
    public long remaining(long now) { return 0; }
    public boolean sleepDue(long now) { return false; }
    public static long clamp(long value,long length) { return value; }
    public static float speed(float value) { return value; }
    public static String time(long millis) { return ""; }
}

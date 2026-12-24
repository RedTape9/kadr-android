package dev.kadr;

import java.util.*;

public final class Playback {
    public enum Repeat {
        OFF,
        ONE,
        ALL
    }

    public Repeat repeat = Repeat.OFF;
    private final List<String> items;
    private int index;
    private long start = -1, end = -1, deadline;

    public Playback(List<String> items, String first) {
        this.items = new ArrayList<>(new LinkedHashSet<>(items));
        if (!this.items.contains(first)) this.items.add(first);
        index = this.items.indexOf(first);
    }

    public String current() {
        return items.get(index);
    }

    public List<String> queue() {
        return Collections.unmodifiableList(items);
    }

    public String select(String uri) {
        int next = items.indexOf(uri);
        if (next < 0) return null;
        start = end = -1;
        index = next;
        return current();
    }

    /** What comes after the current item by itself, or null if nothing new does. */
    public String following() {
        if (repeat == Repeat.ONE || items.size() < 2) return null;
        if (index + 1 < items.size()) return items.get(index + 1);
        return repeat == Repeat.ALL ? items.get(0) : null;
    }

    public String advance(int direction, boolean automatic) {
        if (automatic && repeat == Repeat.ONE) return current();
        int next = index + direction;
        if (automatic && repeat == Repeat.OFF && next >= items.size()) return null;
        return select(items.get(Math.floorMod(next, items.size())));
    }

    /** Brings the queue into this order; the running video keeps running. */
    public void arrange(List<String> order) {
        if (order.size() != items.size() || !new HashSet<>(order).equals(new HashSet<>(items)))
            return;
        String playing = current();
        items.clear();
        items.addAll(order);
        index = items.indexOf(playing);
    }

    /** Takes an entry out of the queue; the running video cannot be removed. */
    public boolean remove(String uri) {
        String playing = current();
        if (uri.equals(playing) || !items.remove(uri)) return false;
        index = items.indexOf(playing);
        return true;
    }

    public void shuffle(Random random) {
        String playing = items.remove(index);
        Collections.shuffle(items, random);
        items.add(0, playing);
        index = 0;
    }

    public void loopPoint(long position) {
        if (end >= 0) start = end = -1;
        else if (start < 0) start = position;
        else if (position > start) end = position;
    }

    public long a() {
        return start;
    }

    public long b() {
        return end;
    }

    public long loopTarget(long position) {
        return end >= 0 && position >= end ? start : -1;
    }

    public void timer(long now, int minutes) {
        deadline = minutes <= 0 ? 0 : now + minutes * 60000L;
    }

    /** Switching to something else does not cancel the sleep timer. */
    void keepTimer(Playback previous) {
        deadline = previous.deadline;
    }

    public long remaining(long now) {
        return Math.max(0, deadline - now);
    }

    public boolean sleepDue(long now) {
        if (deadline == 0 || deadline > now) return false;
        deadline = 0;
        return true;
    }

    public static long clamp(long value, long length) {
        return Math.max(0, length > 0 ? Math.min(value, length) : value);
    }

    public static float speed(float value) {
        return Float.isFinite(value) ? Math.min(4, Math.max(.25f, value)) : 1;
    }

    public static String time(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        String minutes = String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60);
        return seconds >= 3600 ? seconds / 3600 + ":" + minutes : minutes;
    }
}

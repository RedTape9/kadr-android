package dev.kadr;

/** Collects the digits of a channel number. Times are in milliseconds. */
public final class NumberEntry {
    public static final long PAUSE = 1500;
    private static final int LONGEST = 5;
    private String digits = "";
    private long last;

    public void digit(int digit, long now) {
        if (digits.length() < LONGEST) digits += digit;
        last = now;
    }

    /** Empty while nothing is being entered. */
    public String text() {
        return digits;
    }

    /** The number as soon as no further digit has followed for a while, otherwise -1. */
    public int finished(long now) {
        return digits.isEmpty() || now - last < PAUSE ? -1 : confirm();
    }

    /** The number entered so far, or -1. */
    public int confirm() {
        if (digits.isEmpty()) return -1;
        int result = Integer.parseInt(digits);
        digits = "";
        return result;
    }
}

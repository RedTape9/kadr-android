package dev.kadr;

import dev.kadr.sources.Content;

/**
 * One line of {@link NetworkActivity}.
 *
 * @param icon 0 for a heading
 * @param progress in percent, or -1
 * @param picture replaces the icon, or null
 * @param open null if nothing happens on a tap
 * @param more opens a menu, or null
 */
record NetworkRow(
        int icon,
        String title,
        String details,
        int progress,
        Content picture,
        Runnable open,
        Runnable more) {
    static NetworkRow heading(String title) {
        return new NetworkRow(0, title, "", -1, null, null, null);
    }

    static NetworkRow of(int icon, String title, String details, Runnable open, Runnable more) {
        return new NetworkRow(icon, title, details, -1, null, open, more);
    }
}

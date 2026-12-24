package dev.kadr;

/**
 * One line of {@link NetworkActivity}.
 *
 * @param icon 0 for a heading
 * @param progress in percent, or -1
 * @param image replaces the icon once it is loaded, or empty; see {@link Posters}
 * @param open null if nothing happens on a tap
 * @param more opens a menu, or null
 */
record NetworkRow(
        int icon,
        String title,
        String details,
        int progress,
        String image,
        Runnable open,
        Runnable more) {
    static NetworkRow heading(String title) {
        return new NetworkRow(0, title, "", -1, "", null, null);
    }

    static NetworkRow of(int icon, String title, String details, Runnable open, Runnable more) {
        return new NetworkRow(icon, title, details, -1, "", open, more);
    }

    NetworkRow with(String image) {
        return new NetworkRow(icon, title, details, progress, image, open, more);
    }
}

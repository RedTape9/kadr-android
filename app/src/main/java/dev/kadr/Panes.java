package dev.kadr;

/** Whether there is room for a list and what belongs to it side by side. */
final class Panes {
    private Panes() {}

    static boolean two(Screen screen) {
        return Navigation.contentWidth(screen) >= size(screen, R.integer.two_panes_from);
    }

    /**
     * Width of the smaller part in dp.
     *
     * @param share of the whole content
     */
    static int width(Screen screen, float share) {
        int wanted = Math.round(Navigation.contentWidth(screen) * share);
        return Math.max(
                size(screen, R.integer.pane_least),
                Math.min(size(screen, R.integer.pane_most), wanted));
    }

    static int size(Screen screen, int name) {
        return screen.getResources().getInteger(name);
    }
}

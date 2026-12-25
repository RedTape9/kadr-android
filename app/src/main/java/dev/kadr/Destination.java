package dev.kadr;

/** Main areas of the app in the order of the navigation. A new area only needs a line here. */
enum Destination {
    LIBRARY(R.string.settings_library, R.drawable.ic_library, LibraryActivity.class),
    LIVE(R.string.iptv_live, R.drawable.ic_tv, LiveActivity.class),
    FILMS(R.string.films, R.drawable.ic_film, FilmsActivity.class),
    NETWORK(R.string.network, R.drawable.ic_server, NetworkActivity.class),
    SETTINGS(R.string.settings, R.drawable.ic_settings, SettingsActivity.class);

    final int label, icon;
    final Class<? extends Screen> screen;

    Destination(int label, int icon, Class<? extends Screen> screen) {
        this.label = label;
        this.icon = icon;
        this.screen = screen;
    }
}

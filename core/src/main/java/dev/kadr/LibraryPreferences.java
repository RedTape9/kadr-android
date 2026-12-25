package dev.kadr;

import java.util.Arrays;

/** How the library is shown. */
public final class LibraryPreferences {
    public enum View {
        LIST,
        GRID,
        FOLDERS,
        /** Films and series with their posters. */
        POSTERS
    }

    public static final Setting.Choice<View> VIEW =
            Setting.choice("library_view", Arrays.asList(View.values()), View.LIST);

    private LibraryPreferences() {}
}

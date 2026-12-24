package dev.kadr;

import android.content.Intent;
import android.net.Uri;

/**
 * The place where opened lists of television channels are handed over. The television area takes
 * them as soon as it is part of the app; until then they are opened like any other playlist.
 */
final class ChannelLists {
    static final String SCREEN = "dev.kadr.SourcesActivity";

    private ChannelLists() {}

    /** Returns false if there is nobody to take the list. */
    static boolean open(Screen screen, Uri list) {
        Intent intent =
                new Intent(Intent.ACTION_VIEW, list)
                        .setClassName(screen, SCREEN)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (screen.getPackageManager().resolveActivity(intent, 0) == null) return false;
        screen.startActivity(intent);
        return true;
    }
}

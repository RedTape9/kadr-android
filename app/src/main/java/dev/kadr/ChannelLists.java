package dev.kadr;

import android.content.Intent;
import android.net.Uri;

/** Hands opened lists of television channels over to the TV sources, which ask before adding. */
final class ChannelLists {
    private ChannelLists() {}

    static void open(Screen screen, Uri list) {
        screen.startActivity(
                new Intent(Intent.ACTION_VIEW, list)
                        .setClass(screen, SourcesActivity.class)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    /** For a list that was shared as text. */
    static void open(Screen screen, String text) {
        screen.startActivity(
                new Intent(Intent.ACTION_SEND)
                        .setClass(screen, SourcesActivity.class)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text));
    }
}

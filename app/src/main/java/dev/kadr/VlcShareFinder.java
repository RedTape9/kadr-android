package dev.kadr;

import android.content.Context;
import android.os.Handler;

import dev.kadr.sources.ServerKind;

import org.videolan.libvlc.*;
import org.videolan.libvlc.interfaces.*;

import java.util.function.Consumer;

/** Finds Windows shares by their NetBIOS names. */
final class VlcShareFinder {
    private final LibVLC vlc;
    private final MediaDiscoverer discoverer;
    private final IMediaList list;

    /**
     * @param found called through the handler
     */
    VlcShareFinder(Context context, Handler handler, Consumer<Found> found) {
        vlc = new LibVLC(context, VlcOptions.quiet());
        discoverer = new MediaDiscoverer(vlc, "dsm-sd");
        list = discoverer.getMediaList();
        if (list != null)
            list.setEventListener(
                    event -> {
                        if (event.type == IMediaList.Event.ItemAdded) report(event.media, found);
                    },
                    handler);
        discoverer.start();
    }

    private static void report(IMedia media, Consumer<Found> found) {
        if (media == null || media.getUri() == null) return;
        String name = media.getMeta(IMedia.Meta.Title);
        String address = media.getUri().toString().replaceFirst("/+$", "");
        found.accept(new Found(ServerKind.SMB, name == null ? "" : name, address));
    }

    void stop() {
        if (list != null) list.setEventListener(null, null);
        discoverer.stop();
        if (list != null) list.release();
        discoverer.release();
        vlc.release();
    }
}

package dev.kadr;

import android.content.Context;
import android.net.wifi.WifiManager;

import org.videolan.libvlc.*;

import java.util.*;

/** Finds Chromecast devices and hands the chosen one to players. Main thread only. */
final class VlcRenderers {
    private final Context context;
    private final WifiManager.MulticastLock multicast;
    private final Map<Renderer, RendererItem> found = new LinkedHashMap<>();
    private final List<RendererDiscoverer> searches = new ArrayList<>();
    private LibVLC vlc;
    private Renderer chosen;
    private RendererItem item;

    VlcRenderers(Context context) {
        this.context = context;
        multicast =
                context.getApplicationContext()
                        .getSystemService(WifiManager.class)
                        .createMulticastLock("Kadr:Renderers");
        multicast.setReferenceCounted(false);
    }

    /** An instance of its own, because that of the player is replaced now and then. */
    void start() {
        if (vlc != null) return;
        multicast.acquire();
        vlc = new LibVLC(context, VlcOptions.quiet());
        RendererDiscoverer.Description[] modules = RendererDiscoverer.list(vlc);
        if (modules == null) return;
        for (var module : modules) {
            RendererDiscoverer search = new RendererDiscoverer(vlc, module.name);
            search.setEventListener(this::handle);
            searches.add(search);
            search.start();
        }
    }

    private void handle(RendererDiscoverer.Event event) {
        RendererItem item = event.getItem();
        if (vlc == null || item == null) return;
        Renderer renderer =
                new Renderer(item.displayName == null ? item.name : item.displayName, item.type);
        if (event.type == RendererDiscoverer.Event.ItemAdded) {
            // The event gives it up as soon as this method returns.
            item.retain();
            release(found.put(renderer, item));
        } else if (event.type == RendererDiscoverer.Event.ItemDeleted)
            release(found.remove(renderer));
    }

    private static void release(RendererItem item) {
        if (item != null) item.release();
    }

    void stop() {
        if (vlc == null) return;
        for (RendererDiscoverer search : searches) {
            search.setEventListener(null);
            search.stop();
        }
        searches.clear();
        found.values().forEach(RendererItem::release);
        found.clear();
        vlc.release();
        vlc = null;
        if (multicast.isHeld()) multicast.release();
    }

    /** The chosen device stays in the list even if it is silent for a while. */
    List<Renderer> found() {
        Set<Renderer> result = new LinkedHashSet<>(found.keySet());
        if (chosen != null) result.add(chosen);
        return new ArrayList<>(result);
    }

    Renderer chosen() {
        return chosen;
    }

    void choose(Renderer renderer) {
        if (Objects.equals(renderer, chosen)) return;
        RendererItem next = renderer == null ? null : found.get(renderer);
        if (renderer != null && next == null) return;
        if (next != null) next.retain();
        release(item);
        item = next;
        chosen = renderer;
    }

    /** Before media is opened, because LibVLC decides then where it goes. */
    void use(MediaPlayer player) {
        player.setRenderer(item);
    }

    void release() {
        stop();
        release(item);
        item = null;
        chosen = null;
    }
}

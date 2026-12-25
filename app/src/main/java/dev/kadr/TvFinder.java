package dev.kadr;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.util.*;

/** Looks for televisions that play videos by DLNA. Main thread only. */
class TvFinder {
    interface Factory {
        TvFinder create(Context context);
    }

    static final String TYPE = "dlna";
    private static final int PATIENCE = 4000, ROUNDS = 15;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Renderer, Television> found = new LinkedHashMap<>();
    private final WifiManager.MulticastLock multicast;
    private Task search;

    TvFinder(Context context) {
        multicast =
                context.getApplicationContext()
                        .getSystemService(WifiManager.class)
                        .createMulticastLock("Kadr:Televisions");
        multicast.setReferenceCounted(false);
    }

    void start() {
        if (search != null) return;
        multicast.acquire();
        Task task = search = new Task();
        new Thread(() -> search(task), "televisions").start();
    }

    private void search(Task task) {
        Web web = new Web(PATIENCE, PATIENCE);
        Set<String> known = new HashSet<>();
        for (int i = 0; i < ROUNDS && !task.cancelled(); i++)
            try {
                Ssdp.search(
                        Television.TARGET,
                        PATIENCE,
                        address -> {
                            if (!known.add(address)) return;
                            Television television = connect(web, address);
                            if (television == null) return;
                            main.post(
                                    () -> {
                                        if (!task.cancelled()) add(television);
                                    });
                        },
                        task);
            } catch (SourceException noNetwork) {
                return;
            }
    }

    private static Television connect(Web web, String address) {
        try {
            return Television.connect(web, address, new Task());
        } catch (SourceException unusable) {
            // Not every device that answers can be told what to play.
            return null;
        }
    }

    void add(Television television) {
        for (Television each : found.values()) if (each.id().equals(television.id())) return;
        String name = television.name();
        for (int i = 2; found.containsKey(new Renderer(name, TYPE)); i++)
            name = television.name() + " (" + i + ")";
        found.put(new Renderer(name, TYPE), television);
    }

    /** Devices found so far stay known, because they may be asked for later. */
    void stop() {
        if (search == null) return;
        search.cancel();
        search = null;
        if (multicast.isHeld()) multicast.release();
    }

    Set<Renderer> found() {
        return found.keySet();
    }

    /** Null for devices of another kind. */
    Television get(Renderer renderer) {
        return found.get(renderer);
    }
}

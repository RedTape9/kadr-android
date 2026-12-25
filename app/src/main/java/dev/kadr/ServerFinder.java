package dev.kadr;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.*;

import dev.kadr.sources.*;

import java.util.*;

/** Looks for servers in the local network for as long as somebody watches. */
class ServerFinder {
    interface Factory {
        ServerFinder create(Context context, Runnable changed);
    }

    private final Map<String, Found> found = new LinkedHashMap<>();
    private final Runnable changed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Context context;
    private WifiManager.MulticastLock multicast;
    private ServiceFinder services;
    private VlcShareFinder shares;
    private DeviceFinder devices;

    ServerFinder(Context context, Runnable changed) {
        this.context = context.getApplicationContext();
        this.changed = changed;
    }

    void start() {
        if (services != null) return;
        multicast =
                context.getSystemService(WifiManager.class).createMulticastLock("Kadr:Servers");
        multicast.acquire();
        services = new ServiceFinder(context, handler, this::add);
        shares = new VlcShareFinder(context, handler, this::add);
        devices = new DeviceFinder(handler, this::add);
    }

    void stop() {
        if (services == null) return;
        services.stop();
        shares.stop();
        devices.stop();
        services = null;
        multicast.release();
    }

    /** One line per server and protocol, even if it was found in several ways. */
    void add(Found server) {
        try {
            String address = server.kind().address(server.address());
            String host = server.kind().host(address);
            String name = server.name().isEmpty() ? host : server.name();
            String key = server.kind() + " " + name.toLowerCase(Locale.ROOT);
            if (found.putIfAbsent(key, new Found(server.kind(), name, address)) == null)
                changed.run();
        } catch (SourceException | RuntimeException unusable) {
            // Names and addresses come from any device in the network.
        }
    }

    List<Found> found() {
        return new ArrayList<>(found.values());
    }
}

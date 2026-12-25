package dev.kadr;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;

import dev.kadr.sources.ServerKind;

import java.net.Inet6Address;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** Finds servers that announce themselves by mDNS (Bonjour, Avahi). */
@SuppressWarnings("deprecation") // The replacements need Android 14.
final class ServiceFinder {
    private record Type(String name, ServerKind kind, String scheme) {}

    private static final List<Type> TYPES =
            List.of(
                    new Type("_smb._tcp", ServerKind.SMB, "smb"),
                    new Type("_sftp-ssh._tcp", ServerKind.SFTP, "sftp"),
                    new Type("_ftp._tcp", ServerKind.FTP, "ftp"),
                    new Type("_nfs._tcp", ServerKind.NFS, "nfs"),
                    new Type("_webdav._tcp", ServerKind.WEBDAV, "http"),
                    new Type("_webdavs._tcp", ServerKind.WEBDAV, "https"));

    private record Waiting(NsdServiceInfo service, Type type) {}

    private final NsdManager manager;
    private final Handler handler;
    private final Consumer<Found> found;
    private final List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
    private final Deque<Waiting> waiting = new ArrayDeque<>();
    private boolean resolving, stopped;

    /**
     * @param found called through the handler
     */
    ServiceFinder(Context context, Handler handler, Consumer<Found> found) {
        this.handler = handler;
        this.found = found;
        manager = context.getSystemService(NsdManager.class);
        if (manager == null) return;
        for (Type type : TYPES) {
            NsdManager.DiscoveryListener listener = new Discovery(type);
            listeners.add(listener);
            manager.discoverServices(type.name, NsdManager.PROTOCOL_DNS_SD, listener);
        }
    }

    void stop() {
        stopped = true;
        for (NsdManager.DiscoveryListener listener : listeners)
            try {
                manager.stopServiceDiscovery(listener);
            } catch (IllegalArgumentException neverStarted) {
                // It failed before.
            }
    }

    /** Older systems resolve only one service at a time. */
    private void next() {
        if (resolving || stopped || waiting.isEmpty()) return;
        resolving = true;
        Waiting next = waiting.remove();
        manager.resolveService(
                next.service,
                new NsdManager.ResolveListener() {
                    public void onResolveFailed(NsdServiceInfo service, int error) {
                        handler.post(() -> resolved(null, next.type));
                    }

                    public void onServiceResolved(NsdServiceInfo service) {
                        handler.post(() -> resolved(service, next.type));
                    }
                });
    }

    private void resolved(NsdServiceInfo service, Type type) {
        resolving = false;
        if (service != null && service.getHost() != null && !stopped)
            found.accept(new Found(type.kind, service.getServiceName(), address(service, type)));
        next();
    }

    static String address(NsdServiceInfo service, String scheme, boolean paths) {
        String host = service.getHost().getHostAddress();
        if (service.getHost() instanceof Inet6Address) host = "[" + host + "]";
        byte[] path = paths ? service.getAttributes().get("path") : null;
        String folder = path == null ? "" : new String(path, StandardCharsets.UTF_8);
        if (!folder.isEmpty() && !folder.startsWith("/")) folder = "/" + folder;
        return scheme + "://" + host + ":" + service.getPort() + folder;
    }

    private static String address(NsdServiceInfo service, Type type) {
        boolean paths = type.kind == ServerKind.WEBDAV || type.kind == ServerKind.NFS;
        return address(service, type.scheme, paths);
    }

    private final class Discovery implements NsdManager.DiscoveryListener {
        private final Type type;

        Discovery(Type type) {
            this.type = type;
        }

        public void onServiceFound(NsdServiceInfo service) {
            handler.post(
                    () -> {
                        waiting.add(new Waiting(service, type));
                        next();
                    });
        }

        public void onDiscoveryStarted(String type) {}

        public void onDiscoveryStopped(String type) {}

        public void onServiceLost(NsdServiceInfo service) {}

        public void onStartDiscoveryFailed(String type, int error) {}

        public void onStopDiscoveryFailed(String type, int error) {}
    }
}

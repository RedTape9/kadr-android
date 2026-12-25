package dev.kadr;

import android.os.Handler;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.util.*;
import java.util.function.Consumer;

/** Finds media servers by the questions they answer. */
final class DeviceFinder {
    private static final int ROUNDS = 3;
    private static final int PATIENCE = 4000;

    private interface Search {
        void run(Task task) throws SourceException;
    }

    private final Handler handler;
    private final Consumer<Found> found;
    private final Web web = new Web(PATIENCE, PATIENCE);
    private final List<Task> running = new ArrayList<>();

    /**
     * @param found called through the handler
     */
    DeviceFinder(Handler handler, Consumer<Found> found) {
        this.handler = handler;
        this.found = found;
        Set<String> known = new HashSet<>();
        start(
                task ->
                        Ssdp.search(
                                Ssdp.MEDIA_SERVER,
                                PATIENCE,
                                address -> {
                                    if (known.add(address)) describe(address, task);
                                },
                                task));
        start(task -> media("Jellyfin", ServerKind.JELLYFIN, task));
        start(task -> media("Emby", ServerKind.EMBY, task));
    }

    private void start(Search search) {
        Task task = new Task();
        running.add(task);
        new Thread(
                        () -> {
                            for (int i = 0; i < ROUNDS && !task.cancelled(); i++)
                                try {
                                    search.run(task);
                                } catch (SourceException noNetwork) {
                                    return;
                                }
                        },
                        "devices")
                .start();
    }

    private void describe(String address, Task task) {
        try {
            DlnaDevice device = DlnaDevice.describe(web, address, new Task());
            add(new Found(ServerKind.DLNA, device.name(), address + "#" + device.id()), task);
        } catch (SourceException unusable) {
            // Not every device that answers has videos.
        }
    }

    private void media(String product, ServerKind kind, Task task) throws SourceException {
        Announcements.search(
                product,
                PATIENCE,
                (name, address) -> add(new Found(kind, name, address), task),
                task);
    }

    private void add(Found server, Task task) {
        handler.post(
                () -> {
                    if (!task.cancelled()) found.accept(server);
                });
    }

    void stop() {
        running.forEach(Task::cancel);
    }
}

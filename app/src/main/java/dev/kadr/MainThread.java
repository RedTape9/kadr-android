package dev.kadr;

import android.os.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Lets a part that lives on the main thread take part from another one. */
final class MainThread implements SyncPart {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final SyncPart part;

    MainThread(SyncPart part) {
        this.part = part;
    }

    static <T> T call(Callable<T> work) throws IOException {
        FutureTask<T> task = new FutureTask<>(work);
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else MAIN.post(task);
        try {
            return task.get();
        } catch (ExecutionException | InterruptedException failure) {
            throw new IOException(failure.getClass().getSimpleName());
        }
    }

    @Override
    public Set<String> types() {
        return part.types();
    }

    @Override
    public Content collect() throws IOException {
        return call(part::collect);
    }

    @Override
    public void apply(List<SyncItem> changed, List<SyncItem> removed) throws IOException {
        call(
                () -> {
                    part.apply(changed, removed);
                    return true;
                });
    }
}

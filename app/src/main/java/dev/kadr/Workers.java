package dev.kadr;

import java.util.concurrent.*;

final class Workers {
    private Workers() {}

    /** Runs one task at a time, in order. Its thread ends when there is nothing to do. */
    static ExecutorService single() {
        ThreadPoolExecutor worker =
                new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        worker.allowCoreThreadTimeOut(true);
        return worker;
    }
}

package dev.kadr;

import static org.junit.Assert.assertTrue;

import java.util.*;
import java.util.function.BooleanSupplier;

public class FakeEngineTest extends MediaEngineContract {
    private final List<FakeEngine> engines = new ArrayList<>();

    @Override
    protected MediaEngine create(MediaEngine.Listener listener) {
        FakeEngine engine = new FakeEngine(listener);
        engine.length = 12_000;
        engines.add(engine);
        return engine;
    }

    @Override
    protected void release(MediaEngine engine) {
        engines.remove((FakeEngine) engine);
    }

    @Override
    protected String media() {
        return "film";
    }

    @Override
    protected String missing() {
        return FakeEngine.MISSING;
    }

    @Override
    protected String recordings() {
        return "recordings";
    }

    @Override
    protected void run(Runnable action) {
        action.run();
    }

    @Override
    protected void await(String expectation, BooleanSupplier condition) {
        for (int i = 0; i < 200 && !condition.getAsBoolean(); i++)
            engines.forEach(engine -> engine.advance(100));
        assertTrue(expectation, condition.getAsBoolean());
    }
}

package dev.kadr;

import android.view.ViewGroup;

final class FakeVideoEngine extends FakeEngine implements VideoEngine {
    boolean released;

    FakeVideoEngine(Listener listener) {
        super(listener);
    }

    @Override
    public void attach(ViewGroup container) {}

    @Override
    public void detach() {}

    @Override
    public void resized() {}

    @Override
    public void release() {
        released = true;
    }
}

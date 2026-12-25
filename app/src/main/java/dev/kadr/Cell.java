package dev.kadr;

import android.view.View;

import java.util.function.Consumer;

/** A view of a list that is reused for different items. */
final class Cell {
    final View root;
    private final Consumer<Object> bind;

    @SuppressWarnings("unchecked")
    <T> Cell(View root, Consumer<T> bind) {
        this.root = root;
        this.bind = (Consumer<Object>) bind;
    }

    void show(Object item) {
        bind.accept(item);
    }
}

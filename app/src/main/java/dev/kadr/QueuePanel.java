package dev.kadr;

import java.util.List;
import java.util.function.Consumer;

/** Rearranges the running queue. */
final class QueuePanel implements OrderList.Actions {
    private final PlayerActivity screen;
    private final Playback playback;
    private final Consumer<String> select;
    private final OrderList list;

    /**
     * @param select plays an entry
     */
    QueuePanel(PlayerActivity screen, Playback playback, Consumer<String> select) {
        this.screen = screen;
        this.playback = playback;
        this.select = select;
        list = new OrderList(screen, this);
    }

    void show() {
        screen.panel.show(screen.getString(R.string.queue), list.view);
        refresh();
    }

    private void refresh() {
        list.show(playback.queue(), playback.current(), true);
        screen.panel.rename(
                screen.getString(R.string.queue_size, playback.queue().size()));
    }

    public void open(String uri) {
        screen.panel.close();
        select.accept(uri);
    }

    public void arranged(List<String> order) {
        playback.arrange(order);
    }

    public void remove(String uri) {
        playback.remove(uri);
        refresh();
    }
}

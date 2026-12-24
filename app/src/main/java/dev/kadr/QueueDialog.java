package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.widget.FrameLayout;

import java.util.List;
import java.util.function.Consumer;

/** Rearranges the running queue. */
final class QueueDialog {
    private QueueDialog() {}

    /**
     * @param select plays an entry
     */
    static AlertDialog show(Screen screen, Playback playback, Consumer<String> select) {
        AlertDialog[] dialog = new AlertDialog[1];
        OrderList[] list = new OrderList[1];
        Runnable refresh =
                () -> {
                    list[0].show(playback.queue(), playback.current(), true);
                    dialog[0].setTitle(
                            screen.getString(R.string.queue_size, playback.queue().size()));
                };
        list[0] =
                new OrderList(
                        screen,
                        new OrderList.Actions() {
                            public void open(String uri) {
                                dialog[0].dismiss();
                                select.accept(uri);
                            }

                            public void arranged(List<String> order) {
                                playback.arrange(order);
                            }

                            public void remove(String uri) {
                                playback.remove(uri);
                                refresh.run();
                            }
                        });
        // Rows only take part in the dialog's height once they are laid out.
        FrameLayout box = new FrameLayout(screen);
        int height = Math.min(playback.queue().size() * 64, 420);
        box.addView(list[0].view, MATCH_PARENT, screen.dp(height));
        dialog[0] =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.queue)
                        .setView(box)
                        .setPositiveButton(R.string.done, null)
                        .create();
        refresh.run();
        dialog[0].show();
        return dialog[0];
    }
}

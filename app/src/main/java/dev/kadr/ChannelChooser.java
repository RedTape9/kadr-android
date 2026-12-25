package dev.kadr;

import android.app.AlertDialog;
import android.widget.EditText;

import java.util.List;
import java.util.function.Consumer;

/** Lets the user find a channel by its name, or by nothing at all. */
final class ChannelChooser {
    private static final int MOST = 60;

    private ChannelChooser() {}

    static void ask(Screen screen, int title, Consumer<IptvEntry> done) {
        Form form = new Form(screen, screen.getString(title));
        EditText name = form.field(R.string.record_channel, "", Form.NAME);
        form.show(
                R.string.search,
                () -> {
                    find(screen, Form.text(name), done);
                    return true;
                });
    }

    private static void find(Screen screen, String name, Consumer<IptvEntry> done) {
        IptvFilter filter = IptvFilter.of(IptvKind.CHANNEL).search(name);
        screen.app()
                .iptv
                .read(
                        catalog -> catalog.page(filter, 0, MOST),
                        List.<IptvEntry>of(),
                        found -> {
                            if (screen.isDestroyed()) return;
                            if (found.isEmpty()) screen.toast(R.string.search_empty);
                            else choose(screen, found, done);
                        });
    }

    private static void choose(Screen screen, List<IptvEntry> channels, Consumer<IptvEntry> done) {
        String[] labels = new String[channels.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = channels.get(i).name();
        new AlertDialog.Builder(screen)
                .setTitle(R.string.record_channel)
                .setItems(labels, (dialog, index) -> done.accept(channels.get(index)))
                .show();
    }
}

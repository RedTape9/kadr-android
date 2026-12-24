package dev.kadr;

import android.app.AlertDialog;
import android.widget.TextView;

import dev.kadr.iptv.*;

import java.util.*;

/** Leads from a series to one of its episodes. */
final class SeriesDialog {
    private final Screen screen;
    private final IptvEntry series;

    SeriesDialog(Screen screen, IptvEntry series) {
        this.screen = screen;
        this.series = series;
    }

    void show() {
        TextView status = screen.text(screen.getString(R.string.iptv_updating), 15, Screen.MUTED);
        screen.pad(status, 22, 22);
        Task[] task = new Task[1];
        AlertDialog waiting =
                new AlertDialog.Builder(screen)
                        .setTitle(series.name())
                        .setView(status)
                        .setNegativeButton(R.string.cancel, (dialog, button) -> task[0].cancel())
                        .show();
        task[0] =
                screen.app()
                        .iptv
                        .seasons(
                                series,
                                new IptvListener<>() {
                                    public void done(List<Season> seasons) {
                                        if (screen.isDestroyed()) return;
                                        waiting.dismiss();
                                        if (seasons.isEmpty()) screen.toast(R.string.iptv_nothing);
                                        else if (seasons.size() == 1) episodes(seasons.get(0));
                                        else choose(seasons);
                                    }

                                    public void failed(IptvException failure) {
                                        if (screen.isDestroyed()) return;
                                        waiting.dismiss();
                                        if (failure.reason() != IptvException.Reason.CANCELLED)
                                            screen.toast(IptvTexts.failure(screen, failure));
                                    }
                                });
    }

    private void choose(List<Season> seasons) {
        String[] labels = new String[seasons.size()];
        for (int i = 0; i < labels.length; i++)
            labels[i] = screen.getString(R.string.iptv_season, seasons.get(i).number());
        new AlertDialog.Builder(screen)
                .setTitle(series.name())
                .setItems(labels, (dialog, index) -> episodes(seasons.get(index)))
                .show();
    }

    private void episodes(Season season) {
        List<Episode> episodes = season.episodes();
        String[] labels = new String[episodes.size()];
        for (int i = 0; i < labels.length; i++) {
            Episode episode = episodes.get(i);
            labels[i] =
                    episode.title().isEmpty()
                            ? screen.getString(R.string.iptv_episode, episode.number())
                            : episode.number() + "  ·  " + episode.title();
        }
        new AlertDialog.Builder(screen)
                .setTitle(series.name())
                .setItems(
                        labels,
                        (dialog, index) ->
                                LiveLayer.open(
                                        screen,
                                        new LiveRequest(null, 0, series, episodes.get(index))))
                .show();
    }
}

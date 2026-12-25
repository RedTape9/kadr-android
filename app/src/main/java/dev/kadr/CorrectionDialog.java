package dev.kadr;

import android.app.AlertDialog;
import android.widget.*;

import java.util.*;

/** Lets the user say what a video really is. */
final class CorrectionDialog {
    private final Screen screen;
    private final Titles.Title title;
    private final Metadata metadata;
    private MediaWork.Kind kind;
    private int season = -1, episode = -1;

    CorrectionDialog(Screen screen, Titles.Title title) {
        this.screen = screen;
        this.title = title;
        metadata = screen.app().metadata;
    }

    void menu() {
        List<Integer> labels = new ArrayList<>(List.of(R.string.title_correct));
        if (title.work() != null) labels.add(R.string.title_reset);
        new AlertDialog.Builder(screen)
                .setTitle(TitleTexts.name(screen, title))
                .setItems(
                        labels.stream().map(screen::getString).toArray(String[]::new),
                        (dialog, index) -> {
                            if (index == 0) ask();
                            else metadata.reset(title);
                        })
                .show();
    }

    private static int number(EditText field) {
        String text = Form.text(field);
        return text.isEmpty() || text.length() > 4 ? 0 : Integer.parseInt(text);
    }

    private void ask() {
        Form form = new Form(screen, screen.getString(R.string.title_correct));
        EditText name = form.field(R.string.title_name, title.name(), Form.NAME);
        EditText year =
                form.field(
                        R.string.title_year,
                        title.year() > 0 ? TitleTexts.year(title.year()) : "",
                        Form.NUMBER);
        Spinner type =
                form.choice(
                        R.string.title_type,
                        new String[] {
                            screen.getString(R.string.title_movie),
                            screen.getString(R.string.title_series)
                        },
                        title.series() ? 1 : 0);
        Titles.Part only = title.parts().size() == 1 ? title.parts().get(0) : null;
        EditText seasons =
                only == null
                        ? null
                        : form.field(
                                R.string.title_season,
                                title.series() ? "" + only.season() : "",
                                Form.NUMBER);
        EditText episodes =
                only == null
                        ? null
                        : form.field(
                                R.string.title_episode,
                                title.series() ? "" + only.number() : "",
                                Form.NUMBER);
        boolean online = metadata.online();
        form.note(online ? R.string.title_correct_hint : R.string.title_correct_offline);
        form.show(
                online ? R.string.search : R.string.save,
                () -> {
                    if (Form.text(name).isEmpty())
                        return form.invalid(name, R.string.title_name_missing);
                    kind =
                            type.getSelectedItemPosition() == 1
                                    ? MediaWork.Kind.SERIES
                                    : MediaWork.Kind.MOVIE;
                    if (only != null && kind == MediaWork.Kind.SERIES) {
                        season = number(seasons);
                        episode = number(episodes);
                    }
                    if (online) search(Form.text(name), number(year));
                    else choose(plain(Form.text(name), number(year)));
                    return true;
                });
    }

    /** Known by its name alone. */
    private MediaWork plain(String name, int year) {
        return new MediaWork(
                new MediaWork.Ref(
                        MediaWork.Origin.FILE, kind, SearchText.key(name) + " " + year),
                name,
                "",
                year,
                "",
                0,
                List.of(),
                List.of(),
                "",
                "",
                0,
                "");
    }

    private void choose(MediaWork work) {
        metadata.choose(title, work, season, episode);
    }

    private void search(String name, int year) {
        metadata.search(
                kind,
                name,
                year,
                (found, failure) -> {
                    if (screen.isDestroyed()) return;
                    if (failure != null) screen.toast(TitleTexts.problem(screen, failure));
                    else results(name, year, found);
                });
    }

    private void results(String name, int year, List<MediaWork> found) {
        List<MediaWork> options = new ArrayList<>(found);
        options.add(plain(name, year));
        String[] labels = new String[options.size()];
        for (int i = 0; i < found.size(); i++) labels[i] = TitleTexts.nameAndYear(found.get(i));
        labels[found.size()] = screen.getString(R.string.title_plain, name);
        new AlertDialog.Builder(screen)
                .setTitle(found.isEmpty() ? R.string.online_nothing : R.string.title_correct)
                .setItems(labels, (dialog, index) -> choose(options.get(index)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}

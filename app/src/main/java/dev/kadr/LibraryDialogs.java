package dev.kadr;

import android.app.AlertDialog;
import android.content.Context;
import android.net.Uri;
import android.text.InputType;
import android.widget.EditText;

import java.util.*;
import java.util.function.*;

/** Everything the library asks. */
final class LibraryDialogs {
    private final LibraryActivity screen;

    LibraryDialogs(LibraryActivity screen) {
        this.screen = screen;
    }

    private <T> void choose(
            int title, List<T> options, T current, Function<T, String> label, Consumer<T> save) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setSingleChoiceItems(
                        options.stream().map(label).toArray(String[]::new),
                        options.indexOf(current),
                        (dialog, i) -> {
                            dialog.dismiss();
                            save.accept(options.get(i));
                        })
                .show();
    }

    private <T> void choose(int title, Setting.Choice<T> setting, BiFunction<Context, T, String> label) {
        Settings settings = screen.app().settings;
        choose(
                title,
                setting.options(),
                settings.get(setting),
                option -> label.apply(screen, option),
                option -> {
                    settings.set(setting, option);
                    screen.refresh();
                });
    }

    void sort() {
        choose(R.string.sort_order, Preferences.SORT, Texts::sort);
    }

    void view() {
        choose(R.string.view, LibraryPreferences.VIEW, FilterTexts::view);
    }

    void filter(Filter filter, Consumer<Filter> save) {
        List<MediaFolder> folders = screen.app().files.folders();
        int[] titles = {
            R.string.filter_progress,
            R.string.filter_quality,
            R.string.filter_length,
            R.string.filter_folder
        };
        String[] values = {
            FilterTexts.progress(screen, filter.progress()),
            FilterTexts.quality(screen, filter.quality()),
            FilterTexts.length(screen, filter.length()),
            FilterTexts.folder(screen, filter.folder())
        };
        String[] rows = new String[folders.isEmpty() ? 3 : 4];
        for (int i = 0; i < rows.length; i++)
            rows[i] = screen.getString(R.string.filter_row, screen.getString(titles[i]), values[i]);
        // Every choice is applied at once and leads back here.
        Consumer<Filter> next =
                changed -> {
                    save.accept(changed);
                    filter(changed, save);
                };
        AlertDialog.Builder dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.filter)
                        .setItems(
                                rows,
                                (d, i) -> {
                                    if (i == 0)
                                        choose(
                                                titles[0],
                                                Arrays.asList(Filter.Progress.values()),
                                                filter.progress(),
                                                v -> FilterTexts.progress(screen, v),
                                                v -> next.accept(filter.with(v)));
                                    else if (i == 1)
                                        choose(
                                                titles[1],
                                                Arrays.asList(Filter.Quality.values()),
                                                filter.quality(),
                                                v -> FilterTexts.quality(screen, v),
                                                v -> next.accept(filter.with(v)));
                                    else if (i == 2)
                                        choose(
                                                titles[2],
                                                Arrays.asList(Filter.Length.values()),
                                                filter.length(),
                                                v -> FilterTexts.length(screen, v),
                                                v -> next.accept(filter.with(v)));
                                    else
                                        choose(
                                                titles[3],
                                                options(folders),
                                                filter.folder(),
                                                v -> FilterTexts.folder(screen, v),
                                                v -> next.accept(filter.withFolder(v)));
                                })
                        .setPositiveButton(R.string.done, null);
        if (filter.active())
            dialog.setNegativeButton(
                    R.string.filter_reset,
                    (d, button) ->
                            save.accept(Filter.NONE.withFavorites(filter.favorites())));
        dialog.show();
    }

    private static List<String> options(List<MediaFolder> folders) {
        List<String> options = new ArrayList<>();
        options.add("");
        for (MediaFolder folder : folders) options.add(folder.uri());
        return options;
    }

    void link() {
        EditText url = new EditText(screen);
        url.setHint(R.string.link_hint);
        url.setSingleLine();
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.open_link)
                        .setMessage(R.string.link_privacy)
                        .setView(url)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.open, null)
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String value = url.getText().toString().trim();
                            if (!Library.stream(value)) {
                                url.setError(screen.getString(R.string.link_invalid));
                                return;
                            }
                            Uri uri = Uri.parse(value);
                            screen.app()
                                    .library
                                    .add(
                                            value,
                                            uri.getHost()
                                                    + (uri.getPath() == null ? "" : uri.getPath()));
                            dialog.dismiss();
                            screen.play(value, Collections.singletonList(value));
                        });
    }

    void missing(Video video) {
        new AlertDialog.Builder(screen)
                .setTitle(Texts.title(screen, video))
                .setMessage(R.string.file_missing_hint)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.remove_from_library,
                        (d, button) -> {
                            screen.app().forget(video.uri());
                            screen.refresh();
                        })
                .show();
    }

    void remove(Collection<String> uris, Runnable done) {
        List<String> all = new ArrayList<>(uris);
        new AlertDialog.Builder(screen)
                .setTitle(R.string.remove_from_library)
                .setMessage(
                        screen.getResources()
                                .getQuantityString(
                                        R.plurals.remove_confirm, all.size(), all.size()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.remove,
                        (d, button) -> {
                            all.forEach(screen.app()::forget);
                            done.run();
                        })
                .show();
    }

    void leave(MediaFolder folder) {
        new AlertDialog.Builder(screen)
                .setTitle(folder.name())
                .setMessage(R.string.folder_remove_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.remove, (d, button) -> screen.app().sync.leave(folder))
                .show();
    }
}

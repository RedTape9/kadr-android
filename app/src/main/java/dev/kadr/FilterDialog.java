package dev.kadr;

import android.app.AlertDialog;

import java.util.*;
import java.util.function.*;

/** Edits a filter. Every choice is applied at once and leads back to the overview. */
final class FilterDialog {
    private final Screen screen;
    private final Consumer<Filter> save;
    private final Consumer<Filter> keep;

    private FilterDialog(Screen screen, Consumer<Filter> save, Consumer<Filter> keep) {
        this.screen = screen;
        this.save = save;
        this.keep = keep;
    }

    /**
     * @param keep makes a dynamic playlist from the filter; null if that is not offered
     */
    static void show(Screen screen, Filter filter, Consumer<Filter> save, Consumer<Filter> keep) {
        new FilterDialog(screen, save, keep).show(filter);
    }

    private String row(int title, String value) {
        return screen.getString(R.string.filter_row, screen.getString(title), value);
    }

    private void show(Filter filter) {
        List<String> rows = new ArrayList<>();
        rows.add(row(R.string.filter_progress, FilterTexts.progress(screen, filter.progress())));
        rows.add(row(R.string.filter_quality, FilterTexts.quality(screen, filter.quality())));
        rows.add(row(R.string.filter_length, FilterTexts.length(screen, filter.length())));
        rows.add(
                row(
                        R.string.favorites,
                        screen.getString(
                                filter.favorites() ? R.string.filter_only : R.string.filter_any)));
        if (!screen.app().files.folders().isEmpty())
            rows.add(row(R.string.filter_folder, FilterTexts.folder(screen, filter.folder())));
        AlertDialog.Builder dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.filter)
                        .setItems(rows.toArray(new String[0]), (d, row) -> edit(filter, row))
                        .setPositiveButton(R.string.done, null);
        if (!filter.equals(Filter.NONE)) {
            dialog.setNegativeButton(R.string.filter_reset, (d, b) -> save.accept(Filter.NONE));
            if (keep != null)
                dialog.setNeutralButton(R.string.filter_keep, (d, b) -> keep.accept(filter));
        }
        dialog.show();
    }

    private void edit(Filter filter, int row) {
        switch (row) {
            case 0 ->
                    choose(
                            R.string.filter_progress,
                            Arrays.asList(Filter.Progress.values()),
                            filter.progress(),
                            value -> FilterTexts.progress(screen, value),
                            filter::with);
            case 1 ->
                    choose(
                            R.string.filter_quality,
                            Arrays.asList(Filter.Quality.values()),
                            filter.quality(),
                            value -> FilterTexts.quality(screen, value),
                            filter::with);
            case 2 ->
                    choose(
                            R.string.filter_length,
                            Arrays.asList(Filter.Length.values()),
                            filter.length(),
                            value -> FilterTexts.length(screen, value),
                            filter::with);
            case 3 ->
                    choose(
                            R.string.favorites,
                            Arrays.asList(false, true),
                            filter.favorites(),
                            only ->
                                    screen.getString(
                                            only ? R.string.filter_only : R.string.filter_any),
                            filter::withFavorites);
            default -> {
                List<String> options = new ArrayList<>(List.of(""));
                for (MediaFolder folder : screen.app().files.folders()) options.add(folder.uri());
                choose(
                        R.string.filter_folder,
                        options,
                        filter.folder(),
                        value -> FilterTexts.folder(screen, value),
                        filter::withFolder);
            }
        }
    }

    private <T> void choose(
            int title,
            List<T> options,
            T current,
            Function<T, String> label,
            Function<T, Filter> change) {
        Choice.show(
                screen,
                title,
                options,
                current,
                label,
                value -> {
                    Filter changed = change.apply(value);
                    save.accept(changed);
                    show(changed);
                });
    }
}

package dev.kadr;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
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

    private <T> void choose(int title, Setting.Choice<T> setting, BiFunction<Context, T, String> label) {
        Settings settings = screen.app().settings;
        Choice.show(
                screen,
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

    void link() {
        EditText url = new EditText(screen);
        url.setHint(R.string.link_hint);
        url.setSingleLine();
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog.Builder builder =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.open_link)
                        .setMessage(R.string.link_privacy)
                        .setView(url)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.open, null);
        PhoneInput phone = new PhoneInput(screen, screen.getString(R.string.open_link));
        phone.add(url, screen.getString(R.string.link_hint));
        phone.offer(builder);
        AlertDialog dialog = builder.show();
        phone.connect(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String value = url.getText().toString().trim();
                            if (!Links.playable(value)) {
                                url.setError(screen.getString(R.string.open_unsupported));
                                return;
                            }
                            dialog.dismiss();
                            open(Uri.parse(value));
                        });
    }

    /** Takes the same way as links from other apps, because it may be a playlist. */
    private void open(Uri link) {
        screen.startActivity(
                new Intent(Intent.ACTION_VIEW, link).setClass(screen, OpenActivity.class));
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

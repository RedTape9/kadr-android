package dev.kadr;

import android.app.AlertDialog;
import android.widget.EditText;

import java.util.*;
import java.util.function.Consumer;

/** Everything the user can change about one or many entries of a list. */
final class EntryMenus {
    private static final int[] SHIFTS = {-180, -120, -60, -30, 0, 30, 60, 120, 180};
    private final Screen screen;
    private final Iptv iptv;
    private final Runnable changed;

    /** Lets the next click on the list decide where the entries go. */
    interface Mover {
        void move(List<IptvEntry> entries);
    }

    private final Mover mover;

    /**
     * @param changed the list has to be read again
     * @param mover null where the order cannot be changed
     */
    EntryMenus(Screen screen, Runnable changed, Mover mover) {
        this.screen = screen;
        this.changed = changed;
        this.mover = mover;
        iptv = screen.app().iptv;
    }

    private void change(Consumer<IptvCustom> change) {
        iptv.change(change, changed);
    }

    private void lists(Consumer<IptvLists> change) {
        iptv.lists(
                lists -> {
                    change.accept(lists);
                    return true;
                },
                false,
                done -> changed.run());
    }

    private final class Menu {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        void row(boolean shown, int label, Runnable action) {
            if (!shown) return;
            labels.add(screen.getString(label));
            actions.add(action);
        }

        void show(String title) {
            new AlertDialog.Builder(screen)
                    .setTitle(title)
                    .setItems(
                            labels.toArray(new String[0]),
                            (dialog, index) -> actions.get(index).run())
                    .show();
        }
    }

    /**
     * @param filter the list the entry is shown in
     * @param select starts choosing several entries with this one, or null
     */
    void one(IptvEntry entry, IptvFilter filter, Runnable select) {
        boolean channel = entry.kind() == IptvKind.CHANNEL;
        boolean group = entry.kind() == IptvKind.GROUP;
        List<IptvEntry> single = List.of(entry);
        Menu menu = new Menu();
        menu.row(
                !group,
                entry.favorite() ? R.string.favorite_remove : R.string.favorite_add,
                () -> change(custom -> custom.favorite(entry, !entry.favorite())));
        menu.row(
                entry.kind() == IptvKind.MOVIE,
                R.string.download,
                () -> DownloadsActivity.add(screen, Origins.movie(entry), entry.name()));
        menu.row(!group && select != null, R.string.iptv_select, select);
        menu.row(!group, R.string.iptv_group_add, () -> pick(single, filter, false));
        menu.row(true, R.string.iptv_rename, () -> rename(entry));
        menu.row(channel, R.string.iptv_number, () -> renumber(single));
        menu.row(
                sortable(filter) && mover != null,
                R.string.iptv_move,
                () -> mover.move(single));
        menu.row(channel, R.string.iptv_guide_assign, () -> guide(entry));
        menu.row(channel, R.string.iptv_shift, () -> shift(entry));
        menu.row(channel, R.string.iptv_separate, () -> change(custom -> custom.separate(entry)));
        menu.row(
                filter.list() != 0,
                R.string.iptv_group_remove,
                () -> lists(lists -> lists.remove(filter.list(), single)));
        menu.row(
                true,
                entry.locked() ? R.string.profile_allow : R.string.profile_lock,
                () -> lock(single, !entry.locked()));
        menu.row(
                true,
                entry.hidden() ? R.string.iptv_show : R.string.iptv_hide,
                () -> change(custom -> custom.hide(entry, !entry.hidden())));
        menu.show(entry.name());
    }

    private void lock(List<IptvEntry> entries, boolean locked) {
        iptv.parental.ask(screen, () -> iptv.parental.lock(entries, locked, changed));
    }

    /** Searches and recently watched channels have an order of their own. */
    private static boolean sortable(IptvFilter filter) {
        return filter.text().isEmpty() && !filter.recent();
    }

    void many(List<IptvEntry> entries, IptvFilter filter, Runnable done) {
        boolean channels = filter.kind() == IptvKind.CHANNEL;
        Menu menu = new Menu();
        menu.row(
                channels && entries.size() > 1 && entries.size() <= MultiLimit.MOST,
                R.string.multi_watch,
                () -> {
                    MultiActivity.open(screen, entries);
                    done.run();
                });
        menu.row(true, R.string.favorite_add, () -> all(entries, done, (c, e) -> c.favorite(e, true)));
        menu.row(
                true,
                R.string.favorite_remove,
                () -> all(entries, done, (c, e) -> c.favorite(e, false)));
        menu.row(
                true,
                R.string.profile_lock,
                () -> {
                    lock(entries, true);
                    done.run();
                });
        menu.row(
                true,
                R.string.iptv_group_add,
                () -> {
                    pick(entries, filter, false);
                    done.run();
                });
        menu.row(
                true,
                R.string.iptv_group_move,
                () -> {
                    pick(entries, filter, true);
                    done.run();
                });
        menu.row(sortable(filter), R.string.iptv_move, () -> mover.move(entries));
        menu.row(
                sortable(filter),
                R.string.iptv_sort_names,
                () -> {
                    List<IptvEntry> sorted = new ArrayList<>(entries);
                    sorted.sort(
                            Comparator.comparing(IptvEntry::name, java.text.Collator.getInstance()));
                    if (filter.list() != 0) lists(lists -> lists.reorder(filter.list(), sorted));
                    else change(custom -> custom.reorder(sorted));
                    done.run();
                });
        menu.row(
                channels,
                R.string.iptv_number,
                () -> {
                    renumber(entries);
                    done.run();
                });
        menu.row(
                true,
                R.string.iptv_replace,
                () -> {
                    replace(entries);
                    done.run();
                });
        menu.row(
                channels && entries.size() > 1,
                R.string.iptv_combine,
                () -> {
                    change(custom -> custom.merge(entries));
                    done.run();
                });
        menu.row(
                filter.list() != 0,
                R.string.iptv_group_remove,
                () -> {
                    lists(lists -> lists.remove(filter.list(), entries));
                    done.run();
                });
        menu.row(true, R.string.iptv_hide, () -> all(entries, done, (c, e) -> c.hide(e, true)));
        menu.row(
                filter.hidden(),
                R.string.iptv_show,
                () -> all(entries, done, (c, e) -> c.hide(e, false)));
        menu.show(
                screen.getResources()
                        .getQuantityString(R.plurals.iptv_selected, entries.size(), entries.size()));
    }

    private void all(
            List<IptvEntry> entries,
            Runnable done,
            java.util.function.BiConsumer<IptvCustom, IptvEntry> each) {
        change(custom -> custom.all(entries, entry -> each.accept(custom, entry)));
        done.run();
    }

    private void rename(IptvEntry entry) {
        Form form = new Form(screen, screen.getString(R.string.iptv_rename));
        EditText name = form.field(R.string.iptv_name, entry.name(), Form.NAME);
        form.note(R.string.iptv_rename_hint);
        form.show(
                R.string.iptv_save,
                () -> {
                    change(custom -> custom.rename(entry, Form.text(name)));
                    return true;
                });
    }

    private void renumber(List<IptvEntry> channels) {
        Form form = new Form(screen, screen.getString(R.string.iptv_number));
        int known = channels.get(0).number();
        EditText number =
                form.field(
                        channels.size() == 1 ? R.string.iptv_number : R.string.iptv_number_first,
                        known > 0 ? "" + known : "",
                        Form.NUMBER);
        form.note(R.string.iptv_number_hint);
        form.show(
                R.string.iptv_save,
                () -> {
                    String typed = Form.text(number);
                    if (typed.length() > 5) return form.invalid(number, R.string.iptv_number_long);
                    if (typed.isEmpty())
                        change(
                                custom ->
                                        custom.all(
                                                channels, channel -> custom.renumber(channel, null)));
                    else change(custom -> custom.renumber(channels, Integer.parseInt(typed)));
                    return true;
                });
    }

    private void replace(List<IptvEntry> entries) {
        Form form = new Form(screen, screen.getString(R.string.iptv_replace));
        EditText text = form.field(R.string.iptv_replace_text, "", Form.NAME);
        EditText by = form.field(R.string.iptv_replace_by, "", Form.NAME);
        form.show(
                R.string.iptv_save,
                () -> {
                    if (Form.text(text).isEmpty()) return form.invalid(text, R.string.iptv_missing);
                    change(custom -> custom.replace(entries, Form.text(text), Form.text(by)));
                    return true;
                });
    }

    /**
     * Asks for one of the user's own groups.
     *
     * @param move whether the entries leave the list they are in now
     */
    private void pick(List<IptvEntry> entries, IptvFilter from, boolean move) {
        iptv.<List<IptvList>>lists(
                IptvLists::list,
                List.of(),
                known -> {
                    if (screen.isDestroyed()) return;
                    List<String> names = new ArrayList<>();
                    names.add("＋  " + screen.getString(R.string.iptv_group_new));
                    for (IptvList list : known) names.add(list.name());
                    new AlertDialog.Builder(screen)
                            .setTitle(move ? R.string.iptv_group_move : R.string.iptv_group_add)
                            .setItems(
                                    names.toArray(new String[0]),
                                    (dialog, index) -> {
                                        if (index > 0)
                                            put(known.get(index - 1).id(), entries, from, move);
                                        else
                                            name(
                                                    "",
                                                    name ->
                                                            lists(
                                                                    lists ->
                                                                            put(
                                                                                    lists,
                                                                                    lists.create(name),
                                                                                    entries,
                                                                                    from,
                                                                                    move)));
                                    })
                            .show();
                });
    }

    private void put(long list, List<IptvEntry> entries, IptvFilter from, boolean move) {
        lists(lists -> put(lists, list, entries, from, move));
    }

    private void put(
            IptvLists lists, long list, List<IptvEntry> entries, IptvFilter from, boolean move) {
        lists.add(list, entries);
        if (!move || from.list() == list) return;
        if (from.list() != 0) lists.remove(from.list(), entries);
        // Hidden entries stay visible in the user's own groups.
        else iptv.change(custom -> custom.all(entries, e -> custom.hide(e, true)), changed);
    }

    private void name(String known, Consumer<String> save) {
        Form form = new Form(screen, screen.getString(R.string.iptv_group_new));
        EditText name = form.field(R.string.iptv_name, known, Form.NAME);
        form.show(
                R.string.iptv_save,
                () -> {
                    if (Form.text(name).isEmpty()) return form.invalid(name, R.string.iptv_missing);
                    save.accept(Form.text(name));
                    return true;
                });
    }

    /** Changes one of the user's own groups. */
    void group(IptvList list) {
        Menu menu = new Menu();
        menu.row(
                true,
                R.string.iptv_rename,
                () -> name(list.name(), name -> lists(lists -> lists.rename(list.id(), name))));
        menu.row(true, R.string.iptv_delete, () -> lists(lists -> lists.delete(list.id())));
        menu.show(list.name());
    }

    private void shift(IptvEntry channel) {
        String[] labels = new String[SHIFTS.length + 1];
        labels[0] = screen.getString(R.string.iptv_shift_list);
        for (int i = 0; i < SHIFTS.length; i++)
            labels[i + 1] =
                    screen.getString(R.string.iptv_minutes, Texts.signed(screen, SHIFTS[i]));
        new AlertDialog.Builder(screen)
                .setTitle(R.string.iptv_shift)
                .setItems(
                        labels,
                        (dialog, index) ->
                                change(
                                        custom ->
                                                custom.shift(
                                                        channel,
                                                        index == 0 ? null : SHIFTS[index - 1])))
                .show();
    }

    private void guide(IptvEntry channel) {
        iptv.<List<GuideInfo>>guides(
                IptvGuides::list,
                List.of(),
                guides -> {
                    if (screen.isDestroyed()) return;
                    if (guides.isEmpty()) {
                        screen.toast(R.string.iptv_guides_none);
                        return;
                    }
                    if (guides.size() == 1) {
                        search(channel, guides.get(0));
                        return;
                    }
                    String[] names = new String[guides.size()];
                    for (int i = 0; i < names.length; i++) names[i] = guides.get(i).name();
                    new AlertDialog.Builder(screen)
                            .setTitle(R.string.iptv_guides)
                            .setItems(names, (dialog, index) -> search(channel, guides.get(index)))
                            .show();
                });
    }

    private void search(IptvEntry channel, GuideInfo guide) {
        Form form = new Form(screen, screen.getString(R.string.iptv_guide_assign));
        EditText text = form.field(R.string.iptv_guide_search, channel.name(), Form.NAME);
        form.show(
                R.string.search,
                () -> {
                    iptv.<List<GuideChannel>>guides(
                            guides -> guides.channels(guide.id(), Form.text(text), 0, 200),
                            List.of(),
                            found -> {
                                if (!screen.isDestroyed()) assign(channel, found);
                            });
                    return true;
                });
    }

    private void assign(IptvEntry channel, List<GuideChannel> found) {
        String[] labels = new String[found.size() + 1];
        labels[0] = screen.getString(R.string.iptv_guide_auto);
        for (int i = 0; i < found.size(); i++)
            labels[i + 1] = found.get(i).name() + "  ·  " + found.get(i).key();
        new AlertDialog.Builder(screen)
                .setTitle(channel.name())
                .setItems(
                        labels,
                        (dialog, index) ->
                                iptv.change(
                                        custom ->
                                                custom.assignGuide(
                                                        channel,
                                                        index == 0 ? null : found.get(index - 1)),
                                        () -> {
                                            changed.run();
                                            iptv.completeGuides(loaded());
                                        }))
                .show();
    }

    private IptvListener<List<GuideResult>> loaded() {
        return new IptvListener<>() {
            public void done(List<GuideResult> result) {
                if (!result.isEmpty() && !screen.isDestroyed()) changed.run();
            }

            public void failed(dev.kadr.iptv.IptvException failure) {
                if (!screen.isDestroyed()) screen.toast(IptvTexts.failure(screen, failure));
            }
        };
    }
}

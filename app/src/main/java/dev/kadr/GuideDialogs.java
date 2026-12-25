package dev.kadr;

import android.app.AlertDialog;
import android.widget.*;

import dev.kadr.iptv.IptvException;

import java.util.*;

/** Shows and changes programme guides. */
final class GuideDialogs {
    private static final int[] SHIFTS = {
        -720, -360, -180, -120, -60, -30, 0, 30, 60, 120, 180, 360, 720
    };
    private final SourcesActivity screen;
    private final SourceForms forms;
    private final Iptv iptv;

    GuideDialogs(SourcesActivity screen, SourceForms forms) {
        this.screen = screen;
        this.forms = forms;
        iptv = screen.app().iptv;
    }

    void browse() {
        iptv.<List<GuideInfo>>guides(
                IptvGuides::list,
                List.of(),
                guides -> {
                    if (!screen.isDestroyed()) show(guides);
                });
    }

    private void show(List<GuideInfo> guides) {
        AlertDialog.Builder dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.iptv_guides)
                        .setPositiveButton(R.string.iptv_guide_add, (d, button) -> add(null))
                        .setNegativeButton(R.string.cancel, null);
        if (guides.isEmpty()) dialog.setMessage(R.string.iptv_guides_empty);
        else {
            String[] names = new String[guides.size()];
            for (int i = 0; i < names.length; i++) names[i] = describe(guides.get(i));
            dialog.setItems(names, (d, i) -> menu(guides, i));
        }
        dialog.show();
    }

    private String describe(GuideInfo guide) {
        String updated =
                guide.updated() == 0
                        ? screen.getString(R.string.iptv_not_loaded)
                        : screen.getString(
                                R.string.iptv_updated,
                                Texts.dateAndTime(screen, guide.updated()));
        return guide.name() + "\n" + updated;
    }

    /**
     * @param source whose channels it is for, or null for all sources
     */
    void add(IptvSourceInfo source) {
        long id = source == null ? 0 : source.id();
        forms.guide(
                access ->
                        add(
                                source == null
                                        ? android.net.Uri.parse(access.address()).getHost()
                                        : source.name(),
                                access,
                                id),
                () -> screen.pickGuide(id));
    }

    void add(String name, IptvAccess access, long source) {
        run(listener -> iptv.addGuide(name, access, source, listener));
    }

    private interface Loading {
        dev.kadr.iptv.Task start(IptvListener<GuideResult> listener);
    }

    private void run(Loading loading) {
        TextView status =
                screen.text(screen.getString(R.string.iptv_updating), 15, screen.palette.muted());
        AlertDialog[] waiting = new AlertDialog[1];
        waiting[0] =
                screen.waiting(
                        status,
                        loading.start(
                                new IptvListener<>() {
                                    @Override
                                    public void progress(long bytes, long total) {
                                        status.setText(
                                                IptvTexts.progress(
                                                        screen, new Iptv.Progress(bytes, total)));
                                    }

                                    public void done(GuideResult result) {
                                        if (screen.isDestroyed()) return;
                                        waiting[0].dismiss();
                                        screen.tell(
                                                R.string.iptv_guides,
                                                screen.getResources()
                                                        .getQuantityString(
                                                                R.plurals.iptv_programmes,
                                                                result.programmes(),
                                                                result.programmes()));
                                    }

                                    public void failed(IptvException failure) {
                                        if (screen.isDestroyed()) return;
                                        waiting[0].dismiss();
                                        if (failure.reason() != IptvException.Reason.CANCELLED)
                                            screen.tell(
                                                    R.string.iptv_guides,
                                                    IptvTexts.failure(screen, failure));
                                    }
                                }));
    }

    private void menu(List<GuideInfo> guides, int index) {
        GuideInfo guide = guides.get(index);
        List<String> labels =
                new ArrayList<>(
                        List.of(
                                screen.getString(R.string.iptv_update),
                                screen.getString(R.string.iptv_shift),
                                screen.getString(R.string.iptv_delete)));
        if (index > 0) labels.add(screen.getString(R.string.iptv_up));
        new AlertDialog.Builder(screen)
                .setTitle(guide.name())
                .setItems(
                        labels.toArray(new String[0]),
                        (dialog, i) -> {
                            switch (i) {
                                case 0 -> run(listener -> iptv.updateGuide(guide.id(), listener));
                                case 1 -> shift(guide);
                                case 2 -> iptv.removeGuide(guide.id(), this::browse);
                                default -> raise(guides, index);
                            }
                        })
                .show();
    }

    private void raise(List<GuideInfo> guides, int index) {
        List<Long> order = new ArrayList<>();
        for (GuideInfo guide : guides) order.add(guide.id());
        Collections.swap(order, index, index - 1);
        change(store -> store.reorder(order));
    }

    private void shift(GuideInfo guide) {
        String[] labels = new String[SHIFTS.length];
        int selected = -1;
        for (int i = 0; i < SHIFTS.length; i++) {
            labels[i] =
                    screen.getString(R.string.iptv_minutes, Texts.signed(screen, SHIFTS[i]));
            if (SHIFTS[i] == guide.shiftMinutes()) selected = i;
        }
        new AlertDialog.Builder(screen)
                .setTitle(R.string.iptv_shift)
                .setSingleChoiceItems(
                        labels,
                        selected,
                        (dialog, i) -> {
                            dialog.dismiss();
                            change(store -> store.shift(guide.id(), SHIFTS[i]));
                        })
                .show();
    }

    private void change(java.util.function.Consumer<IptvGuides> change) {
        iptv.guides(
                store -> {
                    change.accept(store);
                    return true;
                },
                false,
                done -> {
                    if (!screen.isDestroyed()) browse();
                });
    }
}

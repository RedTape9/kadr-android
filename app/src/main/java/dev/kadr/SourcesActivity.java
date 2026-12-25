package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import java.util.*;

/** Lists the user's IPTV sources and lets them add, change and update them. */
public final class SourcesActivity extends Screen {
    private static final int LIST = 1, GUIDE = 2;
    private static final long REFRESH = 500;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Rows rows = new Rows();
    private List<IptvSourceInfo> sources = List.of();
    private Map<Long, Iptv.Progress> updating = Map.of();
    private SourceForms forms;
    private GuideDialogs guides;
    private Iptv iptv;
    private long guideFor;
    private AlertDialog waiting;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        iptv = app().iptv;
        forms = new SourceForms(this);
        guides = new GuideDialogs(this, forms);
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        pad(header, 6, 8);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.iptv_sources), 20);
        single(title);
        pad(title, 6, 0);
        flex(header, title);
        header.addView(icon(R.drawable.ic_guide, R.string.iptv_guides, guides::browse));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);

        FrameLayout body = new FrameLayout(this);
        flex(root, body);
        ListView list = new ListView(this);
        list.setAdapter(rows);
        list.setDivider(null);
        list.setOnItemClickListener((parent, v, index, id) -> menu(sources.get(index)));
        body.addView(list);
        // The button below says how to start.
        StateView empty = new StateView(this);
        empty.show(R.drawable.ic_tv, R.string.live_empty, R.string.iptv_sources_empty);
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
        list.setEmptyView(empty);

        TextView add = heading(getString(R.string.iptv_source_add), 16);
        add.setTextColor(palette.onAccent());
        add.setMinHeight(dp(54));
        add.setFocusable(true);
        add.setBackground(tile(palette.accent(), 12));
        add.setOnClickListener(v -> choose());
        LinearLayout footer = box(false);
        pad(footer, 16, 16);
        flex(footer, add);
        root.addView(footer, MATCH_PARENT, WRAP_CONTENT);
        setContentView(root);
        if (state == null) receive(getIntent());
        else guideFor = state.getLong("guide");
    }

    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("guide", guideFor);
    }

    /** Another app offers a list. Nothing is loaded before the user agrees. */
    private void receive(Intent intent) {
        Uri uri = intent.getData();
        String text = null;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            text = intent.getStringExtra(Intent.EXTRA_TEXT);
            // Untyped, because the typed variant needs a newer Android.
            if (intent.getExtras() != null
                    && intent.getExtras().get(Intent.EXTRA_STREAM) instanceof Uri shared)
                uri = shared;
        }
        if (uri != null && "content".equals(uri.getScheme())) file(uri);
        else if (uri != null) forms.address(uri.toString(), this::add);
        else if (text != null && text.contains("#EXTINF")) forms.text(text, this::add);
        else if (text != null) forms.address(address(text), this::add);
    }

    /** Shared texts often have a title in front of the address. */
    private static String address(String text) {
        for (String word : text.trim().split("\\s+"))
            if (word.matches("(?i)https?://.+")) return word;
        return text.trim();
    }

    private void file(Uri uri) {
        String title = new Documents(getContentResolver()).title(uri);
        boolean lasting = true;
        try {
            getContentResolver()
                    .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException temporary) {
            lasting = false;
        }
        IptvDraft draft =
                lasting
                        ? IptvDraft.file(title, uri.toString())
                        : IptvDraft.once(title, uri.toString());
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(lasting ? R.string.iptv_file_add : R.string.iptv_file_once)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.iptv_add, (dialog, button) -> add(draft))
                .show();
    }

    private void choose() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.iptv_source_add)
                .setItems(
                        new String[] {
                            getString(R.string.iptv_add_address),
                            getString(R.string.iptv_add_xtream),
                            getString(R.string.iptv_add_file),
                            getString(R.string.iptv_add_text),
                            getString(R.string.source_portal),
                            getString(R.string.source_home)
                        },
                        (dialog, i) -> {
                            switch (i) {
                                case 0 -> forms.address("", this::add);
                                case 1 -> forms.xtream(this::add);
                                case 2 -> pick(LIST);
                                case 3 -> forms.text("", this::add);
                                case 4 -> new ServerForms(this).portal(this::add);
                                default -> new ServerForms(this).device(this::add);
                            }
                        })
                .show();
    }

    /** Lists have so many types that filtering would hide some. */
    private void pick(int request) {
        startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                request);
    }

    void pickGuide(long source) {
        guideFor = source;
        pick(GUIDE);
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == LIST) file(uri);
        if (request != GUIDE) return;
        try {
            getContentResolver()
                    .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException temporary) {
            toast(R.string.access_temporary);
        }
        guides.add(
                new Documents(getContentResolver()).title(uri),
                new IptvAccess(uri.toString()),
                guideFor);
    }

    private void add(IptvDraft draft) {
        add(draft, () -> {});
    }

    private void add(IptvDraft draft, Runnable after) {
        TextView status = text(getString(R.string.iptv_updating), 15, palette.muted());
        IptvListener<IptvResult> listener =
                new IptvListener<>() {
                    @Override
                    public void progress(long bytes, long total) {
                        status.setText(
                                IptvTexts.progress(
                                        SourcesActivity.this, new Iptv.Progress(bytes, total)));
                    }

                    public void done(IptvResult result) {
                        close();
                        iptv.completeGuides(new Silent<>());
                        after.run();
                        if (isDestroyed()) return;
                        reload();
                        tell(R.string.iptv_added, IptvTexts.result(SourcesActivity.this, result));
                    }

                    public void failed(IptvException failure) {
                        close();
                        if (isDestroyed()) return;
                        reload();
                        if (failure.reason() == IptvException.Reason.SINGLE_STREAM
                                && draft.type() == IptvType.M3U_ADDRESS) offerPlaying(draft);
                        else if (failure.reason() != IptvException.Reason.CANCELLED)
                            tell(
                                    R.string.iptv_add_failed,
                                    IptvTexts.failure(SourcesActivity.this, failure));
                    }
                };
        waiting = waiting(status, iptv.add(draft, listener));
    }

    AlertDialog waiting(TextView status, Task task) {
        LinearLayout content = box(false);
        pad(content, 22, 18);
        content.addView(new ProgressBar(this), dp(40), dp(40));
        pad(status, 16, 0);
        flex(content, status);
        return new AlertDialog.Builder(this)
                .setView(content)
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (dialog, button) -> task.cancel())
                .show();
    }

    private void close() {
        if (waiting != null && !isDestroyed()) waiting.dismiss();
        waiting = null;
    }

    void tell(int title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.got_it, null)
                .show();
    }

    /** The address leads to a single stream, which is played like any other link. */
    private void offerPlaying(IptvDraft draft) {
        String address = draft.access().address();
        AlertDialog.Builder dialog =
                new AlertDialog.Builder(this)
                        .setMessage(R.string.iptv_error_stream)
                        .setNegativeButton(R.string.cancel, null);
        if (Library.stream(address))
            dialog.setPositiveButton(
                    R.string.play,
                    (d, button) -> {
                        app().library.add(address, draft.name());
                        app().queue = List.of(address);
                        startActivity(
                                new Intent(this, PlayerActivity.class).setData(Uri.parse(address)));
                    });
        dialog.show();
    }

    private void menu(IptvSourceInfo source) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        int index = sources.indexOf(source);
        entry(labels, actions, updatable(source), R.string.iptv_update, () -> update(source));
        entry(labels, actions, true, R.string.iptv_edit, () -> edit(source));
        entry(labels, actions, true, R.string.iptv_settings, () -> settings(source));
        entry(labels, actions, true, R.string.iptv_guide_add, () -> guides.add(source));
        entry(
                labels,
                actions,
                source.type() == IptvType.M3U_ADDRESS,
                R.string.iptv_account_switch,
                () -> convert(source));
        entry(labels, actions, index > 0, R.string.iptv_up, () -> move(index, -1));
        entry(labels, actions, index < sources.size() - 1, R.string.iptv_down, () -> move(index, 1));
        entry(
                labels,
                actions,
                true,
                source.enabled() ? R.string.iptv_turn_off : R.string.iptv_turn_on,
                () -> iptv.enable(source.id(), !source.enabled(), this::reload));
        entry(labels, actions, true, R.string.iptv_delete, () -> delete(source));
        new AlertDialog.Builder(this)
                .setTitle(source.name())
                .setItems(labels.toArray(new String[0]), (dialog, i) -> actions.get(i).run())
                .show();
    }

    private void entry(
            List<String> labels, List<Runnable> actions, boolean show, int label, Runnable action) {
        if (!show) return;
        labels.add(getString(label));
        actions.add(action);
    }

    private boolean updatable(IptvSourceInfo source) {
        return source.type().updatable() && !updating.containsKey(source.id());
    }

    private void update(IptvSourceInfo source) {
        iptv.update(
                source.id(),
                new IptvListener<>() {
                    public void done(IptvResult result) {
                        iptv.completeGuides(new Silent<>());
                        if (isDestroyed()) return;
                        reload();
                        toast(IptvTexts.result(SourcesActivity.this, result));
                    }

                    public void failed(IptvException failure) {
                        if (!isDestroyed()) reload();
                    }
                });
        reload();
    }

    private void edit(IptvSourceInfo source) {
        iptv.access(
                source.id(),
                access -> {
                    if (isDestroyed()) return;
                    forms.edit(
                            source,
                            access,
                            changes -> {
                                iptv.rename(source.id(), changes.name(), this::reload);
                                if (changes.access() != null)
                                    iptv.changeAccess(
                                            source.id(), changes.access(), () -> update(source));
                            });
                });
    }

    private void settings(IptvSourceInfo source) {
        forms.settings(
                source,
                (options, format) -> {
                    iptv.changeFormat(source.id(), format, () -> {});
                    iptv.changeOptions(source.id(), options, this::reload);
                });
    }

    private void convert(IptvSourceInfo source) {
        iptv.access(
                source.id(),
                access -> {
                    if (isDestroyed()) return;
                    Optional<XtreamAccess> account =
                            access == null
                                    ? Optional.empty()
                                    : XtreamAccess.parse(access.address());
                    if (account.isEmpty()) {
                        tell(R.string.iptv_account_switch, getString(R.string.iptv_account_none));
                        return;
                    }
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.iptv_account_switch)
                            .setMessage(R.string.iptv_account_replace)
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(
                                    R.string.iptv_account_use,
                                    (dialog, button) ->
                                            add(
                                                    IptvDraft.xtream(
                                                            source.name(),
                                                            account.get(),
                                                            access.headers(),
                                                            XtreamSource.Format.TS),
                                                    () -> iptv.remove(source.id(), this::reload)))
                            .show();
                });
    }

    private void move(int index, int by) {
        List<Long> order = new ArrayList<>();
        for (IptvSourceInfo source : sources) order.add(source.id());
        Collections.swap(order, index, index + by);
        iptv.reorder(order, this::reload);
    }

    private void delete(IptvSourceInfo source) {
        new AlertDialog.Builder(this)
                .setTitle(source.name())
                .setMessage(R.string.iptv_delete_hint)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.iptv_delete,
                        (dialog, button) ->
                                iptv.parental.permit(
                                        this, () -> iptv.remove(source.id(), this::reload)))
                .show();
    }

    protected void onStart() {
        super.onStart();
        app().iptv.parental.guard(this);
        reload();
        handler.postDelayed(watch, REFRESH);
    }

    protected void onStop() {
        handler.removeCallbacks(watch);
        super.onStop();
    }

    /** Also notices updates that were started elsewhere, such as by the system. */
    private final Runnable watch =
            new Runnable() {
                public void run() {
                    Map<Long, Iptv.Progress> now = iptv.updating();
                    if (!now.equals(updating)) {
                        if (now.size() < updating.size()) reload();
                        updating = now;
                        rows.notifyDataSetChanged();
                    }
                    handler.postDelayed(this, REFRESH);
                }
            };

    void reload() {
        iptv.sources(
                found -> {
                    sources = found;
                    updating = iptv.updating();
                    rows.notifyDataSetChanged();
                });
    }

    /** The outcome is shown in the list. */
    static final class Silent<T> implements IptvListener<T> {
        public void done(T result) {}

        public void failed(IptvException failure) {}
    }

    private final class Rows extends BaseAdapter {
        public int getCount() {
            return sources.size();
        }

        public IptvSourceInfo getItem(int i) {
            return sources.get(i);
        }

        public long getItemId(int i) {
            return sources.get(i).id();
        }

        public View getView(int i, View recycled, ViewGroup parent) {
            IptvSourceInfo source = getItem(i);
            Iptv.Progress progress = updating.get(source.id());
            LinearLayout row = box(false);
            row.setPadding(dp(20), dp(10), dp(8), dp(10));
            LinearLayout details = box(true);
            TextView name = heading(source.name(), 17);
            name.setTextColor(source.enabled() ? palette.text() : palette.muted());
            single(name);
            details.addView(name, MATCH_PARENT, WRAP_CONTENT);
            TextView status =
                    text(
                            progress == null
                                    ? IptvTexts.status(SourcesActivity.this, source)
                                    : IptvTexts.progress(SourcesActivity.this, progress),
                            13,
                            source.failure() == null || progress != null ? palette.muted() : palette.accent());
            status.setGravity(Gravity.START);
            status.setLineSpacing(dp(3), 1);
            pad(status, 0, 5);
            details.addView(status, MATCH_PARENT, WRAP_CONTENT);
            if (progress != null) details.addView(bar(progress), MATCH_PARENT, dp(5));
            flex(row, details);
            ImageButton button =
                    progress == null
                            ? icon(R.drawable.ic_more, R.string.more, () -> menu(source))
                            : icon(
                                    R.drawable.ic_close,
                                    R.string.cancel,
                                    () -> iptv.cancel(source.id()));
            button.setFocusable(false);
            row.addView(button, dp(48), dp(48));
            return row;
        }

        private ProgressBar bar(Iptv.Progress progress) {
            ProgressBar bar =
                    new ProgressBar(
                            SourcesActivity.this,
                            null,
                            android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(progress.total() <= 0);
            if (progress.total() > 0)
                bar.setProgress((int) (100 * progress.bytes() / progress.total()));
            return bar;
        }
    }
}

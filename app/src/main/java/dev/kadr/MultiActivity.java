package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

import java.util.*;

/** Shows several channels at once. The one that is chosen can be heard. */
public final class MultiActivity extends Screen {
    private static final long SHOWN = 5000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<MultiTile, View> views = new HashMap<>();
    private final List<IptvEntry> wanted = new ArrayList<>();
    private FrameLayout stage;
    private LinearLayout bar;
    private TextView hint;
    private ImageButton pause;
    private PlaybackService service;
    private MultiPlayer player;
    private MultiTile moving;
    private boolean large, warned;

    static void open(Screen from, List<IptvEntry> channels) {
        from.app().multi = List.copyOf(channels);
        from.startActivity(new Intent(from, MultiActivity.class));
    }

    private final ServiceConnection connection =
            new ServiceConnection() {
                public void onServiceConnected(ComponentName name, IBinder binder) {
                    if (binder instanceof PlaybackService.Connection local && !isFinishing())
                        start(local.service());
                }

                public void onServiceDisconnected(ComponentName name) {
                    if (player != null) finish();
                }
            };

    /** The video decides how bright it is. */
    @Override
    Theming wanted() {
        return super.wanted().dark();
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        wanted.addAll(app().multi);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff000000);
        stage = new FrameLayout(this);
        stage.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    if (r - l != or - ol || b - t != ob - ot) handler.post(this::arrange);
                });
        root.addView(stage);
        hint = text("", 15, palette.text());
        hint.setGravity(Gravity.CENTER);
        pad(hint, 30, 0);
        root.addView(hint, MATCH_PARENT, MATCH_PARENT);
        bar = bar();
        root.addView(bar, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP));
        root.setKeepScreenOn(true);
        setContentView(root);
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }

    private LinearLayout bar() {
        LinearLayout row = box(false);
        row.setBackgroundColor(0xb0101314);
        safeArea(row);
        row.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        View space = new View(this);
        row.addView(space, new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(pause = icon(R.drawable.ic_pause, R.string.pause, () -> player.toggle()));
        row.addView(icon(R.drawable.ic_grid, R.string.multi_arrange, this::rearrange));
        row.addView(icon(R.drawable.ic_playlist_add, R.string.multi_add, this::add));
        row.addView(icon(R.drawable.ic_folder, R.string.multi_sets, this::sets));
        return row;
    }

    protected void onStart() {
        super.onStart();
        bindService(new Intent(this, PlaybackService.class), connection, BIND_AUTO_CREATE);
        reveal();
    }

    private void start(PlaybackService service) {
        this.service = service;
        player = service.multi();
        player.listener = this::render;
        List<IptvEntry> channels = List.copyOf(wanted);
        for (IptvEntry each : channels) add(each);
        render();
    }

    /** Nobody sees the pictures, so nothing is loaded; the channels are remembered. */
    protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.listener = () -> {};
            // Something else may have taken over the player already.
            if (!player.closed()) service.endMulti();
            player = null;
        }
        stage.removeAllViews();
        views.clear();
        unbindService(connection);
        super.onStop();
    }

    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        arrange();
    }

    private void add(IptvEntry channel) {
        if (player == null) return;
        if (player.tiles().size() >= player.most())
            toast(
                    getResources()
                            .getQuantityString(
                                    R.plurals.multi_most, player.most(), player.most()));
        else if (!player.add(channel)) toast(R.string.multi_there);
    }

    private void add() {
        ChannelChooser.ask(this, R.string.multi_add, this::add);
    }

    private void rearrange() {
        large = !large;
        arrange();
        reveal();
    }

    private final Runnable hide =
            () -> {
                if (player != null && !player.tiles().isEmpty() && !bar.hasFocus())
                    bar.setVisibility(View.GONE);
            };

    private void reveal() {
        bar.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, SHOWN);
    }

    private View view(MultiTile tile) {
        FrameLayout view = new FrameLayout(this);
        FrameLayout picture = new FrameLayout(this);
        view.addView(picture);
        TextView name = heading(tile.channel.name(), 13);
        name.setBackgroundColor(0x90101314);
        single(name);
        pad(name, 8, 4);
        view.addView(
                name,
                new FrameLayout.LayoutParams(
                        WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));
        TextView status = text("", 13, palette.text());
        pad(status, 8, 0);
        view.addView(status, MATCH_PARENT, MATCH_PARENT);
        view.setTag(status);
        view.setFocusable(true);
        view.setOnClickListener(v -> choose(tile));
        view.setOnLongClickListener(
                v -> {
                    menu(tile);
                    return true;
                });
        view.setOnFocusChangeListener((v, on) -> render());
        tile.attach(picture);
        return view;
    }

    private void choose(MultiTile tile) {
        if (moving != null) {
            MultiTile from = moving;
            moving = null;
            if (from != tile && player.tiles().contains(from)) player.swap(from, tile);
            arrange();
        } else if (player.selected() != tile) player.select(tile);
        else if (tile.state() == MultiTile.State.LOCKED)
            app().iptv.parental.ask(this, tile::retry);
        else if (tile.state() != MultiTile.State.PLAYING
                && tile.state() != MultiTile.State.LOADING) tile.retry();
        else if (bar.getVisibility() == View.VISIBLE) menu(tile);
        else reveal();
    }

    private void menu(MultiTile tile) {
        String[] labels = {
            getString(R.string.multi_alone),
            getString(R.string.multi_replace),
            getString(R.string.multi_swap),
            getString(R.string.multi_remove)
        };
        new AlertDialog.Builder(this)
                .setTitle(tile.channel.name())
                .setItems(
                        labels,
                        (dialog, index) -> {
                            if (player == null) return;
                            switch (index) {
                                case 0 -> {
                                    LiveLayer.open(this, ScreenHost.live(tile.channel));
                                    finish();
                                }
                                case 1 ->
                                        ChannelChooser.ask(
                                                this,
                                                R.string.multi_replace,
                                                next -> {
                                                    if (player != null) player.replace(tile, next);
                                                });
                                case 2 -> {
                                    moving = tile;
                                    toast(R.string.multi_swap_hint);
                                }
                                default -> player.remove(tile);
                            }
                        })
                .show();
    }

    /** Follows the player. */
    private void render() {
        if (player == null || player.closed()) return;
        List<MultiTile> tiles = player.tiles();
        wanted.clear();
        for (MultiTile each : tiles) wanted.add(each.channel);
        boolean changed = views.keySet().retainAll(tiles);
        for (MultiTile each : tiles)
            if (!views.containsKey(each)) {
                views.put(each, view(each));
                changed = true;
            }
        if (changed) arrange();
        boolean tired = DeviceLimit.hot(this);
        for (MultiTile each : tiles) {
            tired |= each.tired();
            show(each, views.get(each));
        }
        if (tired && !warned) toast(R.string.multi_tired);
        warned |= tired;
        hint.setText(tiles.isEmpty() ? getString(R.string.multi_empty) : "");
        if (tiles.isEmpty()) bar.setVisibility(View.VISIBLE);
        pause.setImageResource(player.paused() ? R.drawable.ic_play : R.drawable.ic_pause);
        pause.setContentDescription(getString(player.paused() ? R.string.play : R.string.pause));
    }

    private void show(MultiTile tile, View view) {
        boolean heard = tile == player.selected();
        GradientDrawable border = new GradientDrawable();
        int color = view.isFocused() ? palette.text() : heard ? palette.accent() : 0xff000000;
        border.setStroke(dp(heard || view.isFocused() ? 3 : 1), color);
        view.setForeground(border);
        view.setSelected(heard);
        String status =
                switch (tile.state()) {
                    case PLAYING -> "";
                    case LOADING -> getString(R.string.record_starting);
                    case FAILED -> getString(R.string.multi_failed);
                    case OCCUPIED -> getString(R.string.multi_occupied);
                    case LOCKED -> getString(R.string.profile_refused);
                };
        TextView text = (TextView) view.getTag();
        if (!status.contentEquals(text.getText())) text.setText(status);
        view.setContentDescription(
                tile.channel.name()
                        + (heard ? ", " + getString(R.string.multi_heard) : "")
                        + (status.isEmpty() ? "" : ", " + status));
    }

    void arrange() {
        if (player == null || stage.getWidth() == 0) return;
        List<MultiTile> tiles = player.tiles();
        List<MultiLayout.Area> areas =
                large
                        ? MultiLayout.focus(tiles.size(), stage.getWidth(), stage.getHeight())
                        : MultiLayout.grid(tiles.size(), stage.getWidth(), stage.getHeight());
        for (int i = stage.getChildCount() - 1; i >= 0; i--)
            if (!views.containsValue(stage.getChildAt(i))) stage.removeViewAt(i);
        for (int i = 0; i < tiles.size(); i++) {
            View view = views.get(tiles.get(i));
            if (view == null) continue;
            MultiLayout.Area area = areas.get(i);
            FrameLayout.LayoutParams place =
                    new FrameLayout.LayoutParams(
                            area.width(), area.height(), Gravity.TOP | Gravity.LEFT);
            place.leftMargin = area.left();
            place.topMargin = area.top();
            if (view.getParent() == null) stage.addView(view, place);
            else view.setLayoutParams(place);
            MultiTile tile = tiles.get(i);
            view.post(tile::resized);
        }
    }

    private void sets() {
        app().iptv.<List<MultiSet>>multiSets(MultiSet.Store::list, List.of(), this::sets);
    }

    private void sets(List<MultiSet> known) {
        if (isDestroyed()) return;
        String[] labels = new String[known.size() + 1];
        labels[0] = getString(R.string.multi_save);
        for (int i = 0; i < known.size(); i++)
            labels[i + 1] =
                    known.get(i).name() + "  ·  " + Texts.count(this, known.get(i).channels().size());
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle(R.string.multi_sets)
                        .setItems(
                                labels,
                                (shown, index) -> {
                                    if (index == 0) save();
                                    else load(known.get(index - 1));
                                })
                        .show();
        dialog.getListView()
                .setOnItemLongClickListener(
                        (parent, row, index, id) -> {
                            if (index == 0) return false;
                            dialog.dismiss();
                            delete(known.get(index - 1));
                            return true;
                        });
    }

    private void load(MultiSet set) {
        if (player == null) return;
        large = set.large();
        player.clear();
        for (IptvEntry each : set.channels()) add(each);
        arrange();
    }

    private void save() {
        if (player == null) return;
        List<IptvEntry> channels = new ArrayList<>();
        for (MultiTile each : player.tiles()) channels.add(each.channel);
        if (channels.isEmpty()) {
            toast(R.string.multi_empty);
            return;
        }
        Form form = new Form(this, getString(R.string.multi_save));
        EditText name = form.field(R.string.profile_name, "", Form.NAME);
        form.note(R.string.multi_sets_hint);
        form.show(
                android.R.string.ok,
                () -> {
                    String text = Form.text(name);
                    if (text.isEmpty()) return form.invalid(name, R.string.iptv_missing);
                    boolean arranged = large;
                    change(sets -> sets.save(text, arranged, channels));
                    return true;
                });
    }

    private void change(java.util.function.Consumer<MultiSet.Store> change) {
        app().iptv.multiSets(
                sets -> {
                    change.accept(sets);
                    return true;
                },
                false,
                done -> {
                    if (done && !isDestroyed()) toast(R.string.multi_saved);
                });
    }

    private void delete(MultiSet set) {
        new AlertDialog.Builder(this)
                .setTitle(set.name())
                .setMessage(R.string.multi_delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.iptv_delete,
                        (dialog, button) -> change(sets -> sets.delete(set.id())))
                .show();
    }

    public boolean onKeyDown(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_MENU) {
            reveal();
            bar.getChildAt(0).requestFocus();
            return true;
        }
        if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && player != null) {
            player.toggle();
            return true;
        }
        return super.onKeyDown(key, event);
    }
}

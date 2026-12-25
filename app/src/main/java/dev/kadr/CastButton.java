package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.view.View;
import android.widget.*;

import java.util.*;

/** Sends the video to another device. Hidden as long as there is none. */
@SuppressLint("ViewConstructor") // Never part of a layout file.
final class CastButton extends ImageButton {
    private final PlayerActivity player;

    CastButton(PlayerActivity player) {
        super(player);
        this.player = player;
        setImageResource(R.drawable.ic_cast);
        setContentDescription(player.getString(R.string.cast));
        setBackground(player.tile(0x01000000, 32));
        player.pad(this, 12, 12);
        setVisibility(View.GONE);
        setOnClickListener(v -> choose());
    }

    void update() {
        VideoEngine engine = player.service.engine;
        boolean possible =
                engine.capabilities().contains(MediaEngine.Capability.RENDERER)
                        && !engine.renderers().isEmpty();
        setVisibility(possible ? View.VISIBLE : View.GONE);
        setColorFilter(engine.renderer() == null ? player.palette.text() : player.palette.accent());
    }

    private void choose() {
        if (!player.ready()) return;
        VideoEngine engine = player.service.engine;
        List<Renderer> devices = new ArrayList<>(engine.renderers());
        String[] names = new String[devices.size() + 1];
        names[0] = player.getString(R.string.cast_here);
        boolean televisions = false, others = false;
        for (int i = 0; i < devices.size(); i++) {
            boolean dlna = devices.get(i).type().equals(TvFinder.TYPE);
            televisions |= dlna;
            others |= !dlna;
            names[i + 1] = devices.get(i).name() + (dlna ? " (DLNA)" : "");
        }
        AlertDialog dialog =
                new AlertDialog.Builder(player)
                        .setTitle(R.string.cast)
                        .setSingleChoiceItems(
                                names,
                                devices.indexOf(engine.renderer()) + 1,
                                (choice, i) -> {
                                    choice.dismiss();
                                    use(i == 0 ? null : devices.get(i - 1));
                                })
                        .create();
        if (engine.remoteVolume() >= 0) dialog.getListView().addFooterView(volume(engine), null, false);
        List<String> advice = new ArrayList<>();
        String usual = player.getString(R.string.cast_hint);
        if (others) advice.add(televisions ? "Chromecast: " + usual : usual);
        if (televisions) advice.add(player.getString(R.string.cast_dlna_hint));
        TextView hint = player.text(String.join("\n\n", advice), 13, player.palette.muted());
        hint.setGravity(android.view.Gravity.START);
        hint.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        player.pad(hint, 24, 12);
        dialog.getListView().addFooterView(hint, null, false);
        dialog.show();
    }

    private View volume(VideoEngine engine) {
        LinearLayout row = player.box(true);
        player.pad(row, 24, 10);
        TextView level = player.text("", 14, player.palette.text());
        SeekBar bar = new SeekBar(player);
        bar.setMinimumHeight(player.dp(48));
        bar.setProgress(engine.remoteVolume());
        bar.setKeyProgressIncrement(5);
        bar.setContentDescription(player.getString(R.string.cast_volume));
        level.setText(percent(engine.remoteVolume()));
        bar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {}

                    public void onProgressChanged(SeekBar s, int value, boolean user) {
                        level.setText(percent(value));
                        if (user && !s.isPressed()) engine.remoteVolume(value);
                    }

                    public void onStopTrackingTouch(SeekBar s) {
                        engine.remoteVolume(s.getProgress());
                    }
                });
        row.addView(level, MATCH_PARENT, WRAP_CONTENT);
        row.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        return row;
    }

    private String percent(int level) {
        return player.getString(R.string.volume_level, Texts.percent(player, level / 100f));
    }

    /** Whether the other device lets something be done; otherwise says that it does not. */
    boolean allows(MediaEngine.Capability wanted) {
        VideoEngine engine = player.service.engine;
        Renderer device = engine.renderer();
        if (device == null || engine.capabilities().contains(wanted)) return true;
        boolean subtitles = wanted == MediaEngine.Capability.EXTERNAL_SUBTITLES;
        player.toast(
                player.getString(
                        subtitles ? R.string.cast_no_subtitles : R.string.cast_unavailable,
                        device.name()));
        return false;
    }

    /**
     * Changes the volume over there, because that of this device means nothing then.
     *
     * @return false while this device plays by itself
     */
    boolean volume(int change) {
        if (!player.ready()) return false;
        VideoEngine engine = player.service.engine;
        if (engine.renderer() == null) return false;
        int level = engine.remoteVolume();
        if (level < 0) {
            player.message(
                    player.getString(R.string.cast_volume_there, engine.renderer().name()));
            return true;
        }
        if (change != 0) engine.remoteVolume(level + change);
        player.message(percent(engine.remoteVolume()));
        return true;
    }

    /** Goes on at the same position over there. */
    private void use(Renderer device) {
        PlaybackService service = player.service;
        if (service == null || Objects.equals(device, service.engine.renderer())) return;
        service.engine.renderer(device);
        service.session.reload();
        player.message(
                device == null
                        ? player.getString(R.string.cast_here)
                        : player.getString(R.string.cast_on, device.name()));
    }
}

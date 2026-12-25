package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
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
        player.panel.show(player.getString(R.string.cast), this::rows);
    }

    private void rows(PlayerPanel panel) {
        VideoEngine engine = player.service.engine;
        panel.choice(device(null, player.getString(R.string.cast_here)));
        boolean televisions = false, others = false;
        for (Renderer device : new ArrayList<>(engine.renderers())) {
            boolean dlna = device.type().equals(TvFinder.TYPE);
            televisions |= dlna;
            others |= !dlna;
            panel.choice(device(device, device.name() + (dlna ? " (DLNA)" : "")));
        }
        if (engine.remoteVolume() >= 0) volume(panel, engine);
        String usual = player.getString(R.string.cast_hint);
        if (others) panel.note(televisions ? "Chromecast: " + usual : usual);
        if (televisions) panel.note(player.getString(R.string.cast_dlna_hint));
    }

    private PlayerPanel.Choice device(Renderer device, String name) {
        boolean chosen = Objects.equals(device, player.service.engine.renderer());
        return new PlayerPanel.Choice(
                (chosen ? PlayerPanel.CHOSEN : "") + name, () -> use(device));
    }

    /** The other device only hears about the volume once the finger has left. */
    private void volume(PlayerPanel panel, VideoEngine engine) {
        int[] wanted = {engine.remoteVolume()};
        panel.slider(
                        player.getString(R.string.cast_volume),
                        0,
                        100,
                        1,
                        wanted[0],
                        level -> Texts.percent(player, level / 100f),
                        level -> wanted[0] = level,
                        () -> engine.remoteVolume(wanted[0]))
                .setKeyProgressIncrement(5);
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

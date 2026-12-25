package dev.kadr;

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
        setColorFilter(engine.renderer() == null ? Screen.WHITE : Screen.MINT);
    }

    private void choose() {
        if (!player.ready()) return;
        VideoEngine engine = player.service.engine;
        List<Renderer> devices = new ArrayList<>(engine.renderers());
        String[] names = new String[devices.size() + 1];
        names[0] = player.getString(R.string.cast_here);
        for (int i = 0; i < devices.size(); i++) names[i + 1] = devices.get(i).name();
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
        TextView hint = player.text(player.getString(R.string.cast_hint), 13, Screen.MUTED);
        hint.setGravity(android.view.Gravity.START);
        hint.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        player.pad(hint, 24, 12);
        dialog.getListView().addFooterView(hint, null, false);
        dialog.show();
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

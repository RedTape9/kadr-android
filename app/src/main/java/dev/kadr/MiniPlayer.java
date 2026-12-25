package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;

/** A bar with the running video below another screen, which makes room for it. */
final class MiniPlayer {
    static final int HEIGHT = 72;
    final Screen screen;
    private final PlaybackService service;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final FrameLayout content, video;
    private final LinearLayout bar;
    private final TextView title, caption;
    private final ImageButton play;

    MiniPlayer(Screen screen, PlaybackService service) {
        this.screen = screen;
        this.service = service;
        content = screen.findViewById(android.R.id.content);
        bar = screen.box(false);
        bar.setBackground(screen.tile(screen.palette.surface(), 0));
        bar.setPaddingRelative(screen.dp(8), 0, screen.dp(4), 0);
        bar.setOnClickListener(v -> open());
        video = new FrameLayout(screen);
        video.setBackgroundColor(0xff000000);
        bar.addView(video, screen.dp(100), screen.dp(56));
        title = screen.heading("", 15);
        screen.single(title);
        LinearLayout texts = screen.box(true);
        texts.setPaddingRelative(screen.dp(12), 0, screen.dp(4), 0);
        texts.addView(title, MATCH_PARENT, WRAP_CONTENT);
        // The picture is too small for readable subtitles.
        caption = screen.text("", 13, screen.palette.muted());
        caption.setMaxLines(2);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        caption.setGravity(Gravity.START);
        caption.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        caption.setPadding(0, screen.dp(3), 0, 0);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        texts.addView(caption, MATCH_PARENT, WRAP_CONTENT);
        screen.flex(bar, texts);
        play = screen.icon(R.drawable.ic_pause, R.string.pause, this::toggle);
        bar.addView(play);
        bar.addView(screen.icon(R.drawable.ic_close, R.string.close, this::stop));
        FrameLayout frame = new FrameLayout(screen);
        frame.addView(bar, MATCH_PARENT, screen.dp(HEIGHT));
        screen.safeArea(frame);
        content.addView(
                frame, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));
        makeRoom(screen.dp(HEIGHT));
        service.engine.attach(video);
        update.run();
    }

    private void makeRoom(int height) {
        View below = content.getChildAt(0);
        var place = (ViewGroup.MarginLayoutParams) below.getLayoutParams();
        place.bottomMargin = height;
        below.setLayoutParams(place);
    }

    private final Runnable update =
            new Runnable() {
                public void run() {
                    if (!service.mini || service.session.current() == null) {
                        remove();
                        return;
                    }
                    render();
                    handler.postDelayed(this, 200);
                }
            };

    private void render() {
        String name = service.title();
        String status = PlaybackStatus.text(screen, service.session);
        title.setText(status.isEmpty() ? name : status);
        String spoken = service.captions.text();
        if (!spoken.contentEquals(caption.getText())) caption.setText(spoken);
        caption.setVisibility(spoken.isEmpty() ? View.GONE : View.VISIBLE);
        bar.setContentDescription(screen.getString(R.string.mini_player_open, name));
        boolean playing = service.session.active();
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(screen.getString(playing ? R.string.pause : R.string.play));
    }

    private void toggle() {
        service.toggle();
        render();
    }

    private void open() {
        Intent player = new Intent(screen, PlayerActivity.class).setAction("resume");
        // Addresses of TV sources contain a login and stay inside the service.
        if (service.current() != null) player.setData(Uri.parse(service.session.current()));
        screen.startActivity(player);
    }

    private void stop() {
        service.stopPlayback();
        remove();
    }

    void remove() {
        handler.removeCallbacksAndMessages(null);
        if (bar.getParent() instanceof View frame && frame.getParent() == content) {
            service.engine.detach(video);
            content.removeView(frame);
            makeRoom(0);
        }
    }
}

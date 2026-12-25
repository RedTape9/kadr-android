package dev.kadr;

import android.media.AudioManager;
import android.view.*;

import java.util.List;

/** Keys, gamepad and mouse in the player. */
final class PlayerKeys {
    private final PlayerActivity screen;
    private final PlayerMenus menus;

    PlayerKeys(PlayerActivity screen, PlayerMenus menus) {
        this.screen = screen;
        this.menus = menus;
    }

    /**
     * @param repeated whether the key is being held
     * @return whether the key has done something
     */
    boolean down(int key, boolean repeated) {
        if (screen.locked()) {
            // Shows the button that opens the lock.
            if (!Keys.confirms(key)) return false;
            screen.tap();
            return true;
        }
        Command command = screen.app().bindings.command(key);
        LiveLayer live = screen.live();
        if (command != null) return repeated && !command.repeats() || run(command, live);
        if (live != null && live.key(key, screen.controlled())) return true;
        if (!screen.ready() || screen.occupied() || screen.controlled()) return false;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) return jump(-1);
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT) return jump(1);
        if (!Keys.arrow(key) && !Keys.confirms(key)) return false;
        screen.control();
        return true;
    }

    private boolean channel() {
        return screen.live() != null && screen.service.live.channel();
    }

    private boolean jump(int direction) {
        if (channel()) screen.control();
        else screen.jump(direction);
        return true;
    }

    private boolean run(Command command, LiveLayer live) {
        // Everything else needs something to work on.
        if (command == Command.HELP || command == Command.SEARCH || !screen.ready() && live == null)
            return false;
        PlaybackService service = screen.service;
        switch (command) {
            case TOGGLE -> service.toggle();
            case PLAY -> {
                if (!service.session.active()) service.toggle();
            }
            case PAUSE -> service.pause();
            case STOP -> {
                service.stopPlayback();
                screen.finish();
            }
            case REWIND, FORWARD -> {
                int direction = command == Command.FORWARD ? 1 : -1;
                if (channel()) return live.shift(direction);
                screen.jump(direction);
            }
            case PREVIOUS -> service.step(-1);
            case NEXT -> service.step(1);
            case SLOWER, FASTER -> {
                if (channel()) return false;
                speed(command == Command.FASTER ? 1 : -1);
            }
            case CHANNEL_UP -> service.step(1);
            case CHANNEL_DOWN -> service.step(-1);
            case LAST_CHANNEL -> {
                return live != null && service.live.last();
            }
            case LIST -> {
                if (live == null) menus.playback.queue();
                else if (!live.back()) live.browse();
            }
            case GUIDE -> {
                if (live == null) return false;
                if (!live.back()) live.guide();
            }
            case INFO -> {
                if (channel()) live.announce();
                else if (screen.panel.open()) screen.panel.close();
                else new InfoMenu(screen).show();
            }
            case SUBTITLES ->
                    screen.menu(
                            MediaEngine.Capability.EXTERNAL_SUBTITLES, menus.subtitles::show);
            case AUDIO -> screen.menu(MediaEngine.Capability.TRACKS, menus.sound::show);
            case PICTURE -> screen.menu(MediaEngine.Capability.ASPECT, menus.picture::show);
            case MENU -> menu();
            case SMALL_WINDOW -> screen.shrink();
            default -> {
                return false;
            }
        }
        return true;
    }

    private void menu() {
        if (screen.live() != null) screen.live().menu();
        else menus.playback.show();
    }

    private void speed(int direction) {
        List<Float> speeds = Preferences.SPEED.options();
        float now = screen.service.engine.speed();
        int next = -1;
        for (int i = 0; i < speeds.size(); i++) {
            if (direction < 0 && speeds.get(i) < now) next = i;
            if (direction > 0 && speeds.get(i) > now && next < 0) next = i;
        }
        if (next >= 0) screen.service.preferences.chooseSpeed(speeds.get(next));
        screen.message(Texts.speed(screen, screen.service.engine.speed()));
    }

    /** What the mouse does where no button or list wants it. */
    boolean mouse(MotionEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)
                || screen.locked()
                || !screen.ready()
                || screen.occupied()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_MOVE -> screen.reveal();
            case MotionEvent.ACTION_SCROLL -> {
                float up = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                float right = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
                if (up != 0) volume(up > 0);
                else if (right != 0 && !channel()) screen.jump(right > 0 ? 1 : -1);
            }
            case MotionEvent.ACTION_BUTTON_PRESS -> {
                if (event.getActionButton() != MotionEvent.BUTTON_SECONDARY) return false;
                menu();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void volume(boolean louder) {
        screen.getSystemService(AudioManager.class)
                .adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        louder ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI);
    }
}

package dev.kadr;

import static android.view.KeyEvent.*;

import android.content.Context;
import android.view.KeyEvent;

import java.util.*;
import java.util.stream.Collectors;

/** The keys of keyboards, remote controls and gamepads: what they do at first and what to call them. */
final class Keys {
    private static final Map<Integer, String> SIGNS =
            Map.ofEntries(
                    Map.entry(KEYCODE_MEDIA_PLAY_PAUSE, "⏯"),
                    Map.entry(KEYCODE_MEDIA_PLAY, "▶"),
                    Map.entry(KEYCODE_MEDIA_PAUSE, "⏸"),
                    Map.entry(KEYCODE_MEDIA_STOP, "⏹"),
                    Map.entry(KEYCODE_MEDIA_NEXT, "⏭"),
                    Map.entry(KEYCODE_MEDIA_PREVIOUS, "⏮"),
                    Map.entry(KEYCODE_MEDIA_FAST_FORWARD, "⏩"),
                    Map.entry(KEYCODE_MEDIA_REWIND, "⏪"),
                    Map.entry(KEYCODE_CHANNEL_UP, "CH+"),
                    Map.entry(KEYCODE_CHANNEL_DOWN, "CH−"),
                    Map.entry(KEYCODE_LAST_CHANNEL, "LAST"),
                    Map.entry(KEYCODE_CAPTIONS, "CC"),
                    Map.entry(KEYCODE_HEADSETHOOK, "HEADSET"),
                    Map.entry(KEYCODE_PAGE_UP, "PgUp"),
                    Map.entry(KEYCODE_PAGE_DOWN, "PgDn"));

    private Keys() {}

    static Map<Integer, Command> defaults() {
        Map<Integer, Command> keys = new LinkedHashMap<>();
        put(
                keys,
                Command.TOGGLE,
                KEYCODE_SPACE,
                KEYCODE_K,
                KEYCODE_MEDIA_PLAY_PAUSE,
                KEYCODE_HEADSETHOOK,
                KEYCODE_BUTTON_X);
        put(keys, Command.PLAY, KEYCODE_MEDIA_PLAY);
        put(keys, Command.PAUSE, KEYCODE_MEDIA_PAUSE);
        put(keys, Command.STOP, KEYCODE_MEDIA_STOP);
        put(
                keys,
                Command.REWIND,
                KEYCODE_J,
                KEYCODE_MEDIA_REWIND,
                KEYCODE_MEDIA_SKIP_BACKWARD,
                KEYCODE_BUTTON_L1);
        put(
                keys,
                Command.FORWARD,
                KEYCODE_L,
                KEYCODE_MEDIA_FAST_FORWARD,
                KEYCODE_MEDIA_SKIP_FORWARD,
                KEYCODE_BUTTON_R1);
        put(keys, Command.PREVIOUS, KEYCODE_P, KEYCODE_MEDIA_PREVIOUS, KEYCODE_BUTTON_L2);
        put(keys, Command.NEXT, KEYCODE_N, KEYCODE_MEDIA_NEXT, KEYCODE_BUTTON_R2);
        put(keys, Command.SLOWER, KEYCODE_COMMA);
        put(keys, Command.FASTER, KEYCODE_PERIOD);
        put(keys, Command.CHANNEL_UP, KEYCODE_PAGE_UP, KEYCODE_CHANNEL_UP);
        put(keys, Command.CHANNEL_DOWN, KEYCODE_PAGE_DOWN, KEYCODE_CHANNEL_DOWN);
        put(keys, Command.LAST_CHANNEL, KEYCODE_B, KEYCODE_LAST_CHANNEL);
        put(keys, Command.LIST, KEYCODE_Q, KEYCODE_PROG_RED);
        put(keys, Command.GUIDE, KEYCODE_G, KEYCODE_GUIDE, KEYCODE_PROG_GREEN);
        put(keys, Command.INFO, KEYCODE_I, KEYCODE_INFO);
        put(keys, Command.SUBTITLES, KEYCODE_S, KEYCODE_CAPTIONS, KEYCODE_PROG_YELLOW);
        put(keys, Command.AUDIO, KEYCODE_A, KEYCODE_MEDIA_AUDIO_TRACK, KEYCODE_PROG_BLUE);
        put(keys, Command.PICTURE, KEYCODE_V, KEYCODE_TV_ZOOM_MODE);
        put(keys, Command.MENU, KEYCODE_M, KEYCODE_MENU, KEYCODE_BUTTON_Y);
        put(keys, Command.SMALL_WINDOW, KEYCODE_W, KEYCODE_WINDOW);
        put(keys, Command.SEARCH, KEYCODE_SEARCH);
        put(keys, Command.HELP, KEYCODE_F1, KEYCODE_SLASH, KEYCODE_HELP);
        return keys;
    }

    private static void put(Map<Integer, Command> to, Command command, int... keys) {
        for (int key : keys) to.put(key, command);
    }

    static boolean confirms(int key) {
        return key == KEYCODE_DPAD_CENTER || key == KEYCODE_ENTER || key == KEYCODE_NUMPAD_ENTER;
    }

    static boolean arrow(int key) {
        return key >= KEYCODE_DPAD_UP && key <= KEYCODE_DPAD_RIGHT;
    }

    /** 0 to 9, or -1 for any other key. */
    static int digit(int key) {
        if (key >= KEYCODE_0 && key <= KEYCODE_9) return key - KEYCODE_0;
        if (key >= KEYCODE_NUMPAD_0 && key <= KEYCODE_NUMPAD_9) return key - KEYCODE_NUMPAD_0;
        return -1;
    }

    /** Without these nobody would find the way around any more. */
    static boolean free(int key) {
        return !confirms(key)
                && !arrow(key)
                && digit(key) < 0
                && !KeyEvent.isModifierKey(key)
                && switch (key) {
                    case KEYCODE_UNKNOWN,
                            KEYCODE_BACK,
                            KEYCODE_ESCAPE,
                            KEYCODE_TAB,
                            KEYCODE_HOME,
                            KEYCODE_POWER,
                            KEYCODE_BUTTON_A,
                            KEYCODE_BUTTON_B,
                            KEYCODE_VOLUME_UP,
                            KEYCODE_VOLUME_DOWN,
                            KEYCODE_VOLUME_MUTE ->
                            false;
                    default -> true;
                };
    }

    /** What is printed on the key. */
    static String name(Context context, int key) {
        switch (key) {
            case KEYCODE_SPACE:
                return context.getString(R.string.key_space);
            case KEYCODE_PROG_RED:
                return context.getString(R.string.key_red);
            case KEYCODE_PROG_GREEN:
                return context.getString(R.string.key_green);
            case KEYCODE_PROG_YELLOW:
                return context.getString(R.string.key_yellow);
            case KEYCODE_PROG_BLUE:
                return context.getString(R.string.key_blue);
            default:
                break;
        }
        if (SIGNS.containsKey(key)) return Texts.ltr(context, SIGNS.get(key));
        char sign = new KeyEvent(ACTION_DOWN, key).getDisplayLabel();
        if (sign > ' ') return Texts.ltr(context, "" + sign);
        return Texts.ltr(
                context,
                keyCodeToString(key)
                        .replaceFirst("KEYCODE_(BUTTON_|MEDIA_)?", "")
                        .replace('_', ' '));
    }

    static String names(Context context, List<Integer> keys) {
        return keys.stream().map(key -> name(context, key)).collect(Collectors.joining(" · "));
    }

    static String title(Context context, Command command) {
        return context.getString(title(command));
    }

    static int title(Command command) {
        return switch (command) {
            case TOGGLE -> R.string.key_toggle;
            case PLAY -> R.string.play;
            case PAUSE -> R.string.pause;
            case STOP -> R.string.key_stop;
            case REWIND -> R.string.key_rewind;
            case FORWARD -> R.string.key_forward;
            case PREVIOUS -> R.string.previous;
            case NEXT -> R.string.next;
            case SLOWER -> R.string.key_slower;
            case FASTER -> R.string.key_faster;
            case CHANNEL_UP -> R.string.key_channel_up;
            case CHANNEL_DOWN -> R.string.key_channel_down;
            case LAST_CHANNEL -> R.string.iptv_last_channel;
            case LIST -> R.string.key_list;
            case GUIDE -> R.string.iptv_programme;
            case INFO -> R.string.info;
            case SUBTITLES -> R.string.subtitles;
            case AUDIO -> R.string.audio;
            case PICTURE -> R.string.scale;
            case MENU -> R.string.key_menu;
            case SMALL_WINDOW -> R.string.picture_in_picture;
            case SEARCH -> R.string.search;
            case HELP -> R.string.keys_help;
        };
    }
}

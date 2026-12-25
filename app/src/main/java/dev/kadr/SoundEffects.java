package dev.kadr;

import android.os.Build;
import android.util.Log;

/** Night mode and balance, done by Android because LibVLC 3 cannot change them. */
final class SoundEffects {
    private final int session;
    private Sound sound = Sound.PLAIN;
    private DynamicsEffect effect;

    SoundEffects(int session) {
        this.session = session;
    }

    boolean available() {
        return Build.VERSION.SDK_INT >= 28 && session > 0;
    }

    Sound sound() {
        return sound;
    }

    void sound(Sound value) {
        boolean keep = effect != null && value.night() == sound.night() && !value.plain();
        sound = value;
        if (!available()) return;
        try {
            if (!keep) release();
            if (value.plain()) return;
            if (effect == null) effect = new DynamicsEffect(session, value.night());
            effect.balance(value.left(), value.right());
        } catch (RuntimeException unsupported) {
            Log.w("Kadr", "No sound effects: " + unsupported.getClass().getSimpleName());
            release();
        }
    }

    void release() {
        if (effect != null) effect.release();
        effect = null;
    }
}

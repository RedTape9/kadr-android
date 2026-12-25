package dev.kadr;

import java.util.function.IntConsumer;

/** The menus behind the buttons of the player, one class per topic. */
final class PlayerMenus {
    final CaptureMenu capture;
    final PlaybackMenu playback;
    final SoundMenu sound;
    final CaptionMenu subtitles;
    final PictureMenu picture;

    PlayerMenus(PlayerActivity screen) {
        capture = new CaptureMenu(screen);
        playback = new PlaybackMenu(screen, capture);
        sound = new SoundMenu(screen);
        subtitles = new CaptionMenu(screen);
        picture = new PictureMenu(screen);
    }

    void timer() {
        playback.timer();
    }

    void choose(String title, String[] rows, int chosen, IntConsumer select) {
        playback.choose(title, rows, chosen, select);
    }

    void choose(String title, String[] rows, IntConsumer select) {
        playback.choose(title, rows, select);
    }

    void close() {
        subtitles.close();
    }
}

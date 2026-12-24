package dev.kadr;

/** The menus behind the buttons of the player, one class per topic. */
final class PlayerMenus {
    final CaptureMenu capture;
    final PlaybackMenu playback;
    final SoundMenu sound;
    final SubtitleMenu subtitles;
    final PictureMenu picture;

    PlayerMenus(PlayerActivity screen) {
        capture = new CaptureMenu(screen);
        playback = new PlaybackMenu(screen, capture);
        sound = new SoundMenu(screen);
        subtitles = new SubtitleMenu(screen);
        picture = new PictureMenu(screen);
    }

    void close() {
        subtitles.close();
    }
}

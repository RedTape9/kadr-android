package dev.kadr;

/** The menus behind the buttons of the player, one class per topic. */
final class PlayerMenus {
    final PlaybackMenu playback;
    final SoundMenu sound;
    final SubtitleMenu subtitles;
    final PictureMenu picture;

    PlayerMenus(PlayerActivity screen) {
        playback = new PlaybackMenu(screen);
        sound = new SoundMenu(screen);
        subtitles = new SubtitleMenu(screen);
        picture = new PictureMenu(screen);
    }

    void close() {
        subtitles.close();
    }
}

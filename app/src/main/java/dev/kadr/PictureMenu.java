package dev.kadr;

import java.util.List;

/** How the picture fills the screen. */
final class PictureMenu extends PlayerMenu {
    PictureMenu(PlayerActivity screen) {
        super(screen);
    }

    void show() {
        List<Aspect> values = Preferences.SCALE.options();
        choose(
                text(R.string.scale),
                values.stream().map(v -> Texts.scale(screen, v)).toArray(String[]::new),
                i -> service().preferences.chooseScale(values.get(i)));
    }
}

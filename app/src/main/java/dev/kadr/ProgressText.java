package dev.kadr;

import android.app.AlertDialog;

/** Says how far something slow has come. The work goes on if the screen closes. */
final class ProgressText {
    private final Screen screen;
    private final int text;
    private final AlertDialog dialog;

    /**
     * @param text with a place for the percentage
     */
    ProgressText(Screen screen, int text) {
        this.screen = screen;
        this.text = text;
        dialog =
                new AlertDialog.Builder(screen)
                        .setMessage(message(0))
                        .setCancelable(false)
                        .show();
    }

    private String message(int percent) {
        return screen.getString(text, Texts.percent(screen, percent / 100f));
    }

    void show(int percent) {
        if (!screen.isDestroyed()) dialog.setMessage(message(percent));
    }

    void close() {
        if (!screen.isDestroyed()) dialog.dismiss();
    }
}

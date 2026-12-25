package dev.kadr;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;

final class WebPage {
    private WebPage() {}

    /** Shows the address where no browser is installed, as on most televisions. */
    static void open(Screen screen, String address) {
        try {
            screen.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(address))
                            .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException none) {
            new AlertDialog.Builder(screen)
                    .setMessage(address)
                    .setPositiveButton(R.string.got_it, null)
                    .show();
        }
    }
}

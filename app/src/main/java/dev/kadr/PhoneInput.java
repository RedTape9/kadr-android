package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.Context;
import android.net.*;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.function.Function;

/**
 * Lets a phone in the same network fill in a form, because long addresses are a pain with a remote
 * control. The server behind it only lives as long as the dialog.
 */
final class PhoneInput {
    /** Finds the address of this device in the home network; null if there is none. */
    static Function<Context, InetAddress> network = PhoneInput::home;

    private final Screen screen;
    private final String title;
    private final List<EditText> fields = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();

    PhoneInput(Screen screen, String title) {
        this.screen = screen;
        this.title = title;
    }

    void add(EditText field, String label) {
        fields.add(field);
        labels.add(label);
    }

    /** Adds the button to a dialog with these fields, where it is worth it. */
    void offer(AlertDialog.Builder dialog) {
        if (Tv.is(screen) && !fields.isEmpty()) dialog.setNeutralButton(R.string.phone_input, null);
    }

    /** The dialog stays open below. */
    void connect(AlertDialog dialog) {
        Button button = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (button != null) button.setOnClickListener(v -> open());
    }

    private void open() {
        InetAddress address = network.apply(screen);
        if (address == null) {
            screen.toast(R.string.phone_offline);
            return;
        }
        AlertDialog[] dialog = new AlertDialog[1];
        PhoneServer server;
        try {
            server =
                    new PhoneServer(
                            address,
                            page(),
                            values -> screen.runOnUiThread(() -> take(dialog[0], values)));
        } catch (IOException refused) {
            screen.toast(R.string.phone_offline);
            return;
        }
        dialog[0] =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.phone_input)
                        .setView(content(server.address()))
                        .setNegativeButton(R.string.cancel, null)
                        .setOnDismissListener(d -> server.close())
                        .show();
        // Leaving the screen ends it as well.
        dialog[0].getWindow()
                .getDecorView()
                .addOnAttachStateChangeListener(
                        new android.view.View.OnAttachStateChangeListener() {
                            public void onViewAttachedToWindow(android.view.View view) {}

                            public void onViewDetachedFromWindow(android.view.View view) {
                                server.close();
                            }
                        });
        screen.whenStopped(dialog[0]::dismiss);
    }

    private ScrollView content(String address) {
        LinearLayout box = screen.box(true);
        screen.pad(box, 22, 8);
        ImageView code = new ImageView(screen);
        code.setImageDrawable(new QrPicture(QrCode.of(address)));
        code.setContentDescription(screen.getString(R.string.phone_code));
        box.addView(code, screen.dp(200), screen.dp(200));
        TextView hint = screen.text(screen.getString(R.string.phone_hint), 15, screen.palette.text());
        hint.setPadding(0, screen.dp(12), 0, screen.dp(8));
        box.addView(hint, MATCH_PARENT, WRAP_CONTENT);
        TextView link = screen.text(Texts.ltr(screen, address), 14, screen.palette.accent());
        box.addView(link, MATCH_PARENT, WRAP_CONTENT);
        TextView open = screen.text(screen.getString(R.string.phone_open), 13, screen.palette.muted());
        open.setPadding(0, screen.dp(8), 0, 0);
        box.addView(open, MATCH_PARENT, WRAP_CONTENT);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        ScrollView scroll = new Scroller(screen);
        scroll.addView(box);
        return scroll;
    }

    private PhoneServer.Page page() {
        List<PhoneServer.Field> wanted = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++)
            wanted.add(new PhoneServer.Field(labels.get(i), kind(fields.get(i).getInputType())));
        return new PhoneServer.Page(
                Texts.locale(screen).getLanguage(),
                title,
                screen.getString(R.string.phone_page_hint),
                screen.getString(R.string.phone_page_send),
                screen.getString(R.string.phone_page_done),
                wanted);
    }

    private static PhoneServer.Kind kind(int type) {
        if ((type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) return PhoneServer.Kind.LINES;
        return (type & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_PASSWORD
                ? PhoneServer.Kind.HIDDEN
                : PhoneServer.Kind.LINE;
    }

    /** What was left empty on the phone stays as it is. */
    private void take(AlertDialog dialog, List<String> values) {
        if (screen.isDestroyed()) return;
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        for (int i = 0; i < fields.size(); i++)
            if (!values.get(i).isEmpty()) fields.get(i).setText(values.get(i));
    }

    /** The address of this device in the home network, not that of a VPN or mobile network. */
    private static InetAddress home(Context context) {
        ConnectivityManager manager = SystemServices.lasting(context, ConnectivityManager.class);
        for (android.net.Network network : manager.getAllNetworks()) {
            NetworkCapabilities kind = manager.getNetworkCapabilities(network);
            LinkProperties link = manager.getLinkProperties(network);
            if (kind == null || link == null) continue;
            boolean home =
                    kind.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            || kind.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            if (!home || kind.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            for (LinkAddress each : link.getLinkAddresses())
                if (each.getAddress() instanceof Inet4Address
                        && each.getAddress().isSiteLocalAddress()) return each.getAddress();
        }
        return null;
    }
}

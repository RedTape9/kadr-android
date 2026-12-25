package dev.kadr;

import android.view.View;
import android.widget.*;

import dev.kadr.iptv.*;

import java.util.Map;
import java.util.function.Consumer;

/** Asks for portals and for devices in the home network. */
final class ServerForms {
    /** A device and where it usually is. */
    private record Device(IptvType type, String usual) {}

    private static final Device[] DEVICES = {
        new Device(IptvType.FRITZBOX, "http://fritz.box"),
        new Device(IptvType.HDHOMERUN, "http://hdhomerun.local"),
        new Device(IptvType.ENIGMA2, "http://192.168.1.5"),
        new Device(IptvType.TVHEADEND, "http://192.168.1.5:9981")
    };
    private final Screen screen;

    ServerForms(Screen screen) {
        this.screen = screen;
    }

    void portal(Consumer<IptvDraft> add) {
        Form form = new Form(screen, screen.getString(R.string.source_portal_type));
        EditText name = form.field(R.string.iptv_name, "", Form.NAME);
        EditText portal = form.field(R.string.source_portal_address, "", Form.ADDRESS);
        portal.setHint("http://…/stalker_portal/c/");
        SourceForms.warn(portal, form.note(R.string.iptv_unencrypted));
        EditText mac = form.field(R.string.source_mac, "", Form.PLAIN);
        form.note(R.string.source_mac_hint);
        form.show(
                R.string.iptv_add,
                () -> {
                    String address = server(portal);
                    if (address == null) return form.invalid(portal, R.string.iptv_error_address);
                    String login = mac(address, Form.text(mac));
                    if (login == null) return form.invalid(mac, R.string.source_mac_invalid);
                    add.accept(
                            IptvDraft.server(
                                    IptvType.PORTAL,
                                    SourceForms.name(name, address),
                                    new IptvAccess(address, login, "", Map.of())));
                    return true;
                });
    }

    /** Completed, or null if it is not valid. */
    private static String server(EditText field) {
        try {
            return XtreamAccess.server(Form.text(field));
        } catch (IptvException invalid) {
            return null;
        }
    }

    /** The MAC address in its usual notation, or null if it is not complete. */
    static String mac(String portal, String typed) {
        try {
            return StalkerAccess.of(portal, typed).mac();
        } catch (IptvException invalid) {
            return null;
        }
    }

    void device(Consumer<IptvDraft> add) {
        Form form = new Form(screen, screen.getString(R.string.source_home));
        String[] labels = new String[DEVICES.length];
        for (int i = 0; i < labels.length; i++) labels[i] = IptvTexts.type(screen, DEVICES[i].type());
        Spinner device = form.choice(R.string.source_device, labels, 0);
        EditText name = form.field(R.string.iptv_name, "", Form.NAME);
        EditText server = form.field(R.string.iptv_address, "", Form.ADDRESS);
        EditText user = form.field(R.string.iptv_user, "", Form.PLAIN);
        EditText lock = form.field(R.string.iptv_lock, "", Form.SECRET);
        form.note(R.string.source_login_hint);
        device.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    public void onItemSelected(AdapterView<?> parent, View row, int index, long id) {
                        server.setHint(DEVICES[index].usual());
                    }

                    public void onNothingSelected(AdapterView<?> parent) {}
                });
        server.setHint(DEVICES[0].usual());
        form.show(
                R.string.iptv_add,
                () -> {
                    IptvType type = DEVICES[device.getSelectedItemPosition()].type();
                    String address = server(server);
                    if (address == null) return form.invalid(server, R.string.iptv_error_address);
                    String title = Form.text(name);
                    boolean login = type.login();
                    add.accept(
                            IptvDraft.server(
                                    type,
                                    title.isEmpty() ? IptvTexts.type(screen, type) : title,
                                    new IptvAccess(
                                            address,
                                            login ? Form.text(user) : "",
                                            login ? Form.text(lock) : "",
                                            Map.of())));
                    return true;
                });
    }
}

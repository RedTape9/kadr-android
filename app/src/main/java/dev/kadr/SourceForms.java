package dev.kadr;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.*;

import dev.kadr.iptv.*;

import java.util.*;
import java.util.function.Consumer;

/** Asks for what is needed to add or change a source. */
final class SourceForms {
    private static final int[] HOURS = {0, 3, 6, 12, 24, 48, 168};
    private static final int[] BUFFERS = {0, 500, 1000, 2000, 5000, 10_000};
    private final Screen screen;

    SourceForms(Screen screen) {
        this.screen = screen;
    }

    private Form form(int title) {
        return new Form(screen, screen.getString(title));
    }

    private static boolean web(String address) {
        return address.toLowerCase(Locale.ROOT).matches("https?://[^\\s/?#]+.*");
    }

    /** Shows the note only while the address is not encrypted. */
    static void warn(EditText address, TextView note) {
        note.setTextColor(Palette.of(note.getContext()).accent());
        Runnable update =
                () ->
                        note.setVisibility(
                                IptvTexts.unencrypted(address.getText().toString())
                                        ? View.VISIBLE
                                        : View.GONE);
        address.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        update.run();
                    }
                });
        update.run();
    }

    void address(String known, Consumer<IptvDraft> add) {
        Form form = form(R.string.iptv_add_address);
        EditText name = form.field(R.string.iptv_name, "", Form.NAME);
        EditText address = form.field(R.string.iptv_address, known, Form.ADDRESS);
        warn(address, form.note(R.string.iptv_unencrypted));
        EditText agent = form.field(R.string.iptv_user_agent, "", Form.PLAIN);
        form.show(
                R.string.iptv_add,
                () -> {
                    String value = Form.text(address);
                    if (!web(value)) return form.invalid(address, R.string.iptv_error_address);
                    IptvDraft draft =
                            IptvDraft.address(
                                    name(name, value),
                                    new IptvAccess(value, "", "", agent(Form.text(agent))));
                    Optional<XtreamAccess> account = XtreamAccess.parse(value);
                    if (account.isPresent()) offer(draft, account.get(), add);
                    else add.accept(draft);
                    return true;
                });
    }

    private static Map<String, String> agent(String value) {
        return value.isEmpty() ? Map.of() : Map.of("User-Agent", value);
    }

    static String name(EditText field, String address) {
        String name = Form.text(field);
        if (!name.isEmpty()) return name;
        String host = android.net.Uri.parse(address).getHost();
        return host == null ? address : host;
    }

    /** The address of the list contains the login of an account that can do more. */
    private void offer(IptvDraft list, XtreamAccess account, Consumer<IptvDraft> add) {
        new android.app.AlertDialog.Builder(screen)
                .setTitle(R.string.iptv_account_found)
                .setMessage(R.string.iptv_account_offer)
                .setPositiveButton(
                        R.string.iptv_account_use,
                        (dialog, button) ->
                                add.accept(
                                        IptvDraft.xtream(
                                                list.name(),
                                                account,
                                                list.access().headers(),
                                                XtreamSource.Format.TS)))
                .setNegativeButton(
                        R.string.iptv_list_keep, (dialog, button) -> add.accept(list))
                .show();
    }

    void text(String known, Consumer<IptvDraft> add) {
        Form form = form(R.string.iptv_add_text);
        EditText name = form.field(R.string.iptv_name, "", Form.NAME);
        EditText text = form.field(R.string.iptv_list_text, known, Form.LINES);
        form.show(
                R.string.iptv_add,
                () -> {
                    String value = Form.text(text);
                    if (value.isEmpty()) return form.invalid(text, R.string.iptv_error_empty);
                    String title = Form.text(name);
                    add.accept(
                            IptvDraft.text(
                                    title.isEmpty()
                                            ? screen.getString(R.string.iptv_type_text)
                                            : title,
                                    value));
                    return true;
                });
    }

    void xtream(Consumer<IptvDraft> add) {
        Form form = form(R.string.iptv_add_xtream);
        EditText name = form.field(R.string.iptv_name, "", Form.NAME);
        EditText server = form.field(R.string.iptv_server, "", Form.ADDRESS);
        TextView note = form.note(R.string.iptv_unencrypted);
        warn(server, note);
        EditText user = form.field(R.string.iptv_user, "", Form.PLAIN);
        EditText password = form.field(R.string.iptv_lock, "", Form.SECRET);
        Spinner format = format(form, XtreamSource.Format.TS);
        form.show(
                R.string.iptv_add,
                () -> {
                    if (Form.text(user).isEmpty()) return form.invalid(user, R.string.iptv_missing);
                    if (Form.text(password).isEmpty())
                        return form.invalid(password, R.string.iptv_missing);
                    String address;
                    try {
                        address = XtreamAccess.server(Form.text(server));
                    } catch (IptvException invalid) {
                        return form.invalid(server, R.string.iptv_error_address);
                    }
                    add.accept(
                            IptvDraft.xtream(
                                    name(name, address),
                                    new XtreamAccess(address, Form.text(user), Form.text(password)),
                                    Map.of(),
                                    XtreamSource.Format.values()[format.getSelectedItemPosition()]));
                    return true;
                });
    }

    private Spinner format(Form form, XtreamSource.Format selected) {
        return form.choice(
                R.string.iptv_format,
                new String[] {
                    screen.getString(R.string.iptv_format_ts),
                    screen.getString(R.string.iptv_format_hls)
                },
                selected.ordinal());
    }

    /** What the user typed into {@link #edit}; the access is null if it stays as it is. */
    record Changes(String name, IptvAccess access) {}

    /**
     * @param access null if it can no longer be decrypted
     */
    void edit(IptvSourceInfo source, IptvAccess access, Consumer<Changes> save) {
        Form form = new Form(screen, source.name());
        EditText name = form.field(R.string.iptv_name, source.name(), Form.NAME);
        boolean account = source.type().server();
        boolean login = source.type().login();
        boolean portal = source.type() == IptvType.PORTAL;
        boolean server = account || source.type() == IptvType.M3U_ADDRESS;
        IptvAccess old = access == null ? new IptvAccess("") : access;
        EditText address = null, user = null, password = null, agent = null, headers = null;
        if (server) {
            form.note(R.string.iptv_keep_hint);
            address = secret(form, account ? R.string.iptv_server : R.string.iptv_address, Form.ADDRESS);
            if (!old.address().isEmpty()) address.setHint(IptvTexts.masked(old.address()));
            TextView note = form.note(R.string.iptv_unencrypted);
            if (IptvTexts.unencrypted(old.address())) note.setTextColor(screen.palette.accent());
            else warn(address, note);
        }
        if (login || portal)
            user = secret(form, portal ? R.string.source_mac : R.string.iptv_user, Form.PLAIN);
        if (login) password = secret(form, R.string.iptv_lock, Form.SECRET);
        if (server) {
            Map<String, String> others = new LinkedHashMap<>(old.headers());
            String known = others.remove("User-Agent");
            agent = form.field(R.string.iptv_user_agent, known == null ? "" : known, Form.PLAIN);
            headers = secret(form, R.string.iptv_headers, Form.LINES);
            headers.setHint(
                    others.isEmpty()
                            ? "Referer: https://…"
                            : String.join(": •••\n", others.keySet()) + ": •••");
        }
        EditText[] fields = {address, user, password, agent, headers};
        form.show(
                R.string.iptv_save,
                () -> {
                    String title = Form.text(name);
                    if (title.isEmpty()) return form.invalid(name, R.string.iptv_missing);
                    if (!server) {
                        save.accept(new Changes(title, null));
                        return true;
                    }
                    String place = keep(fields[0], old.address());
                    try {
                        if (account) place = XtreamAccess.server(place);
                        else if (!web(place)) throw new IptvException(IptvException.Reason.INVALID_ADDRESS);
                    } catch (IptvException invalid) {
                        return form.invalid(fields[0], R.string.iptv_error_address);
                    }
                    String who = login || portal ? keep(fields[1], old.user()) : "";
                    if (portal) who = ServerForms.mac(place, who);
                    if (who == null) return form.invalid(fields[1], R.string.source_mac_invalid);
                    Map<String, String> sent = headers(Form.text(fields[4]));
                    if (sent == null) return form.invalid(fields[4], R.string.iptv_headers_invalid);
                    if (sent.isEmpty()) sent = new LinkedHashMap<>(old.headers());
                    sent.remove("User-Agent");
                    sent.putAll(agent(Form.text(fields[3])));
                    IptvAccess changed =
                            new IptvAccess(
                                    place,
                                    who,
                                    login ? keep(fields[2], old.password()) : "",
                                    sent);
                    save.accept(new Changes(title, changed.equals(old) ? null : changed));
                    return true;
                });
    }

    private EditText secret(Form form, int label, int type) {
        EditText field = form.field(label, "", type);
        field.setHint(R.string.iptv_unchanged);
        return field;
    }

    private static String keep(EditText field, String old) {
        String typed = Form.text(field);
        return typed.isEmpty() ? old : typed;
    }

    /** One header per line, or null if one is not valid. */
    static Map<String, String> headers(String text) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            if (line.trim().isEmpty()) continue;
            int colon = line.indexOf(':');
            if (colon < 1 || !line.substring(0, colon).trim().matches("[A-Za-z0-9-]{1,64}"))
                return null;
            result.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
        }
        return result;
    }

    interface Settings {
        void save(IptvOptions options, XtreamSource.Format format);
    }

    void settings(IptvSourceInfo source, Settings save) {
        IptvOptions old = source.options();
        Form form = new Form(screen, source.name());
        boolean updatable = source.type().updatable();
        String[] intervals = new String[HOURS.length];
        for (int i = 0; i < HOURS.length; i++)
            intervals[i] =
                    HOURS[i] == 0
                            ? screen.getString(R.string.iptv_never)
                            : screen.getResources()
                                    .getQuantityString(R.plurals.iptv_hours, HOURS[i], HOURS[i]);
        Spinner refresh =
                !updatable
                        ? null
                        : form.choice(
                                R.string.iptv_refresh, intervals, index(HOURS, old.refreshHours()));
        CheckBox wifi = !updatable ? null : form.check(R.string.iptv_wifi_only, old.wifiOnly());
        CheckBox merge = form.check(R.string.iptv_merge, old.merge());
        Spinner format =
                source.type() == IptvType.XTREAM ? format(form, source.format()) : null;
        Spinner buffer =
                form.choice(
                        R.string.iptv_buffer, buffers(screen), index(BUFFERS, old.buffer()));
        EditText timeout = form.field(R.string.iptv_timeout, "" + old.timeout(), Form.NUMBER);
        EditText connections =
                form.field(R.string.iptv_connection_limit, number(old.connections()), Form.NUMBER);
        connections.setHint(R.string.iptv_connection_auto);
        EditText udpxy = form.field(R.string.iptv_udpxy, old.udpxy(), Form.ADDRESS);
        udpxy.setHint("http://192.168.1.1:4022");
        EditText proxy = form.field(R.string.iptv_proxy, old.proxy(), Form.ADDRESS);
        proxy.setHint("host:8080");
        form.note(R.string.iptv_proxy_note);
        form.show(
                R.string.iptv_save,
                () -> {
                    if (!Form.text(proxy).isEmpty() && !Http.validProxy(Form.text(proxy)))
                        return form.invalid(proxy, R.string.iptv_proxy_invalid);
                    if (!Form.text(udpxy).isEmpty() && !web(Form.text(udpxy)))
                        return form.invalid(udpxy, R.string.iptv_error_address);
                    save.save(
                            new IptvOptions(
                                    updatable ? HOURS[refresh.getSelectedItemPosition()] : 0,
                                    updatable && wifi.isChecked(),
                                    Math.max(5, Math.min(300, number(timeout, old.timeout()))),
                                    number(connections, 0),
                                    BUFFERS[buffer.getSelectedItemPosition()],
                                    Form.text(udpxy),
                                    Form.text(proxy),
                                    merge.isChecked()),
                            format == null
                                    ? source.format()
                                    : XtreamSource.Format.values()[format.getSelectedItemPosition()]);
                    return true;
                });
    }

    static String[] buffers(Screen screen) {
        String[] result = new String[BUFFERS.length];
        for (int i = 0; i < BUFFERS.length; i++) result[i] = IptvTexts.buffer(screen, BUFFERS[i]);
        return result;
    }

    private static int index(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] >= value) return i;
        return values.length - 1;
    }

    private static String number(int value) {
        return value == 0 ? "" : "" + value;
    }

    private static int number(EditText field, int fallback) {
        try {
            return Integer.parseInt(Form.text(field));
        } catch (NumberFormatException none) {
            return fallback;
        }
    }

    void guide(Consumer<IptvAccess> add, Runnable file) {
        Form form = form(R.string.iptv_guide_add);
        form.note(R.string.iptv_guide_hint);
        EditText address = form.field(R.string.iptv_address, "", Form.ADDRESS);
        warn(address, form.note(R.string.iptv_unencrypted));
        android.app.AlertDialog dialog =
                form.show(
                        R.string.iptv_add,
                        () -> {
                            String value = Form.text(address);
                            if (!web(value))
                                return form.invalid(address, R.string.iptv_error_address);
                            add.accept(new IptvAccess(value));
                            return true;
                        });
        Button pick = new Button(screen, null, android.R.attr.borderlessButtonStyle);
        pick.setText(R.string.iptv_add_file);
        pick.setAllCaps(false);
        pick.setTextColor(screen.palette.accent());
        pick.setOnClickListener(
                v -> {
                    dialog.dismiss();
                    file.run();
                });
        ((LinearLayout) address.getParent()).addView(pick);
    }
}

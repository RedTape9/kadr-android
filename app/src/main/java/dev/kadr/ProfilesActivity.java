package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.*;

import java.util.*;

/** Who watches TV here, and what is locked for them. */
public final class ProfilesActivity extends Screen {
    private static final Integer[] AGES = {0, 6, 10, 12, 14, 16, 18};

    /** Common in the names of channels for adults. */
    private static final String SUGGESTED = "xxx, adult, adults, 18+, porn, erotic, erotik";

    private Parental parental;
    private Rows rows;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        parental = app().iptv.parental;
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        pad(header, 6, 4);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.profiles), 20);
        single(title);
        pad(title, 6, 0);
        flex(header, title);
        root.addView(header, MATCH_PARENT, dp(56));
        rows = new Rows(this);
        flex(root, rows.view);
        setContentView(root);
    }

    protected void onStart() {
        super.onStart();
        reload();
    }

    private void reload() {
        app().iptv.<List<Profile>>profiles(
                Profiles::list,
                List.of(),
                found -> {
                    if (!isDestroyed()) show(found);
                });
    }

    private void show(List<Profile> profiles) {
        rows.clear();
        rows.note(R.string.profiles_hint, null);
        for (Profile each : profiles) {
            Rows.Row row =
                    rows.row(
                            (each.active() ? "✓  " : "") + each.title(this),
                            facts(each),
                            () -> choose(each));
            row.view()
                    .addView(
                            icon(
                                    R.drawable.ic_more,
                                    R.string.more,
                                    () -> parental.ask(this, () -> menu(each))));
        }
        rows.button(R.string.profile_new, () -> parental.ask(this, this::create));
        if (parental.unlocked() && app().pin.exists())
            rows.button(
                    R.string.profile_relock,
                    () -> {
                        parental.lock();
                        reload();
                    });
        rows.note(R.string.profile_lock_hint, null);
    }

    private String facts(Profile profile) {
        if (!profile.restricted()) return getString(R.string.profile_free);
        List<String> facts = new ArrayList<>();
        if (profile.age() > 0) facts.add(age(profile.age()));
        if (!profile.words().isEmpty()) facts.add(getString(R.string.profile_words));
        if (profile.locks() > 0)
            facts.add(
                    getResources()
                            .getQuantityString(
                                    R.plurals.profile_locks, profile.locks(), profile.locks()));
        if (profile.settings()) facts.add(getString(R.string.profile_settings));
        return String.join("  ·  ", facts);
    }

    private String age(int age) {
        return age == 0
                ? getString(R.string.profile_age_any)
                : getResources().getQuantityString(R.plurals.profile_age_until, age, age);
    }

    private void choose(Profile profile) {
        if (profile.active()) return;
        parental.choose(
                this,
                profile,
                () -> {
                    toast(getString(R.string.profile_chosen, profile.title(this)));
                    reload();
                });
    }

    private void create() {
        name(R.string.profile_new, "", name -> parental.create(name, this::reload));
    }

    private void name(int title, String known, java.util.function.Consumer<String> save) {
        Form form = new Form(this, getString(title));
        EditText name = form.field(R.string.profile_name, known, Form.NAME);
        form.show(
                android.R.string.ok,
                () -> {
                    String text = Form.text(name);
                    if (text.isEmpty()) return form.invalid(name, R.string.iptv_missing);
                    save.accept(text.substring(0, Math.min(60, text.length())));
                    return true;
                });
    }

    private void menu(Profile profile) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.profile_rules));
        actions.add(() -> rules(profile));
        labels.add(getString(R.string.iptv_rename));
        actions.add(
                () ->
                        name(
                                R.string.iptv_rename,
                                profile.title(this),
                                name -> parental.rename(profile, name, this::reload)));
        if (!profile.active()) {
            labels.add(getString(R.string.iptv_delete));
            actions.add(() -> delete(profile));
        }
        new AlertDialog.Builder(this)
                .setTitle(profile.title(this))
                .setItems(labels.toArray(new String[0]), (dialog, i) -> actions.get(i).run())
                .show();
    }

    private void rules(Profile profile) {
        String[] ages = new String[AGES.length];
        for (int i = 0; i < ages.length; i++) ages[i] = age(AGES[i]);
        Form form = new Form(this, profile.title(this));
        Spinner age =
                form.choice(
                        R.string.profile_age,
                        ages,
                        Math.max(0, Arrays.asList(AGES).indexOf(profile.age())));
        EditText words = form.field(R.string.profile_words, profile.words(), Form.PLAIN);
        words.setHint(SUGGESTED);
        CheckBox suggested = form.check(R.string.profile_words_suggested, false);
        suggested.setOnCheckedChangeListener(
                (box, on) -> {
                    if (on && Form.text(words).isEmpty()) words.setText(SUGGESTED);
                });
        CheckBox listed = form.check(R.string.profile_listed, profile.listed());
        CheckBox settings = form.check(R.string.profile_settings_lock, profile.settings());
        form.show(
                android.R.string.ok,
                () -> {
                    String text = Form.text(words);
                    if (text.length() > Profile.LONGEST_WORDS)
                        return form.invalid(words, R.string.profile_words_long);
                    parental.change(
                            profile.with(
                                    AGES[age.getSelectedItemPosition()],
                                    text,
                                    listed.isChecked(),
                                    settings.isChecked()),
                            this::reload);
                    return true;
                });
    }

    private void delete(Profile profile) {
        new AlertDialog.Builder(this)
                .setTitle(profile.title(this))
                .setMessage(R.string.profile_delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.iptv_delete,
                        (dialog, button) -> parental.delete(profile, this::reload))
                .show();
    }
}

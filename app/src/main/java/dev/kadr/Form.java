package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.function.BooleanSupplier;

/** A dialog with labelled fields that stays open until its input is valid. */
final class Form {
    static final int ADDRESS =
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    static final int NAME = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
    static final int PLAIN =
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
    static final int SECRET = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    static final int NUMBER = InputType.TYPE_CLASS_NUMBER;
    static final int LINES = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private final Screen screen;
    private final String title;
    private final LinearLayout fields;
    private final PhoneInput phone;

    Form(Screen screen, String title) {
        this.screen = screen;
        this.title = title;
        phone = new PhoneInput(screen, title);
        fields = screen.box(true);
        fields.setGravity(Gravity.START);
        screen.pad(fields, 22, 8);
    }

    Screen screen() {
        return screen;
    }

    EditText field(int label, String value, int type) {
        label(label);
        EditText field = new EditText(screen);
        field.setInputType(type);
        if (type == LINES) {
            field.setMinLines(4);
            field.setMaxLines(8);
            field.setGravity(Gravity.TOP | Gravity.START);
        }
        field.setText(value);
        field.setContentDescription(screen.getString(label));
        field.setMinHeight(screen.dp(48));
        // Secrets and addresses are nothing for the system to learn or fill in.
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        fields.addView(field, MATCH_PARENT, WRAP_CONTENT);
        phone.add(field, screen.getString(label));
        return field;
    }

    CheckBox check(int label, boolean value) {
        CheckBox box = new CheckBox(screen);
        box.setText(label);
        box.setTextSize(15);
        box.setTextColor(screen.palette.text());
        box.setMinHeight(screen.dp(48));
        box.setChecked(value);
        fields.addView(box, MATCH_PARENT, WRAP_CONTENT);
        return box;
    }

    Spinner choice(int label, String[] options, int selected) {
        label(label);
        Spinner spinner = new Spinner(screen);
        spinner.setAdapter(
                new ArrayAdapter<>(
                        screen, android.R.layout.simple_spinner_dropdown_item, options) {
                    @Override
                    public View getView(int position, View old, ViewGroup parent) {
                        return whole(super.getView(position, old, parent));
                    }

                    @Override
                    public View getDropDownView(int position, View old, ViewGroup parent) {
                        return whole(super.getDropDownView(position, old, parent));
                    }
                });
        spinner.setSelection(selected);
        spinner.setContentDescription(screen.getString(label));
        spinner.setMinimumHeight(screen.dp(48));
        fields.addView(spinner, MATCH_PARENT, WRAP_CONTENT);
        return spinner;
    }

    /** The row of the system cuts off what does not fit in one line, such as long dates. */
    private View whole(View row) {
        TextView text = (TextView) row;
        text.setSingleLine(false);
        text.setEllipsize(null);
        text.setMinHeight(screen.dp(48));
        text.getLayoutParams().height = WRAP_CONTENT;
        return text;
    }

    TextView note(int text) {
        TextView note = screen.text(screen.getString(text), 13, screen.palette.muted());
        note.setGravity(Gravity.START);
        screen.pad(note, 0, 8);
        fields.addView(note, MATCH_PARENT, WRAP_CONTENT);
        return note;
    }

    /** Opens a page in the browser. */
    void link(int text, String address) {
        TextView link = screen.heading(screen.getString(text), 15);
        link.setTextColor(screen.palette.accent());
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setMinHeight(screen.dp(48));
        link.setFocusable(true);
        link.setOnClickListener(v -> screen.browse(address));
        fields.addView(link, MATCH_PARENT, WRAP_CONTENT);
    }

    private void label(int text) {
        TextView label = screen.text(screen.getString(text), 13, screen.palette.muted());
        label.setGravity(Gravity.START);
        label.setPadding(screen.dp(4), screen.dp(10), 0, 0);
        fields.addView(label, MATCH_PARENT, WRAP_CONTENT);
    }

    /**
     * @param submit returns whether the input was valid; otherwise it marks the field
     */
    AlertDialog show(int button, BooleanSupplier submit) {
        ScrollView scroll = new Scroller(screen);
        scroll.addView(fields);
        AlertDialog.Builder builder =
                new AlertDialog.Builder(screen)
                        .setTitle(title)
                        .setView(scroll)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(button, null);
        phone.offer(builder);
        AlertDialog dialog = builder.show();
        phone.connect(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            if (submit.getAsBoolean()) dialog.dismiss();
                        });
        return dialog;
    }

    static String text(EditText field) {
        return field.getText().toString().trim();
    }

    boolean invalid(EditText field, int message) {
        field.setError(screen.getString(message));
        field.requestFocus();
        return false;
    }
}

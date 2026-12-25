package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.annotation.SuppressLint;
import android.content.*;
import android.speech.RecognizerIntent;
import android.view.View;
import android.widget.*;

import java.util.List;

/** A search field with a microphone where the device understands speech. */
@SuppressLint("ViewConstructor")
final class VoiceField extends LinearLayout {
    static final int REQUEST = 900;
    private final EditText field;
    private final ImageButton microphone;

    VoiceField(Screen screen, EditText field) {
        super(screen);
        this.field = field;
        screen.flex(this, field);
        microphone = screen.icon(R.drawable.ic_mic, R.string.voice_search, () -> listen(screen));
        if (intent().resolveActivity(screen.getPackageManager()) != null)
            addView(microphone, screen.dp(48), WRAP_CONTENT);
    }

    /** Both come and go together, whoever shows the field. */
    @Override
    protected void onMeasure(int width, int height) {
        microphone.setVisibility(field.getVisibility());
        super.onMeasure(width, height);
    }

    private static Intent intent() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
    }

    private void listen(Screen screen) {
        try {
            String language = Texts.locale(screen).toLanguageTag();
            screen.startActivityForResult(
                    intent().putExtra(RecognizerIntent.EXTRA_LANGUAGE, language), REQUEST);
        } catch (ActivityNotFoundException gone) {
            screen.toast(R.string.voice_none);
        }
    }

    /** Puts what was understood into the field of the screen. */
    static void result(Screen screen, Intent data) {
        List<String> found =
                data == null
                        ? null
                        : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        VoiceField search = find(screen.getWindow().getDecorView());
        if (search == null || found == null || found.isEmpty()) return;
        search.field.setVisibility(View.VISIBLE);
        search.field.setText(found.get(0));
        search.field.setSelection(search.field.length());
    }

    private static VoiceField find(View view) {
        if (view instanceof VoiceField field) return field;
        if (view instanceof android.view.ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                VoiceField found = find(group.getChildAt(i));
                if (found != null) return found;
            }
        return null;
    }
}

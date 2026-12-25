package dev.kadr;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

/** Shows the whole title of a dialog; the one of the system cuts it off after two lines. */
public final class DialogTitle extends TextView {
    public DialogTitle(Context context, AttributeSet attributes) {
        super(context, attributes);
        setSingleLine(false);
        setMaxLines(Integer.MAX_VALUE);
        setEllipsize(null);
    }
}

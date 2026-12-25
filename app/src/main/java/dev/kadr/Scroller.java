package dev.kadr;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ScrollView;

/**
 * Takes the focus only for text that is too long for the screen, which could not be read with arrow
 * keys otherwise. A plain ScrollView hides the focus in many dialogs.
 */
public final class Scroller extends ScrollView {
    public Scroller(Context context) {
        this(context, null);
    }

    public Scroller(Context context, AttributeSet attributes) {
        super(context, attributes);
        setForeground(context.getDrawable(R.drawable.focus_ring));
    }

    /** Dialogs and the base class set what only the content can tell. */
    @Override
    public void setFocusable(boolean focusable) {}

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View content = getChildAt(0);
        boolean longer =
                content != null
                        && content.getHeight()
                                > getHeight() - getPaddingTop() - getPaddingBottom();
        boolean text = longer && content.getFocusables(FOCUS_DOWN).isEmpty();
        if (text != isFocusable()) super.setFocusable(text);
    }

    /** The base class looks for a place on the screen, which does not work before the layout. */
    @Override
    protected boolean onRequestFocusInDescendants(int direction, Rect from) {
        return super.onRequestFocusInDescendants(direction, from)
                || getChildCount() > 0 && getChildAt(0).requestFocus(direction, from);
    }
}

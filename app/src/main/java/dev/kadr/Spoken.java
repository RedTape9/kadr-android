package dev.kadr;

import android.content.Context;
import android.icu.text.MeasureFormat;
import android.icu.util.*;
import android.os.Build;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Switch;

import java.util.*;
import java.util.function.*;

/** What screen readers say about views that do not explain themselves. */
final class Spoken {
    private Spoken() {}

    /** Is asked when the view is read, so that a running time is not announced every second. */
    private static void describe(View view, Consumer<AccessibilityNodeInfo> change) {
        view.setAccessibilityDelegate(
                new View.AccessibilityDelegate() {
                    @Override
                    public void onInitializeAccessibilityNodeInfo(
                            View host, AccessibilityNodeInfo info) {
                        super.onInitializeAccessibilityNodeInfo(host, info);
                        change.accept(info);
                    }
                });
    }

    static void value(View view, String name, Supplier<String> value) {
        view.setContentDescription(name);
        describe(
                view,
                info -> {
                    if (Build.VERSION.SDK_INT >= 30) info.setStateDescription(value.get());
                    else info.setContentDescription(name + ", " + value.get());
                });
    }

    /** A row that works like the switch it contains. */
    static void toggle(View row, Switch mark) {
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        describe(
                row,
                info -> {
                    info.setClassName(Switch.class.getName());
                    info.setCheckable(true);
                    info.setChecked(mark.isChecked());
                });
    }

    /** Marks a row of a list; its selection already means the focus. */
    static void current(View row, boolean current) {
        if (Build.VERSION.SDK_INT >= 30)
            row.setStateDescription(
                    current ? row.getResources().getString(R.string.state_current) : null);
    }

    static void heading(View view) {
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    /** Announces a part of the screen when it appears. */
    static void pane(View view, CharSequence title) {
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityPaneTitle(title);
    }

    /** Such as "1 hour, 2 minutes, 3 seconds". */
    static String time(Context context, long milliseconds) {
        long seconds = Math.max(0, milliseconds) / 1000;
        List<Measure> parts = new ArrayList<>();
        if (seconds >= 3600) parts.add(new Measure(seconds / 3600, MeasureUnit.HOUR));
        if (seconds / 60 % 60 > 0) parts.add(new Measure(seconds / 60 % 60, MeasureUnit.MINUTE));
        if (seconds % 60 > 0 || parts.isEmpty())
            parts.add(new Measure(seconds % 60, MeasureUnit.SECOND));
        return MeasureFormat.getInstance(Texts.locale(context), MeasureFormat.FormatWidth.WIDE)
                .formatMeasures(parts.toArray(new Measure[0]));
    }

    static String position(Context context, long time, long length) {
        return length <= 0
                ? time(context, time)
                : context.getString(
                        R.string.position_of, time(context, time), time(context, length));
    }
}

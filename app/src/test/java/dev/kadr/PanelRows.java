package dev.kadr;

import static org.junit.Assert.*;

import android.view.*;

import java.util.*;
import java.util.function.Predicate;

/** The rows of a menu that is open on top of the video. */
final class PanelRows {
    private PanelRows() {}

    private static void collect(View view, List<View> rows) {
        if (view.getTag() instanceof PlayerPanel.Choice) rows.add(view);
        else if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), rows);
    }

    private static List<View> views(PlayerActivity player) {
        assertTrue("No menu is open", player.panel.open());
        List<View> rows = new ArrayList<>();
        collect(player.panel, rows);
        return rows;
    }

    private static String label(View row) {
        return ((PlayerPanel.Choice) row.getTag()).label();
    }

    static List<String> of(PlayerActivity player) {
        return views(player).stream().map(PanelRows::label).toList();
    }

    static void pick(PlayerActivity player, Predicate<String> wanted) {
        for (View row : views(player))
            if (wanted.test(label(row))) {
                assertTrue(row.performClick());
                return;
            }
        fail("Not in " + of(player));
    }

    static void pick(PlayerActivity player, int index) {
        assertTrue(views(player).get(index).performClick());
    }
}

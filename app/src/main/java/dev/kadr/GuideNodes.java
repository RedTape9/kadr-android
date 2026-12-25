package dev.kadr;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.*;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;

import java.util.*;

/** Presents every visible cell of the guide to screen readers as a view of its own. */
final class GuideNodes extends AccessibilityNodeProvider {
    private static final String BUTTON = android.widget.Button.class.getName();
    private final GuideGrid grid;
    private final Map<String, Integer> ids = new HashMap<>();
    private int focus = View.NO_ID, hovered = View.NO_ID;

    GuideNodes(GuideGrid grid) {
        this.grid = grid;
    }

    /** Stays the same while scrolling. */
    int id(GuideGrid.Cell cell) {
        String slot = cell.slot() == null ? "" : "" + cell.slot().start();
        return ids.computeIfAbsent(cell.row() + "/" + slot, unused -> ids.size() + 1);
    }

    private GuideGrid.Cell cell(int id) {
        for (GuideGrid.Cell cell : grid.cells()) if (id(cell) == id) return cell;
        return null;
    }

    private boolean on() {
        AccessibilityManager manager =
                grid.getContext().getSystemService(AccessibilityManager.class);
        return manager != null && manager.isEnabled();
    }

    void changed() {
        if (on()) grid.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }

    @Override
    @SuppressWarnings("deprecation") // The replacement needs Android 11.
    public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
        if (id != HOST_VIEW_ID) return node(id);
        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(grid);
        grid.onInitializeAccessibilityNodeInfo(info);
        for (GuideGrid.Cell cell : grid.cells()) info.addChild(grid, id(cell));
        info.setScrollable(true);
        for (AccessibilityAction action :
                List.of(
                        AccessibilityAction.ACTION_SCROLL_FORWARD,
                        AccessibilityAction.ACTION_SCROLL_BACKWARD,
                        AccessibilityAction.ACTION_SCROLL_LEFT,
                        AccessibilityAction.ACTION_SCROLL_RIGHT)) info.addAction(action);
        return info;
    }

    @SuppressWarnings("deprecation")
    private AccessibilityNodeInfo node(int id) {
        GuideGrid.Cell cell = cell(id);
        if (cell == null) return null;
        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(grid, id);
        info.setPackageName(grid.getContext().getPackageName());
        info.setClassName(BUTTON);
        info.setParent(grid);
        info.setContentDescription(grid.describe(cell));
        Rect bounds = new Rect();
        info.setVisibleToUser(grid.uncover(cell, bounds) && grid.isShown());
        info.setBoundsInParent(bounds);
        int[] place = new int[2];
        grid.getLocationOnScreen(place);
        bounds.offset(place[0], place[1]);
        info.setBoundsInScreen(bounds);
        info.setEnabled(true);
        info.setClickable(true);
        info.addAction(AccessibilityAction.ACTION_CLICK);
        info.setAccessibilityFocused(focus == id);
        info.addAction(
                focus == id
                        ? AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                        : AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
        return info;
    }

    @Override
    public boolean performAction(int id, int action, Bundle arguments) {
        if (id == HOST_VIEW_ID) return scroll(action, arguments);
        GuideGrid.Cell cell = cell(id);
        if (cell == null) return false;
        switch (action) {
            case AccessibilityNodeInfo.ACTION_CLICK -> grid.open(cell);
            case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                focus = id;
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
            }
            case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                if (focus == id) focus = View.NO_ID;
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean scroll(int action, Bundle arguments) {
        boolean mirrored = grid.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) grid.turn(0, 1);
        else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) grid.turn(0, -1);
        else if (action == android.R.id.accessibilityActionScrollLeft)
            grid.turn(mirrored ? 1 : -1, 0);
        else if (action == android.R.id.accessibilityActionScrollRight)
            grid.turn(mirrored ? -1 : 1, 0);
        else return grid.performAccessibilityAction(action, arguments);
        return true;
    }

    @SuppressWarnings("deprecation")
    private void send(int id, int type) {
        GuideGrid.Cell cell = cell(id);
        if (!on() || grid.getParent() == null || cell == null) return;
        AccessibilityEvent event = AccessibilityEvent.obtain(type);
        event.setPackageName(grid.getContext().getPackageName());
        event.setClassName(BUTTON);
        event.setContentDescription(grid.describe(cell));
        event.setSource(grid, id);
        grid.getParent().requestSendAccessibilityEvent(grid, event);
    }

    /** Lets a finger explore the cells. */
    boolean hover(MotionEvent event) {
        if (!on()) return false;
        boolean leaves = event.getAction() == MotionEvent.ACTION_HOVER_EXIT;
        GuideGrid.Cell cell = leaves ? null : grid.cell(event.getX(), event.getY());
        int now = cell == null ? View.NO_ID : id(cell);
        if (now == hovered) return now != View.NO_ID;
        if (hovered != View.NO_ID) send(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
        hovered = now;
        if (now != View.NO_ID) send(now, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
        return true;
    }
}

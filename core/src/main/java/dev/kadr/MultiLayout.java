package dev.kadr;

import java.util.ArrayList;
import java.util.List;

/** Arranges several pictures on one screen without cutting anything off. */
public final class MultiLayout {
    /** In the unit of the screen. */
    public record Area(int left, int top, int width, int height) {}

    private static final double PICTURE = 16 / 9.0;

    private MultiLayout() {}

    /** All pictures in the same size, as large as possible. */
    public static List<Area> grid(int count, int width, int height) {
        return fill(count, columns(count, width, height), 0, 0, width, height);
    }

    private static int columns(int count, int width, int height) {
        int columns = 1;
        double best = 0;
        for (int each = 1; each <= count; each++) {
            int rows = (count + each - 1) / each;
            double size = Math.min(width / (double) each, height / (double) rows * PICTURE);
            if (size > best) {
                best = size;
                columns = each;
            }
        }
        return columns;
    }

    private static List<Area> fill(
            int count, int columns, int left, int top, int width, int height) {
        List<Area> result = new ArrayList<>();
        int rows = (count + columns - 1) / columns;
        for (int i = 0; i < count; i++) {
            int row = i / columns;
            // A last row that is not full is centred.
            int inRow = Math.min(columns, count - row * columns);
            int shift = (columns - inRow) * width / columns / 2;
            int from = i % columns * width / columns, to = (i % columns + 1) * width / columns;
            int upper = row * height / rows, lower = (row + 1) * height / rows;
            result.add(new Area(left + shift + from, top + upper, to - from, lower - upper));
        }
        return result;
    }

    /** The first picture is large, the others are beside or below it. */
    public static List<Area> focus(int count, int width, int height) {
        if (count < 2) return grid(count, width, height);
        int others = count - 1;
        boolean beside = width > height;
        List<Area> result = new ArrayList<>();
        if (beside) {
            // More than four in one column would be too small.
            int columns = others > 4 ? 2 : 1;
            int large = width * (columns == 1 ? 3 : 2) / (columns == 1 ? 4 : 3);
            result.add(new Area(0, 0, large, height));
            result.addAll(fill(others, columns, large, 0, width - large, height));
        } else {
            int large = Math.min(height / 2, (int) (width / PICTURE));
            // At least two next to each other, or they would be as large as the first one.
            int columns = Math.max(2, columns(others, width, height - large));
            int rows = (others + columns - 1) / columns;
            int small =
                    Math.min((height - large) / rows, (int) (width / (double) columns / PICTURE));
            int top = (height - large - rows * small) / 2;
            result.add(new Area(0, top, width, large));
            result.addAll(fill(others, columns, 0, top + large, width, rows * small));
        }
        return result;
    }
}

package dev.kadr;

/** Reads aspect ratios as people write them. */
public final class Ratio {
    private static final float NARROWEST = .2f, WIDEST = 5;

    private Ratio() {}

    /**
     * @param text such as 16:9, 2,35:1 or 1.85
     * @return width through height, or 0 if the text makes no sense
     */
    public static float parse(String text) {
        String[] sides = text.replace('∶', ':').replace('/', ':').replace(',', '.').split(":", -1);
        if (sides.length > 2) return 0;
        try {
            float width = Float.parseFloat(sides[0].trim());
            float height = sides.length == 1 ? 1 : Float.parseFloat(sides[1].trim());
            float ratio = width / height;
            boolean usable = width > 0 && ratio >= NARROWEST && ratio <= WIDEST;
            return usable ? ratio : 0;
        } catch (NumberFormatException bad) {
            return 0;
        }
    }
}

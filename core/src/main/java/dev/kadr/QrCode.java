package dev.kadr;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * A QR code (ISO 18004) for short addresses: bytes only, error correction level M, versions 1 to
 * 10. Larger codes would be hard to read from a sofa anyway.
 */
public final class QrCode {
    private static final int LARGEST = 10;
    /** Error correction bytes per block and number of blocks, by version. */
    private static final int[] CHECKS = {0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};

    private static final int[] BLOCKS = {0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};
    private static final int LEVEL_M = 0;

    public final int size;
    private final int version;
    private final boolean[][] dark, fixed;

    /** Throws an IllegalArgumentException if the text is too long. */
    public static QrCode of(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        for (int version = 1; version <= LARGEST; version++)
            if (data.length <= capacity(version)) return new QrCode(version, data);
        throw new IllegalArgumentException("Too long for a QR code");
    }

    private static int lengthBits(int version) {
        return version < 10 ? 8 : 16;
    }

    private static int capacity(int version) {
        return (contentBytes(version) * 8 - 4 - lengthBits(version)) / 8;
    }

    private static int contentBytes(int version) {
        return allBytes(version) - CHECKS[version] * BLOCKS[version];
    }

    /** Bytes that fit between the patterns. */
    private static int allBytes(int version) {
        int bits = (16 * version + 128) * version + 64;
        if (version >= 2) {
            int rows = version / 7 + 2;
            bits -= (25 * rows - 10) * rows - 55;
            if (version >= 7) bits -= 36;
        }
        return bits / 8;
    }

    private QrCode(int version, byte[] data) {
        this.version = version;
        size = version * 4 + 17;
        dark = new boolean[size][size];
        fixed = new boolean[size][size];
        patterns();
        place(protect(encode(data)));
        int best = 0, least = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            mask(mask);
            format(mask);
            int penalty = penalty();
            if (penalty < least) {
                least = penalty;
                best = mask;
            }
            mask(mask);
        }
        mask(best);
        format(best);
    }

    public boolean dark(int x, int y) {
        return x >= 0 && y >= 0 && x < size && y < size && dark[y][x];
    }

    private byte[] encode(byte[] data) {
        byte[] result = new byte[contentBytes(version)];
        int[] at = {0};
        append(result, at, 4, 4);
        append(result, at, data.length, lengthBits(version));
        for (byte each : data) append(result, at, each & 0xff, 8);
        at[0] = Math.min(at[0] + 4, result.length * 8);
        int filler = 0xec;
        for (int i = (at[0] + 7) / 8; i < result.length; i++) {
            result[i] = (byte) filler;
            filler ^= 0xec ^ 0x11;
        }
        return result;
    }

    private static void append(byte[] to, int[] at, int value, int bits) {
        for (int i = bits - 1; i >= 0; i--, at[0]++)
            to[at[0] / 8] |= (byte) ((value >> i & 1) << 7 - at[0] % 8);
    }

    /** Splits the content into blocks, adds the check bytes and mixes the blocks. */
    private byte[] protect(byte[] content) {
        int blocks = BLOCKS[version], checks = CHECKS[version], all = allBytes(version);
        int shorter = blocks - all % blocks, length = all / blocks - checks;
        byte[][] parts = new byte[blocks][], ends = new byte[blocks][];
        int[] divisor = divisor(checks);
        for (int i = 0, from = 0; i < blocks; i++) {
            int bytes = length + (i < shorter ? 0 : 1);
            parts[i] = Arrays.copyOfRange(content, from, from += bytes);
            ends[i] = remainder(parts[i], divisor);
        }
        byte[] result = new byte[all];
        int at = 0;
        for (int i = 0; i <= length; i++)
            for (byte[] part : parts) if (i < part.length) result[at++] = part[i];
        for (int i = 0; i < checks; i++) for (byte[] end : ends) result[at++] = end[i];
        return result;
    }

    private static int multiply(int a, int b) {
        int result = 0;
        for (int i = 7; i >= 0; i--) {
            result = result << 1 ^ (result >> 7) * 0x11d;
            result ^= (b >> i & 1) * a;
        }
        return result;
    }

    private static int[] divisor(int degree) {
        int[] result = new int[degree];
        result[degree - 1] = 1;
        for (int i = 0, root = 1; i < degree; i++, root = multiply(root, 2))
            for (int j = 0; j < degree; j++) {
                result[j] = multiply(result[j], root);
                if (j + 1 < degree) result[j] ^= result[j + 1];
            }
        return result;
    }

    private static byte[] remainder(byte[] data, int[] divisor) {
        int[] rest = new int[divisor.length];
        for (byte each : data) {
            int factor = each & 0xff ^ rest[0];
            System.arraycopy(rest, 1, rest, 0, rest.length - 1);
            rest[rest.length - 1] = 0;
            for (int i = 0; i < rest.length; i++) rest[i] ^= multiply(divisor[i], factor);
        }
        byte[] result = new byte[rest.length];
        for (int i = 0; i < rest.length; i++) result[i] = (byte) rest[i];
        return result;
    }

    private void set(int x, int y, boolean value) {
        dark[y][x] = value;
        fixed[y][x] = true;
    }

    private void patterns() {
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        corner(3, 3);
        corner(size - 4, 3);
        corner(3, size - 4);
        int[] places = alignment();
        for (int x : places)
            for (int y : places) {
                boolean taken =
                        x == 6 && y == 6 || x == 6 && y == size - 7 || x == size - 7 && y == 6;
                if (!taken) align(x, y);
            }
        format(0);
        if (version >= 7) version();
    }

    private void corner(int x, int y) {
        for (int dx = -4; dx <= 4; dx++)
            for (int dy = -4; dy <= 4; dy++) {
                int distance = Math.max(Math.abs(dx), Math.abs(dy));
                boolean inside = x + dx >= 0 && x + dx < size && y + dy >= 0 && y + dy < size;
                if (inside) set(x + dx, y + dy, distance != 2 && distance != 4);
            }
    }

    private void align(int x, int y) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                set(x + dx, y + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
    }

    private int[] alignment() {
        if (version == 1) return new int[0];
        return version < 7
                ? new int[] {6, size - 7}
                : new int[] {6, (6 + size - 7) / 2, size - 7};
    }

    private void format(int mask) {
        int data = LEVEL_M << 3 | mask, rest = data;
        for (int i = 0; i < 10; i++) rest = rest << 1 ^ (rest >> 9) * 0x537;
        int bits = (data << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean bit = (bits >> i & 1) != 0;
            if (i < 6) set(8, i, bit);
            else if (i < 8) set(8, i + 1, bit);
            else if (i == 8) set(7, 8, bit);
            else set(14 - i, 8, bit);
            if (i < 8) set(size - 1 - i, 8, bit);
            else set(8, size - 15 + i, bit);
        }
        set(8, size - 8, true);
    }

    private void version() {
        int rest = version;
        for (int i = 0; i < 12; i++) rest = rest << 1 ^ (rest >> 11) * 0x1f25;
        int bits = version << 12 | rest;
        for (int i = 0; i < 18; i++) {
            boolean bit = (bits >> i & 1) != 0;
            int a = size - 11 + i % 3, b = i / 3;
            set(a, b, bit);
            set(b, a, bit);
        }
    }

    /** In columns of two from right to left, up and down in turn. */
    private void place(byte[] data) {
        int at = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int step = 0; step < size; step++)
                for (int side = 0; side < 2; side++) {
                    int x = right - side;
                    boolean up = (right + 1 & 2) == 0;
                    int y = up ? size - 1 - step : step;
                    if (fixed[y][x] || at >= data.length * 8) continue;
                    dark[y][x] = (data[at / 8] >> 7 - at % 8 & 1) != 0;
                    at++;
                }
        }
    }

    /** Doing it twice takes the mask away again. */
    private void mask(int mask) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                boolean change =
                        switch (mask) {
                            case 0 -> (x + y) % 2 == 0;
                            case 1 -> y % 2 == 0;
                            case 2 -> x % 3 == 0;
                            case 3 -> (x + y) % 3 == 0;
                            case 4 -> (x / 3 + y / 2) % 2 == 0;
                            case 5 -> x * y % 2 + x * y % 3 == 0;
                            case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
                            default -> ((x + y) % 2 + x * y % 3) % 2 == 0;
                        };
                if (change && !fixed[y][x]) dark[y][x] ^= true;
            }
    }

    /** How hard this would be to read. */
    private int penalty() {
        int result = 0, count = 0;
        for (int i = 0; i < size; i++) result += line(i, true) + line(i, false);
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                if (dark[y][x]) count++;
                if (x + 1 < size
                        && y + 1 < size
                        && dark[y][x] == dark[y][x + 1]
                        && dark[y][x] == dark[y + 1][x]
                        && dark[y][x] == dark[y + 1][x + 1]) result += 3;
            }
        int total = size * size;
        return result + Math.abs(count * 20 - total * 10) / total * 10;
    }

    private int line(int index, boolean row) {
        int result = 0, run = 0, recent = 0;
        boolean last = false;
        for (int i = 0; i < size; i++) {
            boolean now = row ? dark[index][i] : dark[i][index];
            run = i > 0 && now == last ? run + 1 : 1;
            last = now;
            if (run == 5) result += 3;
            else if (run > 5) result++;
            // Looks like the corners: 1011101 with four light ones beside it.
            recent = recent << 1 & 0x7ff | (now ? 1 : 0);
            if (i >= 10 && (recent == 0x5d0 || recent == 0x05d)) result += 40;
        }
        return result;
    }
}

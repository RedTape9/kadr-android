package dev.kadr;

import static org.junit.Assert.*;

import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.Decoder;

import org.junit.Test;

import java.util.*;

/** Reads the codes back with ZXing, which only the tests know. */
public class QrCodeTest {
    private static String read(QrCode code) throws Exception {
        BitMatrix picture = new BitMatrix(code.size);
        for (int x = 0; x < code.size; x++)
            for (int y = 0; y < code.size; y++) if (code.dark(x, y)) picture.set(x, y);
        return new Decoder().decode(picture, Map.of(DecodeHintType.CHARACTER_SET, "UTF-8")).getText();
    }

    @Test
    public void everyLengthCanBeRead() throws Exception {
        StringBuilder text = new StringBuilder("http://192.168.178.123:54321/");
        Set<Integer> sizes = new TreeSet<>();
        while (text.length() < 210) {
            QrCode code = QrCode.of(text.toString());
            assertEquals(text.toString(), read(code));
            sizes.add(code.size);
            text.append((char) ('a' + text.length() % 26));
        }
        assertEquals(8, sizes.size());
    }

    @Test
    public void shortAndForeignTextsWork() throws Exception {
        for (String text : List.of("", "A", "0123456789", "Größe – Привет"))
            assertEquals(text, read(QrCode.of(text)));
        assertEquals(21, QrCode.of("A").size);
    }

    @Test
    public void damageIsRepaired() throws Exception {
        String text = "http://192.168.0.2:40000/k7Qm";
        QrCode code = QrCode.of(text);
        BitMatrix picture = new BitMatrix(code.size);
        for (int x = 0; x < code.size; x++)
            for (int y = 0; y < code.size; y++)
                if (code.dark(x, y) ^ (x > 14 && x < 18 && y > 12 && y < 16)) picture.set(x, y);
        assertEquals(text, new Decoder().decode(picture).getText());
    }

    @Test(expected = IllegalArgumentException.class)
    public void whatDoesNotFitIsRefused() {
        char[] text = new char[214];
        Arrays.fill(text, 'x');
        QrCode.of(new String(text));
    }

    @Test
    public void outsideThereIsNothing() {
        assertFalse(QrCode.of("A").dark(-1, 0));
        assertFalse(QrCode.of("A").dark(0, 21));
    }
}

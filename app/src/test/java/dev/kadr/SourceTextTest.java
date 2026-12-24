package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

public class SourceTextTest {
    private static final Pattern TOKEN =
            Pattern.compile(
                    "//[^\\n]*|/\\*.*?\\*/|'(?:\\\\.|[^'\\\\])+'|\"(?:\\\\.|[^\"\\\\])*\"",
                    Pattern.DOTALL);
    private static final Pattern FOREIGN =
            Pattern.compile("[\\p{IsCyrillic}äöüÄÖÜßẞ]|\\\\u+04[0-9a-fA-F]{2}");

    static List<String> foreignLiterals(String source) {
        return TOKEN.matcher(source)
                .results()
                .map(MatchResult::group)
                .filter(token -> token.startsWith("\"") && FOREIGN.matcher(token).find())
                .collect(Collectors.toList());
    }

    @Test
    public void recognizesLanguageButAllowsSymbols() {
        assertEquals(
                List.of("\"Пауза\"", "\"Schließen\""),
                foreignLiterals(
                        "// \"Комментарий\"\na(\"Пауза\", '\"', \"Schließen\", \"× · … −\");"));
    }

    @Test
    public void javaCodeContainsNoTranslatedText() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Paths.get("src/main"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList())
                for (String text : foreignLiterals(new String(Files.readAllBytes(file), UTF_8)))
                    found.add(file.getFileName() + ": " + text);
        }
        assertEquals(List.of(), found);
    }
}

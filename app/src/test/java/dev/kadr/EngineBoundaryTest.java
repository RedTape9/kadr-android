package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import org.junit.Test;

import java.nio.file.*;
import java.util.List;
import java.util.stream.Stream;

public class EngineBoundaryTest {
    @Test
    public void onlyTheAdapterKnowsLibVlc() throws Exception {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList())
                if (new String(Files.readAllBytes(file), UTF_8).contains("org.videolan"))
                    assertTrue(
                            file.toString(),
                            List.of("VlcEngine.java", "VlcMedia.java")
                                    .contains(file.getFileName().toString()));
        }
    }
}

package dev.kadr;

import java.util.*;

/** What a chapter is, judging by its name. */
public enum ChapterKind {
    STORY,
    RECAP(
            "recap", "previously on", "previously", "rückblick", "was bisher geschah", "resumen",
            "précédemment", "riassunto", "poprzednio", "özet", "ранее", "раніше", "ملخص"),
    INTRO(
            "intro", "introduction", "opening", "opening credits", "opening titles", "op", "titles",
            "title sequence", "vorspann", "einleitung", "cabecera", "générique", "générique de début",
            "sigla", "sigla iniziale", "czołówka", "jenerik", "заставка", "вступление", "опенинг",
            "вступ", "шапка", "شارة البداية", "المقدمة"),
    CREDITS(
            "credits", "end credits", "closing credits", "closing", "ending", "ed", "outro",
            "end titles", "abspann", "créditos", "créditos finales", "générique de fin",
            "titoli di coda", "sigla finale", "napisy końcowe", "kapanış jeneriği", "титры",
            "конец", "эндинг", "титри", "شارة النهاية");

    private final Set<String> names;

    ChapterKind(String... names) {
        this.names = new HashSet<>(Arrays.asList(names));
    }

    public static ChapterKind of(String name) {
        String plain = name.toLowerCase(Locale.ROOT).replaceAll("[\\d\\p{Punct}]+", " ").trim();
        for (ChapterKind kind : values()) if (kind.names.contains(plain)) return kind;
        return STORY;
    }
}

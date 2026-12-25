package dev.kadr;

import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;

import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.BiFunction;

/** Changes the look of subtitles while they are seen. */
final class CaptionStyles extends PlayerMenu {
    static final int FONT = 77;
    private static final int LARGEST_FONT = 24 << 20;
    private final ExecutorService worker;
    private CaptionStyle before;

    CaptionStyles(PlayerActivity screen, ExecutorService worker) {
        super(screen);
        this.worker = worker;
    }

    void show() {
        before = CaptionStyle.of(settings());
        screen.subtitles.restyle();
        screen.subtitles.sample(text(R.string.captions_sample));
        screen.panel.show(text(R.string.captions_style), this::fill);
    }

    /** Text inside the video only takes over a new look when it is opened again. */
    void closed() {
        if (before == null) return;
        boolean changed = !before.equals(CaptionStyle.of(settings()));
        before = null;
        if (!screen.subtitles.moving()) screen.subtitles.sample("");
        if (changed && screen.ready() && service().captions.needsReload()) reload();
    }

    /** Keeps the position. */
    private void reload() {
        if (!session().ended()) session().select(session().current());
    }

    static String percent(Context context, int value) {
        return Texts.percent(context, value / 100f);
    }

    static String encoding(Context context, String name) {
        if (name.isEmpty()) return context.getString(R.string.captions_encoding_auto);
        Locale shown = context.getResources().getConfiguration().getLocales().get(0);
        String language =
                switch (name) {
                    case "windows-1250" -> "pl";
                    case "windows-1251", "KOI8-R", "IBM866" -> "ru";
                    case "KOI8-U" -> "uk";
                    case "windows-1253" -> "el";
                    case "windows-1254" -> "tr";
                    case "windows-1255" -> "he";
                    case "windows-1256" -> "ar";
                    case "windows-1257" -> "lt";
                    case "GB18030", "Big5" -> "zh";
                    case "Shift_JIS" -> "ja";
                    case "EUC-KR" -> "ko";
                    default -> "";
                };
        return language.isEmpty()
                ? name
                : name + " (" + new Locale(language).getDisplayLanguage(shown) + ")";
    }

    static String color(Context context, int color) {
        int[] names = {
            R.string.color_white, R.string.color_yellow, R.string.color_cream,
            R.string.color_orange, R.string.color_red, R.string.color_pink,
            R.string.color_violet, R.string.color_blue, R.string.color_turquoise,
            R.string.color_green, R.string.color_light_grey, R.string.color_grey,
            R.string.color_black
        };
        return context.getString(names[CaptionStyle.COLORS.indexOf(color)]);
    }

    private String fontName(String font) {
        return switch (font) {
            case "" -> text(R.string.captions_font_default);
            case "serif" -> text(R.string.captions_font_serif);
            case "monospace" -> text(R.string.captions_font_mono);
            case "sans-serif-condensed" -> text(R.string.captions_font_narrow);
            case "casual" -> text(R.string.captions_font_casual);
            default -> text(R.string.captions_font_own);
        };
    }

    private void fill(PlayerPanel panel) {
        panel.action(text(R.string.captions_font), fontName(settings().get(CaptionStyle.FONT)), this::fonts);
        slider(panel, R.string.captions_size, CaptionStyle.SIZE, CaptionStyles::percent);
        color(panel, R.string.captions_color, CaptionStyle.COLOR);
        slider(panel, R.string.captions_opacity, CaptionStyle.OPACITY, CaptionStyles::percent);
        panel.toggle(
                text(R.string.captions_bold),
                null,
                settings().get(CaptionStyle.BOLD),
                on -> set(CaptionStyle.BOLD, on));
        slider(panel, R.string.captions_outline, CaptionStyle.OUTLINE, CaptionStyles::percent);
        color(panel, R.string.captions_outline_color, CaptionStyle.OUTLINE_COLOR);
        slider(panel, R.string.captions_shadow, CaptionStyle.SHADOW, CaptionStyles::percent);
        slider(
                panel,
                R.string.captions_background,
                CaptionStyle.BACKGROUND,
                CaptionStyles::percent);
        color(panel, R.string.captions_background_color, CaptionStyle.BACKGROUND_COLOR);
        slider(panel, R.string.captions_height, CaptionStyle.HEIGHT, CaptionStyles::height);
        panel.action(text(R.string.captions_drag), "", this::drag);
        panel.toggle(
                text(R.string.captions_original),
                text(R.string.captions_original_summary),
                settings().get(CaptionPreferences.ORIGINAL),
                on -> set(CaptionPreferences.ORIGINAL, on));
        panel.action(
                text(R.string.captions_encoding),
                encoding(screen, settings().get(CaptionPreferences.ENCODING)),
                this::encodings);
        panel.action(
                text(R.string.reset),
                "",
                () -> {
                    for (Setting<?> setting : CaptionStyle.SETTINGS) settings().reset(setting);
                    screen.subtitles.restyle();
                    panel.refresh();
                });
        panel.note(text(R.string.captions_style_hint));
    }

    private static String height(Context context, int value) {
        return value == CaptionStyle.AUTO
                ? context.getString(R.string.captions_height_auto)
                : percent(context, value);
    }

    private <T> void set(Setting<T> setting, T value) {
        settings().set(setting, value);
        screen.subtitles.restyle();
    }

    private void slider(
            PlayerPanel panel,
            int name,
            Setting.Range setting,
            BiFunction<Context, Integer, String> label) {
        panel.slider(
                        text(name),
                        setting.min,
                        setting.max,
                        setting.step,
                        settings().get(setting),
                        value -> label.apply(screen, value),
                        value -> set(setting, value))
                .setKeyProgressIncrement(1);
    }

    private void color(PlayerPanel panel, int name, Setting.Choice<Integer> setting) {
        panel.action(
                text(name),
                color(screen, settings().get(setting)),
                () ->
                        choose(
                                text(name),
                                setting.options().stream()
                                        .map(value -> color(screen, value))
                                        .toArray(String[]::new),
                                index -> {
                                    set(setting, setting.options().get(index));
                                    screen.panel.refresh();
                                }));
    }

    private void encodings() {
        List<String> names = CaptionPreferences.ENCODING.options();
        choose(
                text(R.string.captions_encoding),
                names.stream().map(name -> encoding(screen, name)).toArray(String[]::new),
                index -> {
                    settings().set(CaptionPreferences.ENCODING, names.get(index));
                    service().captions.restyle(true);
                    screen.panel.refresh();
                });
    }

    private void drag() {
        screen.subtitles.startMoving(height -> set(CaptionStyle.HEIGHT, height));
        screen.panel.close();
        screen.message(text(R.string.captions_drag_hint));
    }

    private void fonts() {
        List<Row> rows = new ArrayList<>();
        for (String font : CaptionStyle.FONTS)
            rows.add(
                    new Row(
                            fontName(font),
                            () -> {
                                set(CaptionStyle.FONT, font);
                                screen.panel.refresh();
                            }));
        rows.add(
                row(
                        R.string.captions_font_open,
                        () ->
                                screen.startActivityForResult(
                                        new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                                .addCategory(Intent.CATEGORY_OPENABLE)
                                                .setType("*/*"),
                                        FONT)));
        choose(text(R.string.captions_font), rows);
    }

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "fonts");
    }

    /** Null if there is no such font any more. */
    static Typeface own(Context context, String font) {
        String name = font.substring(CaptionStyle.OWN_FONT.length());
        if (!name.matches("[\\w-]{1,60}")) return null;
        return load(new File(folder(context), name));
    }

    private static Typeface load(File file) {
        try {
            return file.isFile() ? new Typeface.Builder(file).build() : null;
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    /** Copies a font, because the file it came from may disappear. */
    void font(Uri uri) {
        if (uri == null) return;
        worker.execute(
                () -> {
                    String name = null;
                    try (InputStream in = screen.getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException();
                        byte[] data = RemoteText.bytes(in, LARGEST_FONT);
                        File folder = folder(screen);
                        folder.mkdirs();
                        File file = new File(folder, UUID.randomUUID().toString());
                        try (OutputStream out = new FileOutputStream(file)) {
                            out.write(data);
                        }
                        if (load(file) == null) file.delete();
                        else {
                            name = file.getName();
                            File[] others = folder.listFiles();
                            if (others != null)
                                for (File old : others) if (!old.equals(file)) old.delete();
                        }
                    } catch (IOException | RuntimeException unreadable) {
                        /* Reported below. */
                    }
                    String font = name;
                    screen.runOnUiThread(
                            () -> {
                                if (screen.isDestroyed()) return;
                                if (font == null) screen.toast(R.string.captions_font_unusable);
                                else set(CaptionStyle.FONT, CaptionStyle.OWN_FONT + font);
                                screen.panel.refresh();
                            });
                });
    }
}

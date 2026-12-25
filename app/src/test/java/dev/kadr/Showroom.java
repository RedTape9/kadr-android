package dev.kadr;

import static org.robolectric.Shadows.shadowOf;

import android.graphics.*;
import android.os.Looper;

import dev.kadr.iptv.Http;

import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Fills the app with invented films, series and channels and with pictures drawn for them. */
final class Showroom implements AutoCloseable {
    private static final String[] FILMS = {
        "Das Haus am Kanal", "Nachtzug nach Osten", "Salz und Wind", "Papierboote",
        "Unter Tage", "Halbinsel", "Der Uhrmacher von Lindau", "Föhnwetter"
    };
    private static final String[] SERIES = {"Hafenviertel", "Die Kartografin", "Winterlinie"};
    private static final String[] CHANNELS = {
        "Kanal Nord", "Stadtwelle", "Kulturfenster", "Wissen am Abend", "Sportforum",
        "Musikzimmer", "Landblick", "Kinderinsel", "Bergfunk", "Küstenradio TV"
    };
    private static final String[] CATALOGUE = {
        "Lichtung", "Drei Tage Regen", "Der Kartenleser", "Blaue Stunde",
        "Zwischen den Deichen", "Nebelhorn"
    };
    private static final String[] SHOWS = {
        "Morgen im Hafen", "Gespräch am Mittag", "Archiv: Alte Bahnhöfe", "Das Wattenmeer",
        "Zweite Halbzeit", "Kammerkonzert", "Höfe im Allgäu", "Mina und der Mond",
        "Hüttenabend", "Leuchttürme"
    };
    private static final int[][] TINTS = {
        {0xff16323a, 0xff2f6069, 0xffd9b77e}, {0xff231d33, 0xff4b3f66, 0xffd98f6b},
        {0xff1d3430, 0xff4a7567, 0xffe6d3a3}, {0xff2a2622, 0xff6d5a46, 0xffe0c39a},
        {0xff182433, 0xff3a5a7a, 0xffc9d6df}, {0xff312022, 0xff7a4a48, 0xffe6b89c}
    };
    private final Kadr app;
    private final IptvFixture fixture;

    Showroom(Kadr app) throws Exception {
        this.app = app;
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.plan();
        // What is not drawn below must not be asked for on the web.
        app.logos = new Logos(app, new Http(100, 100), Runnable::run);
        app.covers =
                new Logos(app, new Http(100, 100), Runnable::run, "covers", 200, () -> false);
        quiet(app);
        // The files do not exist, which nobody needs to find out.
        app.sync = new FolderSync(app, task -> {}, task -> {});
        library();
        television();
        settle();
    }

    /** Nothing looks around in the network. */
    static void quiet(Kadr app) {
        app.finders =
                (context, changed) ->
                        new ServerFinder(context, changed) {
                            @Override
                            void start() {}
                        };
    }

    static boolean invented(String text) {
        for (String[] names : new String[][] {FILMS, SERIES, CHANNELS, SHOWS, CATALOGUE})
            for (String name : names) if (text.contains(name)) return true;
        return false;
    }

    static void settle() {
        for (int i = 0; i < 8; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120));
            java.util.concurrent.locks.LockSupport.parkNanos(6_000_000);
        }
    }

    private void library() throws Exception {
        FileCache frames = new FileCache(new File(app.getNoBackupFilesDir(), "thumbnails"), 64L << 20);
        for (int i = 0; i < FILMS.length; i++) {
            String uri = "content://films/" + i;
            app.library.add(uri, FILMS[i] + " (" + (2009 + i * 2) + ").mkv");
            app.library.progress(uri, i % 3 == 0 ? 1_860_000 + i * 400_000 : 0, 6_300_000 + i * 240_000);
            frames.write(uri, bytes(picture(480, 270, i, "")));
            work(uri, FILMS[i], MediaWork.Kind.MOVIE, i);
        }
        for (int i = 0; i < SERIES.length; i++)
            for (int episode = 1; episode <= 4; episode++) {
                String uri = "content://series/" + i + "/" + episode;
                app.library.add(uri, SERIES[i] + " S01E0" + episode + ".mkv");
                app.library.progress(uri, i == 0 && episode == 2 ? 1_320_000 : 0, 2_880_000);
                frames.write(uri, bytes(picture(480, 270, 10 + i * 4 + episode, "")));
                if (episode == 4) work(uri, SERIES[i], MediaWork.Kind.SERIES, 10 + i);
            }
        app.library.star("content://films/2");
        Map<String, Boolean> here = new HashMap<>();
        for (Video video : app.library.list("", false)) here.put(video.uri(), false);
        app.files.checked(here);
    }

    private void work(String uri, String name, MediaWork.Kind kind, int index) throws Exception {
        String poster = "https://art.example/" + index + ".jpg";
        file("posters", poster, picture(400, 600, index, name));
        Titles titles = app.metadata.titles();
        Titles.Title title =
                titles.find(titles.key(app.library.get(uri)), app.library.list("", false));
        app.metadata.choose(
                title,
                new MediaWork(
                        new MediaWork.Ref(MediaWork.Origin.FILE, kind, "" + index),
                        name,
                        "",
                        2009 + index,
                        "Eine Restauratorin kehrt in ihre Heimatstadt zurück und findet im Nachlass"
                                + " ihres Vaters eine Karte, die es nicht geben dürfte. Wer sie"
                                + " gezeichnet hat, weiß nur ein alter Fährmann.",
                        6.8 + index % 5 * .4,
                        List.of("Drama", index % 2 == 0 ? "Krimi" : "Familie"),
                        List.of("Ida Vollmer", "Jonas Reiff", "Mara Tillich"),
                        poster,
                        "",
                        0,
                        ""),
                -1,
                -1);
    }

    private void television() throws Exception {
        StringBuilder list = new StringBuilder("#EXTM3U\n");
        for (int i = 0; i < CHANNELS.length; i++) {
            String logo = "https://art.example/logo" + i + ".png";
            file("logos", logo, logo(i));
            list.append("#EXTINF:-1 tvg-id=\"c").append(i).append("\" tvg-chno=\"").append(i + 1)
                    .append("\" tvg-logo=\"").append(logo)
                    .append("\" group-title=\"").append(i % 3 == 0 ? "Regional" : i % 3 == 1 ? "Kultur" : "Unterhaltung")
                    .append("\",").append(CHANNELS[i]).append("\nhttp://tv.example/").append(i).append('\n');
        }
        for (int i = 0; i < CATALOGUE.length; i++) {
            String cover = "https://art.example/vod" + i + ".jpg";
            file("covers", cover, picture(400, 600, 30 + i, CATALOGUE[i]));
            list.append("#EXTINF:-1 tvg-logo=\"").append(cover).append("\" group-title=\"")
                    .append(i % 2 == 0 ? "Spielfilme" : "Dokumentationen").append("\",").append(CATALOGUE[i])
                    .append("\nhttp://tv.example/movie/").append(i).append(".mp4\n");
        }
        fixture.add(IptvDraft.text("Heimnetz-TV", list.toString()));
        long now = System.currentTimeMillis(), half = 1_800_000;
        StringBuilder guide = new StringBuilder("<tv>");
        for (int i = 0; i < CHANNELS.length; i++)
            for (int slot = -1; slot < 4; slot++) {
                long start = now - half / 2 - i * 60_000L + slot * half;
                guide.append("<programme channel=\"c").append(i).append("\" start=\"").append(time(start))
                        .append("\" stop=\"").append(time(start + half)).append("\"><title>")
                        .append(SHOWS[(i + slot + 1) % SHOWS.length]).append("</title></programme>");
            }
        fixture.page("/g", guide.append("</tv>").toString());
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
    }

    private static String time(long at) {
        return DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                .withZone(ZoneOffset.UTC)
                .format(Instant.ofEpochMilli(at));
    }

    /** Where {@link Logos} keeps what it has loaded. */
    private void file(String folder, String address, Bitmap picture) throws Exception {
        File parent = new File(app.getCacheDir(), folder);
        parent.mkdirs();
        byte[] hash =
                MessageDigest.getInstance("SHA-256")
                        .digest(address.getBytes(StandardCharsets.UTF_8));
        try (FileOutputStream out =
                new FileOutputStream(new File(parent, new BigInteger(1, hash).toString(16)))) {
            out.write(bytes(picture));
        }
    }

    private static byte[] bytes(Bitmap picture) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        picture.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    /**
     * A quiet landscape: sky, a low sun and hills or houses.
     *
     * @param title written on it, or empty
     */
    static Bitmap picture(int width, int height, int seed, String title) {
        Bitmap picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(picture);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] tint = TINTS[Math.floorMod(seed, TINTS.length)];
        Random random = new Random(seed * 31L + 7);
        paint.setShader(
                new LinearGradient(
                        0, 0, 0, height * .75f, tint[0], tint[2], Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);
        paint.setShader(null);
        paint.setColor(0x66ffffff);
        float sun = Math.min(width, height) * (.08f + random.nextFloat() * .08f);
        canvas.drawCircle(
                width * (.25f + random.nextFloat() * .5f), height * .5f, sun, paint);
        for (int layer = 0; layer < 4; layer++) {
            paint.setColor(Palette.mix(tint[0], tint[1], .2f + layer * .26f));
            float base = height * (.56f + layer * .11f);
            if (seed % 3 == 1 && layer == 1) houses(canvas, paint, random, base);
            else hills(canvas, paint, random, base);
        }
        if (title.isEmpty()) return picture;
        paint.setColor(0xfff4f1ea);
        paint.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        paint.setTextSize(width / 9f);
        float line = height * .1f;
        StringBuilder text = new StringBuilder();
        for (String word : title.split(" ")) {
            if (paint.measureText(text + word) > width * .82f) {
                canvas.drawText(text.toString().trim(), width * .08f, line += width / 8f, paint);
                text.setLength(0);
            }
            text.append(word).append(' ');
        }
        canvas.drawText(text.toString().trim(), width * .08f, line + width / 8f, paint);
        return picture;
    }

    private static void hills(Canvas canvas, Paint paint, Random random, float base) {
        float width = canvas.getWidth(), swing = canvas.getHeight() * .07f;
        float phase = random.nextFloat() * 6, pace = 2 + random.nextFloat() * 3;
        Path path = new Path();
        path.moveTo(0, canvas.getHeight());
        for (int x = 0; x <= width; x += 4)
            path.lineTo(
                    x,
                    base
                            + (float) Math.sin(phase + x / width * pace) * swing
                            + (float) Math.sin(phase * 2 + x / width * pace * 3.7) * swing * .3f);
        path.lineTo(width, canvas.getHeight());
        path.close();
        canvas.drawPath(path, paint);
    }

    private static void houses(Canvas canvas, Paint paint, Random random, float base) {
        int width = canvas.getWidth(), color = paint.getColor();
        for (float x = 0; x < width; ) {
            float wide = width * (.07f + random.nextFloat() * .09f);
            float top = base - canvas.getHeight() * random.nextFloat() * .2f;
            paint.setColor(color);
            canvas.drawRect(x, top, x + wide, canvas.getHeight(), paint);
            paint.setColor(0x88f1d9a0);
            float pane = wide / 7;
            for (float y = top + pane; y < base + pane * 3; y += pane * 2)
                for (int i = 1; i < 6; i += 2)
                    if (random.nextInt(3) == 0)
                        canvas.drawRect(x + i * pane, y, x + (i + 1) * pane, y + pane, paint);
            x += wide;
        }
        paint.setColor(color);
    }

    private static Bitmap logo(int index) {
        Bitmap picture = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(picture);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(TINTS[index % TINTS.length][1]);
        canvas.drawRoundRect(10, 25, 230, 135, 26, 26, paint);
        paint.setColor(0xfff4f1ea);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(64);
        paint.setTextAlign(Paint.Align.CENTER);
        String[] words = CHANNELS[index].split(" ");
        String sign = words[0].substring(0, 1) + (words.length > 1 ? words[1].charAt(0) : words[0].charAt(1));
        canvas.drawText(sign, 120, 102, paint);
        return picture;
    }

    public void close() {
        fixture.close();
    }
}

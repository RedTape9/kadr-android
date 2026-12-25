package dev.kadr;

import android.content.Context;
import android.net.Uri;
import android.os.*;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Finds subtitles on the web and brings them here. Used on the main thread, works in the background. */
final class SubtitleSearch {
    /** What happened to a request; one of the two parts is null. */
    interface Result<T> {
        void done(T found, ServiceException.Reason failure);
    }

    private interface Work<T> {
        T run() throws IOException;
    }

    private static final int UNKNOWN = -1;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Kadr app;
    private final Executor worker;
    // Only used by the worker.
    private OpenSubtitles.Login login;
    private volatile int remaining = UNKNOWN, daily;
    private volatile String reset = "";

    /**
     * @param worker runs one task at a time
     */
    SubtitleSearch(Kadr app, Executor worker) {
        this.app = app;
        this.worker = worker;
    }

    boolean ready() {
        return app.keys.has(ServiceKeys.SUBTITLES);
    }

    boolean hasAccount() {
        return app.keys.has(ServiceKeys.SUBTITLES_USER);
    }

    /** How many downloads are left today, as far as is known. */
    String limit(Context context) {
        if (remaining == UNKNOWN) return context.getString(R.string.opensubtitles_limit_unknown);
        String left =
                daily > 0
                        ? context.getString(R.string.opensubtitles_left_of, remaining, daily)
                        : context.getString(R.string.opensubtitles_left, remaining);
        return remaining > 0 || reset.isEmpty() ? left : left + "  ·  " + reset;
    }

    boolean limitKnown() {
        return remaining != UNKNOWN;
    }

    static String account(String user, String password) {
        Map<String, Object> account = new LinkedHashMap<>();
        account.put("user", user);
        account.put("password", password);
        return Json.write(account);
    }

    /** After another account was entered. */
    void forgetLogin() {
        worker.execute(
                () -> {
                    login = null;
                    remaining = UNKNOWN;
                    daily = 0;
                });
    }

    private <T> void run(Work<T> work, Result<T> result) {
        worker.execute(
                () -> {
                    T found = null;
                    ServiceException.Reason failure = null;
                    try {
                        found = work.run();
                    } catch (ServiceException known) {
                        failure = known.reason;
                    } catch (IOException | RuntimeException offline) {
                        failure = ServiceException.Reason.SERVER;
                    }
                    T value = found;
                    ServiceException.Reason reason = failure;
                    main.post(() -> result.done(value, reason));
                });
    }

    private OpenSubtitles service() {
        return new OpenSubtitles(app.web, app.keys.get(ServiceKeys.SUBTITLES));
    }

    /**
     * @param file address of the video, whose content is told by a few numbers; empty for none
     */
    void search(
            String file, OpenSubtitles.Query query, Result<List<OpenSubtitles.Found>> result) {
        run(
                () -> {
                    OpenSubtitles.Query full =
                            new OpenSubtitles.Query(
                                    hash(file),
                                    query.title(),
                                    query.year(),
                                    query.tmdb(),
                                    query.season(),
                                    query.episode(),
                                    query.languages());
                    return service().search(full);
                },
                result);
    }

    /** Empty where only parts of the file can be reached. */
    private String hash(String address) {
        if (!address.startsWith("content://")) return "";
        try (ParcelFileDescriptor file =
                        app.getContentResolver().openFileDescriptor(Uri.parse(address), "r");
                FileInputStream in = new FileInputStream(file.getFileDescriptor())) {
            FileChannel channel = in.getChannel();
            return FileHash.of(
                    channel.size(),
                    (position, to) -> {
                        ByteBuffer buffer = ByteBuffer.wrap(to);
                        while (buffer.hasRemaining())
                            if (channel.read(buffer, position + buffer.position()) < 0)
                                throw new EOFException();
                    });
        } catch (IOException | RuntimeException unreachable) {
            return "";
        }
    }

    private interface Signed<T> {
        T run(OpenSubtitles service, OpenSubtitles.Login login) throws IOException;
    }

    /** Signs in when necessary; a login only lasts for a day. */
    private <T> T signed(Signed<T> work) throws IOException {
        boolean fresh = login == null;
        if (fresh) signIn();
        try {
            return work.run(service(), login);
        } catch (ServiceException refused) {
            if (fresh || refused.reason != ServiceException.Reason.LOGIN) throw refused;
            signIn();
            return work.run(service(), login);
        }
    }

    private void signIn() throws IOException {
        String saved = app.keys.get(ServiceKeys.SUBTITLES_USER);
        if (saved.isEmpty()) throw new ServiceException(ServiceException.Reason.LOGIN);
        Map<?, ?> account = Json.map(Json.read(saved));
        login = null;
        login =
                service()
                        .login(
                                Json.string(account.get("user")),
                                Json.string(account.get("password")));
        daily = login.daily();
    }

    void refreshLimit(Consumer<ServiceException.Reason> done) {
        run(
                () -> remaining = signed(OpenSubtitles::remaining),
                (found, failure) -> done.accept(failure));
    }

    /**
     * Fetches a file, which counts against the limit.
     *
     * @param keep whether it stays with the video
     */
    void download(OpenSubtitles.Found found, boolean keep, Result<CaptionDeck.Source> result) {
        run(
                () -> {
                    OpenSubtitles.Download download;
                    try {
                        download = signed((service, login) -> service.download(login, found.file()));
                    } catch (ServiceException refused) {
                        if (refused.reason == ServiceException.Reason.LIMIT) remaining = 0;
                        throw refused;
                    }
                    if (download.remaining() >= 0) remaining = download.remaining();
                    reset = download.reset();
                    WebService.Reply file =
                            app.web.send(
                                    new WebService.Request(
                                            "GET", download.address(), Map.of("Accept", "*/*"), null));
                    if (!file.ok() || Captions.parse(file.body()).cues().isEmpty())
                        throw new ServiceException(ServiceException.Reason.SERVER);
                    byte[] data = file.body().getBytes(StandardCharsets.UTF_8);
                    String name = found.name() + (found.forced() ? ".forced" : "") + ".srt";
                    return keep
                            ? CaptionFiles.keep(app, name, found.language(), data)
                            : CaptionFiles.borrow(app, name, found.language(), data);
                },
                result);
    }
}

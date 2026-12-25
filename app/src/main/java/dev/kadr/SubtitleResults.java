package dev.kadr;

import android.app.AlertDialog;
import android.content.Intent;
import android.widget.EditText;

import java.util.*;

/** Leads from the wish for subtitles to a downloaded file. */
final class SubtitleResults extends PlayerMenu {
    private static final double GOOD = .5;
    private final CaptionMenu menu;
    private final SubtitleSearch search;
    private String video, file, title;
    private int year, season, episode;
    private long tmdb;
    private List<String> languages;

    SubtitleResults(PlayerActivity screen, CaptionMenu menu) {
        super(screen);
        this.menu = menu;
        search = screen.app().subtitles;
    }

    void start() {
        if (!search.ready()) {
            explain(R.string.opensubtitles_key, R.string.opensubtitles_setup);
            return;
        }
        describe();
        if (settings().get(OnlinePreferences.SUBTITLES)) search();
        else
            confirm(
                    text(R.string.subtitles_online),
                    text(R.string.opensubtitles_sends),
                    () -> {
                        settings().set(OnlinePreferences.SUBTITLES, true);
                        search();
                    },
                    () -> {});
    }

    private void explain(int title, int message) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.settings,
                        (dialog, button) ->
                                screen.startActivity(new Intent(screen, SettingsActivity.class)))
                .show();
    }

    /** What is known about the running video. */
    private void describe() {
        video = service().captions.video();
        Video entry = service().current();
        boolean tv = service().live.active();
        file = tv || entry == null ? "" : entry.uri();
        MediaName name =
                tv
                        ? name(service().live.request())
                        : entry == null ? MediaName.parse("") : screen.app().metadata.name(entry);
        MediaWork work = screen.app()
                        .metadata
                        .work(tv ? Supplement.id(service().live.request().entry()) : video);
        Titles.Part part = null;
        if (work != null && entry != null && !tv)
            for (Titles.Title each : screen.app().metadata.titles().group(List.of(entry)))
                part = each.parts().get(0);
        title = work != null ? work.title() : name.title();
        year = work != null && work.year() > 0 ? work.year() : name.year();
        tmdb = work == null ? 0 : work.tmdb();
        boolean series = part != null ? part.episode() != null : name.kind() == MediaName.Kind.SERIES;
        season = !series ? 0 : part != null ? part.season() : name.season();
        episode = !series ? 0 : part != null ? part.number() : name.episode();
        languages = TrackRule.languages(settings().get(CaptionPreferences.LANGUAGES));
        if (languages.isEmpty())
            languages =
                    List.of(
                            screen.getResources()
                                    .getConfiguration()
                                    .getLocales()
                                    .get(0)
                                    .getLanguage());
    }

    private static MediaName name(LiveRequest request) {
        if (request.episode() == null) return MediaName.parse(request.title());
        MediaName series = MediaName.parse(request.entry().name());
        return new MediaName(
                MediaName.Kind.SERIES,
                series.title(),
                series.year(),
                request.episode().season(),
                request.episode().number(),
                request.episode().number(),
                "");
    }

    private void search() {
        screen.message(text(R.string.subtitles_searching));
        search.search(
                file,
                new OpenSubtitles.Query("", title, year, tmdb, season, episode, languages),
                (found, failure) -> {
                    if (gone()) return;
                    if (failure != null) screen.toast(TitleTexts.problem(screen, failure));
                    else show(found);
                });
    }

    /** Whether something else is running by now. */
    private boolean gone() {
        return screen.isDestroyed()
                || !screen.ready()
                || !video.equals(service().captions.video());
    }

    private void show(List<OpenSubtitles.Found> found) {
        List<Row> rows = new ArrayList<>();
        StringJoiner names = new StringJoiner(", ");
        for (String language : languages) names.add(CaptionSettings.name(screen, language));
        rows.add(new Row(labeled(R.string.title_name, title), this::rename));
        rows.add(new Row(labeled(R.string.language, names.toString()), this::pickLanguages));
        for (OpenSubtitles.Found each : found) rows.add(new Row(label(each), () -> load(each)));
        String heading = text(found.isEmpty() ? R.string.online_nothing : R.string.subtitles_online);
        if (search.limitKnown()) heading += "\n" + search.limit(screen);
        choose(heading, rows);
    }

    private String label(OpenSubtitles.Found found) {
        StringJoiner facts = new StringJoiner("  ·  ");
        facts.add(CaptionSettings.name(screen, found.language()));
        if (found.exact()) facts.add(text(R.string.subtitles_exact));
        if (found.rating() > 0)
            facts.add("★ " + Texts.number(screen, Math.round(found.rating() * 10) / 10.0));
        if (found.downloads() > 0) facts.add("↓ " + Texts.number(screen, found.downloads()));
        if (found.forced()) facts.add(text(R.string.subtitles_forced));
        if (found.hearing()) facts.add(text(R.string.subtitles_hearing));
        if (found.machine()) facts.add(text(R.string.subtitles_machine));
        if (otherRate(found))
            facts.add(text(R.string.subtitles_frames, Texts.number(screen, found.frames())));
        return found.name() + "\n" + facts;
    }

    private boolean otherRate(OpenSubtitles.Found found) {
        for (Track track : engine().tracks(Track.Kind.VIDEO))
            if (track.frameRate() > 0 && found.frames() > 0)
                return Math.abs(track.frameRate() - found.frames()) > GOOD;
        return false;
    }

    private void rename() {
        Form form = new Form(screen, text(R.string.subtitles_online));
        EditText field = form.field(R.string.title_name, title, Form.NAME);
        form.show(
                R.string.search,
                () -> {
                    if (Form.text(field).isEmpty())
                        return form.invalid(field, R.string.title_name_missing);
                    title = Form.text(field);
                    // What was recognized does not count any more.
                    tmdb = 0;
                    year = 0;
                    search();
                    return true;
                });
    }

    private void pickLanguages() {
        CaptionSettings.pick(
                screen,
                R.string.language,
                languages,
                chosen -> {
                    if (gone() || chosen.isEmpty()) return;
                    languages = chosen;
                    search();
                });
    }

    private void load(OpenSubtitles.Found found) {
        if (!search.hasAccount()) {
            explain(R.string.opensubtitles_account, R.string.opensubtitles_account_needed);
            return;
        }
        screen.message(text(R.string.subtitles_loading));
        String target = video;
        search.download(
                found,
                service().captions.remembers(),
                (source, failure) -> {
                    if (failure != null) {
                        if (!screen.isDestroyed())
                            screen.toast(TitleTexts.problem(screen, failure));
                        return;
                    }
                    if (gone()) screen.app().captions.add(target, source, source.kept());
                    else {
                        menu.added(target, source);
                        if (search.limitKnown()) screen.message(search.limit(screen));
                    }
                });
    }
}

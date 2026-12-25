package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import java.util.*;

/** A film or series of a TV source: what it is about, and where to go on watching. */
public final class TitleActivity extends Screen {
    private static final String SOURCE = "source", KIND = "kind", KEY = "key";
    private final EpisodeList episodes = new EpisodeList(this);
    private Iptv iptv;
    private Task loading;
    private ListView list;
    private LinearLayout content;
    private StateView status;
    private final Runnable supplemented = this::supplemented;
    private Title title;
    private Supplement supplement;
    private Map<String, IptvProgress.State> progress = Map.of();
    private boolean wanted, asking;

    /** The key stays the same after an update and contains no address. */
    static Intent intent(Context context, IptvEntry entry) {
        return new Intent(context, TitleActivity.class)
                .putExtra(SOURCE, entry.source())
                .putExtra(KIND, entry.kind().name())
                .putExtra(KEY, entry.key());
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        iptv = app().iptv;
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        header.setGravity(Gravity.START);
        pad(header, 6, 4);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        root.addView(header, MATCH_PARENT, dp(56));
        content = box(true);
        content.setGravity(Gravity.TOP);
        pad(content, 18, 0);
        list = new ListView(this);
        list.setDivider(null);
        list.setItemsCanFocus(true);
        list.addHeaderView(content, null, false);
        list.setAdapter(episodes);
        list.setOnItemClickListener(
                (parent, row, index, id) -> {
                    Episode episode = episodes.at(index - list.getHeaderViewsCount());
                    if (episode != null) play(episode, false);
                });
        list.setOnItemLongClickListener(
                (parent, row, index, id) -> {
                    Episode episode = episodes.at(index - list.getHeaderViewsCount());
                    if (episode != null) menu(episode);
                    return episode != null;
                });
        FrameLayout body = new FrameLayout(this);
        body.addView(list, MATCH_PARENT, MATCH_PARENT);
        status = new StateView(this);
        body.addView(status, MATCH_PARENT, MATCH_PARENT);
        flex(root, body);
        setContentView(root);
        app().metadata.listen(supplemented);
        find();
    }

    private void find() {
        status.loading();
        IptvKind kind = IptvKind.valueOf(getIntent().getStringExtra(KIND));
        long source = getIntent().getLongExtra(SOURCE, 0);
        String key = getIntent().getStringExtra(KEY);
        iptv.read(
                catalog -> catalog.find(kind, source, key),
                null,
                entry -> {
                    if (isDestroyed()) return;
                    if (entry == null) 
                        status.failed(
                                R.string.state_gone,
                                getString(R.string.iptv_gone),
                                R.string.iptv_sources,
                                () ->
                                        startActivity(
                                                new Intent(this, SourcesActivity.class)));
                    else load(entry);
                });
    }

    private void load(IptvEntry entry) {
        loading =
                iptv.title(
                        entry,
                        new IptvListener<>() {
                            public void done(Title found) {
                                title = found;
                                supplement = new Supplement(app().metadata, found);
                                supplement.renew();
                                refresh();
                            }

                            public void failed(IptvException failure) {
                                if (!isDestroyed())
                                    status.failed(
                                            R.string.state_failed,
                                            IptvTexts.failure(TitleActivity.this, failure),
                                            R.string.retry,
                                            () -> find());
                            }
                        });
    }

    protected void onStart() {
        super.onStart();
        refresh();
    }

    protected void onDestroy() {
        if (loading != null) loading.cancel();
        app().metadata.unlisten(supplemented);
        super.onDestroy();
    }

    /** The catalogue has answered, for this title or another one. */
    private void supplemented() {
        if (supplement == null || isDestroyed()) return;
        Metadata metadata = app().metadata;
        boolean answered = metadata.asked(Supplement.id(title.entry()));
        if (asking && !answered && !metadata.busy()) {
            ServiceException.Reason problem = metadata.problem();
            toast(
                    TitleTexts.problem(
                            this, problem == null ? ServiceException.Reason.SERVER : problem));
        }
        asking &= !answered && metadata.busy();
        refresh();
    }

    private void ask() {
        asking = true;
        supplement.ask();
        refresh();
    }

    /** Something may have been watched meanwhile. */
    private void refresh() {
        if (title == null) return;
        IptvEntry entry = title.entry();
        iptv.<Map<String, IptvProgress.State>>progress(
                all -> all.of(entry),
                Map.of(),
                found ->
                        iptv.watchlist(
                                all -> all.contains(entry),
                                false,
                                listed -> {
                                    if (isDestroyed()) return;
                                    progress = found;
                                    wanted = listed;
                                    show();
                                }));
    }

    private void show() {
        View focus = content.findFocus();
        int index = focus == null ? -1 : content.indexOfChild(focus);
        status.hide();
        content.removeAllViews();
        content.addView(top(), MATCH_PARENT, WRAP_CONTENT);
        if (series()) seriesActions();
        else filmActions();
        commonActions();
        Details details = supplement.details();
        content.addView(new Space(this), 1, dp(8));
        paragraph(details.plot(), palette.text());
        if (!details.director().isEmpty())
            paragraph(getString(R.string.film_director, details.director()), palette.muted());
        if (!details.cast().isEmpty())
            paragraph(getString(R.string.film_cast, details.cast()), palette.muted());
        if (title.failure() != null)
            paragraph(
                    getString(
                            R.string.film_details_failed,
                            IptvTexts.failure(this, title.failure())),
                    palette.muted());
        supplementActions();
        if (series()) seasons();
        View again = index < 0 ? null : content.getChildAt(index);
        if (again != null) again.requestFocus();
    }

    private void supplementActions() {
        if (asking) paragraph(getString(R.string.film_catalogue_asking), palette.muted());
        else if (supplement.useful())
            action(getString(R.string.film_catalogue_ask), false, this::ask);
        if (supplement.work() != null) {
            paragraph(getString(R.string.film_catalogue_used), palette.muted());
            action(getString(R.string.film_catalogue_remove), false, supplement::remove);
        } else if (supplement.unknown()) {
            paragraph(getString(R.string.film_catalogue_nothing), palette.muted());
            action(
                    getString(R.string.film_catalogue_again),
                    false,
                    () -> {
                        supplement.remove();
                        ask();
                    });
        }
    }

    private boolean series() {
        return title.entry().kind() == IptvKind.SERIES;
    }

    private View top() {
        LinearLayout row = box(false);
        row.setGravity(Gravity.TOP);
        pad(row, 0, 8);
        ImageView poster = new ImageView(this);
        poster.setBackground(tile(palette.surface(), 10));
        poster.setContentDescription(getString(R.string.film_poster));
        app().logos.show(poster, supplement.details().poster(), R.drawable.ic_play);
        row.addView(poster, dp(110), dp(160));
        LinearLayout texts = box(true);
        texts.setPaddingRelative(dp(14), 0, 0, 0);
        TextView name = start(heading(title.entry().name(), 21));
        texts.addView(name, MATCH_PARENT, WRAP_CONTENT);
        for (String line : facts()) {
            TextView fact = start(text(line, 14, palette.muted()));
            fact.setPadding(0, dp(7), 0, 0);
            texts.addView(fact, MATCH_PARENT, WRAP_CONTENT);
        }
        flex(row, texts);
        return row;
    }

    private List<String> facts() {
        Details details = supplement.details();
        List<String> lines = new ArrayList<>(), first = new ArrayList<>();
        if (details.year() > 0) first.add("" + details.year());
        if (details.duration() > 0) first.add(GuideTexts.length(this, details.duration()));
        if (!first.isEmpty()) lines.add(String.join("  ·  ", first));
        if (!Supplement.unrated(details.rating()))
            lines.add(getString(R.string.film_rating, details.rating()));
        for (String text : List.of(details.genre(), details.country()))
            if (!text.isEmpty()) lines.add(text);
        if (!series() && state("").finished()) lines.add("✓ " + getString(R.string.film_seen));
        return lines;
    }

    private TextView start(TextView view) {
        view.setGravity(Gravity.START);
        view.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        view.setLineSpacing(dp(3), 1);
        return view;
    }

    private void paragraph(String text, int color) {
        if (text.isEmpty()) return;
        TextView view = start(text(text, 15, color));
        pad(view, 0, 7);
        content.addView(view, MATCH_PARENT, WRAP_CONTENT);
    }

    private TextView action(String label, boolean main, Runnable run) {
        TextView button = button(label);
        if (main) {
            button.setTextColor(palette.onAccent());
            button.setBackground(tile(palette.accent(), 12));
        }
        button.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        place.topMargin = dp(8);
        content.addView(button, place);
        return button;
    }

    private IptvProgress.State state(String part) {
        return progress.getOrDefault(part, IptvProgress.State.NONE);
    }

    private void filmActions() {
        long position = state("").position();
        LiveRequest film = new LiveRequest(null, 0, title.entry());
        if (position > 0) {
            String label = getString(R.string.replay_continue, Playback.time(position));
            action(label, true, () -> LiveLayer.open(this, film));
            action(
                    getString(R.string.film_restart),
                    false,
                    () -> LiveLayer.open(this, film.fromStart()));
        } else action(getString(R.string.film_play), true, () -> LiveLayer.open(this, film));
        boolean finished = state("").finished();
        action(
                getString(finished ? R.string.film_seen_clear : R.string.film_seen_mark),
                false,
                () -> finish(List.of(""), !finished));
    }

    private void seriesActions() {
        Episode next = title.next(progress);
        if (next == null) return;
        boolean begun = state(next.key()).position() > 0;
        action(
                getString(
                        begun ? R.string.film_continue_episode : R.string.film_play_episode,
                        Texts.ltr(this, "S" + next.season() + " E" + next.number())),
                true,
                () -> play(next, false));
        if (episodes.season() == null)
            for (Season season : title.seasons())
                if (season.episodes().contains(next)) episodes.show(season, progress);
    }

    private void commonActions() {
        action(
                getString(wanted ? R.string.film_watchlist_remove : R.string.film_watchlist_add),
                false,
                () ->
                        iptv.watchlist(
                                all -> {
                                    all.set(title.entry(), !wanted, System.currentTimeMillis());
                                    return true;
                                },
                                false,
                                done -> refresh()));
        if (!supplement.details().trailer().isEmpty())
            action(getString(R.string.film_trailer), false, this::trailer);
    }

    private void trailer() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(supplement.details().trailer())));
        } catch (ActivityNotFoundException none) {
            toast(R.string.film_trailer_none);
        }
    }

    private void seasons() {
        if (episodes.season() == null) return;
        // The list may have been loaded again.
        for (Season each : title.seasons())
            if (each.number() == episodes.season().number()) episodes.show(each, progress);
        TextView name = action(name(episodes.season()), false, this::chooseSeason);
        name.setTextColor(palette.accent());
        if (title.seasons().size() > 1)
            name.setContentDescription(
                    name.getText() + ", " + getString(R.string.film_season_choose));
        else name.setClickable(false);
    }

    private String name(Season season) {
        return season.number() == 0
                ? getString(R.string.film_specials)
                : getString(R.string.iptv_season, season.number());
    }

    private void chooseSeason() {
        List<Season> seasons = title.seasons();
        String[] labels = new String[seasons.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = name(seasons.get(i));
        new AlertDialog.Builder(this)
                .setTitle(R.string.film_season_choose)
                .setItems(
                        labels,
                        (dialog, index) -> {
                            episodes.show(seasons.get(index), progress);
                            show();
                        })
                .show();
    }

    private void play(Episode episode, boolean fresh) {
        LiveRequest request = new LiveRequest(null, 0, title.entry(), episode);
        LiveLayer.open(this, fresh ? request.fromStart() : request);
    }

    void menu(Episode episode) {
        boolean finished = state(episode.key()).finished();
        List<String> before = new ArrayList<>();
        for (Episode each : episodes.season().episodes()) {
            before.add(each.key());
            if (each.key().equals(episode.key())) break;
        }
        new AlertDialog.Builder(this)
                .setTitle(EpisodeList.name(this, episode))
                .setItems(
                        new String[] {
                            getString(R.string.film_restart),
                            getString(
                                    finished ? R.string.film_seen_clear : R.string.film_seen_mark),
                            getString(R.string.film_seen_before)
                        },
                        (dialog, index) -> {
                            switch (index) {
                                case 0 -> play(episode, true);
                                case 1 -> finish(List.of(episode.key()), !finished);
                                default -> finish(before, true);
                            }
                        })
                .show();
    }

    private void finish(List<String> parts, boolean finished) {
        long now = System.currentTimeMillis();
        iptv.progress(
                all -> {
                    for (int i = 0; i < parts.size(); i++)
                        all.finish(title.entry(), parts.get(i), finished, now + i);
                    return true;
                },
                false,
                done -> refresh());
    }
}

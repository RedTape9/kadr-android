package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Programme;

/** Everything the guide tells about a programme, and what can be done with it. */
final class ProgrammeDetails {
    private ProgrammeDetails() {}

    static void show(ProgrammeActions.Host host, Broadcast broadcast, LiveRequest live) {
        Screen screen = host.screen();
        String part = LiveRequest.replay(broadcast, false).part();
        Iptv iptv = screen.app().iptv;
        iptv.progress(
                progress -> progress.of(broadcast.channel(), part),
                IptvProgress.State.NONE,
                progress ->
                        iptv.schedule(
                                schedule ->
                                        new Appointment[] {
                                            schedule.find(Reminders.PURPOSE, broadcast),
                                            schedule.find(Recordings.PURPOSE, broadcast)
                                        },
                                new Appointment[2],
                                planned -> {
                                    if (!screen.isDestroyed())
                                        show(
                                                host,
                                                new ProgrammeActions.Situation(
                                                        broadcast,
                                                        live,
                                                        progress,
                                                        planned[0],
                                                        planned[1]));
                                }));
    }

    private static void show(ProgrammeActions.Host host, ProgrammeActions.Situation situation) {
        Screen screen = host.screen();
        Broadcast broadcast = situation.broadcast();
        Programme programme = broadcast.programme();
        LinearLayout content = screen.box(true);
        screen.pad(content, 22, 12);
        if (!programme.logo().isEmpty()) {
            ImageView picture = new ImageView(screen);
            screen.app().logos.show(picture, programme.logo(), R.drawable.ic_tv);
            content.addView(picture, MATCH_PARENT, screen.dp(130));
        }
        line(screen, content, broadcast.channel().name(), 14, screen.palette.accent());
        line(screen, content, GuideTexts.facts(screen, programme), 14, screen.palette.muted());
        line(screen, content, programme.subtitle(), 16, screen.palette.text());
        line(screen, content, programme.description(), 15, screen.palette.text());
        ScrollView scroll = new Scroller(screen);
        scroll.addView(content);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(programme.title())
                        .setView(scroll)
                        .setNegativeButton(R.string.got_it, null)
                        .create();
        for (ProgrammeActions.Action action : ProgrammeActions.of(host, situation)) {
            TextView button = screen.button(action.label());
            button.setOnClickListener(
                    v -> {
                        dialog.dismiss();
                        action.run().run();
                    });
            LinearLayout.LayoutParams place =
                    new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            place.topMargin = screen.dp(8);
            content.addView(button, place);
        }
        dialog.show();
    }

    private static void line(
            Screen screen, LinearLayout content, String text, int size, int color) {
        if (text.isEmpty()) return;
        TextView line = screen.text(text, size, color);
        line.setGravity(Gravity.START);
        line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        line.setLineSpacing(screen.dp(3), 1);
        screen.pad(line, 0, 5);
        content.addView(line, MATCH_PARENT, WRAP_CONTENT);
    }
}

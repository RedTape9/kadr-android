package dev.kadr;

import android.text.InputType;
import android.widget.EditText;
import android.widget.Spinner;

import dev.kadr.iptv.Programme;
import dev.kadr.iptv.Timeline;

import java.time.ZoneId;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Plans a recording by channel and time, without the guide. */
final class ManualRecording {
    private static final int DAYS = 14;
    private static final int CLOCK =
            InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME;
    private static final Pattern TIME = Pattern.compile("([01]?\\d|2[0-3])[:. ]?([0-5]\\d)");
    private final Screen screen;
    private final Runnable changed;

    ManualRecording(Screen screen, Runnable changed) {
        this.screen = screen;
        this.changed = changed;
    }

    /** Asks for the channel first. */
    void ask() {
        ChannelChooser.ask(screen, R.string.record_manual, this::time);
    }

    private void time(IptvEntry channel) {
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        String[] days = new String[DAYS];
        for (int i = 0; i < DAYS; i++)
            days[i] = GuideTexts.longDay(screen, Timeline.day(now, i, zone), now);
        Form form = new Form(screen, channel.name());
        EditText title = form.field(R.string.record_name, "", Form.NAME);
        Spinner day = form.choice(R.string.guide_day, days, 0);
        EditText from = form.field(R.string.record_from, "", CLOCK);
        EditText to = form.field(R.string.record_to, "", CLOCK);
        from.setHint("20:15");
        to.setHint("22:00");
        RecordingActions.Margins margins =
                new RecordingActions.Margins(form, screen.app().settings);
        form.show(
                R.string.record,
                () -> {
                    long midnight = Timeline.day(now, day.getSelectedItemPosition(), zone);
                    long start = clock(from, midnight, zone), stop = clock(to, midnight, zone);
                    if (start < 0) return form.invalid(from, R.string.record_time_invalid);
                    if (stop < 0) return form.invalid(to, R.string.record_time_invalid);
                    // Past midnight.
                    if (stop <= start) stop = clock(to, Timeline.day(start, 1, zone), zone);
                    if (stop <= now) return form.invalid(to, R.string.record_time_over);
                    margins.save();
                    RemindersActivity.ask(screen);
                    String name = Form.text(title);
                    Programme programme =
                            new Programme(
                                    "",
                                    start,
                                    stop,
                                    name.isEmpty() ? channel.name() : name,
                                    "",
                                    "",
                                    "",
                                    "",
                                    "");
                    RecordingActions.plan(
                            screen,
                            screen.app()
                                    .recordings
                                    .plan(
                                            new Broadcast(channel, programme),
                                            margins.before(),
                                            margins.after()),
                            changed);
                    return true;
                });
    }

    /** -1 if it is no time. */
    private static long clock(EditText field, long day, ZoneId zone) {
        Matcher time = TIME.matcher(Form.text(field));
        return time.matches()
                ? Timeline.clock(
                        day, Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2)), zone)
                : -1;
    }
}

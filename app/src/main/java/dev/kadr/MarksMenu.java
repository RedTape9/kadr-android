package dev.kadr;

import java.util.*;

/** Sets where intro and credits of a series are, while watching. */
final class MarksMenu extends PlayerMenu {
    MarksMenu(PlayerActivity screen) {
        super(screen);
    }

    void show() {
        screen.panel.show(text(R.string.marks), this::rows);
    }

    private void rows(PlayerPanel panel) {
        SeriesMarks.Marks marks = service().episodes.marks();
        panel.note(text(R.string.marks_hint));
        panel.action(
                text(R.string.marks_intro_start),
                time(marks.introStart()),
                () -> save(marks.withIntro(position(), marks.introEnd())));
        panel.action(
                text(R.string.marks_intro_end),
                time(marks.introEnd()),
                () -> save(marks.withIntro(marks.introStart(), position())));
        panel.action(
                text(R.string.marks_credits),
                marks.credits() < 0
                        ? ""
                        : text(R.string.marks_before_end, Playback.time(marks.credits())),
                () -> save(marks.withCredits(Math.max(0, engine().duration() - position()))));
        if (!marks.equals(SeriesMarks.NONE))
            panel.action(text(R.string.marks_clear), "", () -> save(SeriesMarks.NONE));
    }

    private long position() {
        return Math.max(0, engine().position());
    }

    private static String time(long value) {
        return value < 0 ? "" : Playback.time(value);
    }

    private void save(SeriesMarks.Marks marks) {
        service().episodes.marks(marks);
        screen.panel.refresh();
    }
}

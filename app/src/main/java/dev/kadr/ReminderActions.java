package dev.kadr;

import android.widget.CheckBox;
import android.widget.Spinner;

import java.util.List;
import java.util.function.Consumer;

/** Sets and removes the reminder of a programme. */
final class ReminderActions {
    private ReminderActions() {}

    static void add(
            ProgrammeActions.Host host,
            ProgrammeActions.Situation situation,
            Consumer<ProgrammeActions.Action> to) {
        Screen screen = host.screen();
        Reminders reminders = screen.app().reminders;
        Appointment known = situation.reminder();
        if (known != null)
            to.accept(
                    new ProgrammeActions.Action(
                            screen.getString(R.string.remind_remove),
                            () -> reminders.remove(known, host::changed)));
        else if (!situation.broadcast().started(System.currentTimeMillis()))
            to.accept(
                    new ProgrammeActions.Action(
                            screen.getString(R.string.remind),
                            () -> ask(host, situation.broadcast())));
    }

    private static void ask(ProgrammeActions.Host host, Broadcast broadcast) {
        Screen screen = host.screen();
        Settings settings = screen.app().settings;
        Form form = new Form(screen, broadcast.programme().title());
        List<Integer> leads = IptvPreferences.LEAD.options();
        String[] labels = new String[leads.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = GuideTexts.minutes(screen, leads.get(i));
        Spinner lead =
                form.choice(
                        R.string.remind_lead,
                        labels,
                        leads.indexOf(settings.get(IptvPreferences.LEAD)));
        CheckBox change =
                form.check(R.string.remind_switch, settings.get(IptvPreferences.SWITCH));
        form.show(
                R.string.remind,
                () -> {
                    int minutes = leads.get(lead.getSelectedItemPosition());
                    // What was chosen last is likely to be wanted next time.
                    settings.set(IptvPreferences.LEAD, minutes);
                    settings.set(IptvPreferences.SWITCH, change.isChecked());
                    Appointment planned =
                            screen.app()
                                    .reminders
                                    .plan(broadcast, minutes, change.isChecked());
                    RemindersActivity.ask(screen);
                    screen.app()
                            .reminders
                            .add(
                                    planned,
                                    () -> {
                                        screen.toast(
                                                screen.getString(
                                                        R.string.remind_set,
                                                        Texts.clock(screen, planned.due())));
                                        host.changed();
                                    });
                    return true;
                });
    }
}

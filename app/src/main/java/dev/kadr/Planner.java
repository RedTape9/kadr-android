package dev.kadr;

import java.util.*;
import java.util.function.Consumer;

/**
 * Wakes the app when an appointment is due and hands it to whoever is responsible. Only the next
 * one has an alarm at the system; it is set again after every change, a restart of the device and
 * a change of its clock.
 *
 * <p>A new purpose needs a {@link Appointment.Purpose} and a {@link Handler}, nothing else.
 */
final class Planner {
    interface Handler {
        /**
         * Called on the main thread.
         *
         * @return when the appointment needs attention again, or 0 if it is done
         */
        long due(Appointment appointment, long now);
    }

    private final Iptv iptv;
    private final Alarms alarms;
    private final Map<Appointment.Purpose, Handler> handlers =
            new EnumMap<>(Appointment.Purpose.class);

    Planner(Iptv iptv, Alarms alarms) {
        this.iptv = iptv;
        this.alarms = alarms;
    }

    void handle(Appointment.Purpose purpose, Handler handler) {
        handlers.put(purpose, handler);
    }

    void add(Appointment appointment, Runnable done) {
        change(schedule -> schedule.add(appointment), done);
    }

    void remove(Appointment appointment, Runnable done) {
        change(schedule -> schedule.remove(appointment.id()), done);
    }

    void list(Appointment.Purpose purpose, Consumer<List<Appointment>> result) {
        iptv.<List<Appointment>>schedule(schedule -> schedule.list(purpose), List.of(), result);
    }

    private void change(Consumer<Schedule> change, Runnable done) {
        iptv.schedule(
                schedule -> {
                    change.accept(schedule);
                    return true;
                },
                false,
                changed -> check(done));
    }

    /** Does what is due and sets the alarm for the rest. */
    void check(Runnable done) {
        long now = System.currentTimeMillis();
        iptv.<List<Appointment>>schedule(
                schedule -> {
                    schedule.clean(now);
                    return schedule.due(now);
                },
                List.of(),
                due -> {
                    Map<Appointment, Long> again = new HashMap<>();
                    for (Appointment each : due) {
                        Handler handler = handlers.get(each.purpose());
                        again.put(each, handler == null ? 0 : handler.due(each, now));
                    }
                    settle(again, now, done);
                });
    }

    private void settle(Map<Appointment, Long> handled, long now, Runnable done) {
        iptv.schedule(
                schedule -> {
                    handled.forEach(
                            (appointment, next) -> {
                                if (next > now) schedule.postpone(appointment, next);
                                else schedule.finish(appointment);
                            });
                    return schedule.next();
                },
                0L,
                next -> {
                    alarms.set(next);
                    done.run();
                });
    }
}

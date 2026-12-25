package dev.kadr;

import dev.kadr.iptv.AgeRating;
import dev.kadr.iptv.Programme;
import dev.kadr.iptv.Repeats;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * What a recording needs to know besides channel and time.
 *
 * @param before minutes to start earlier
 * @param after minutes to stop later
 * @param rule id of the series it belongs to, or 0
 * @param details of the programme, one paragraph each
 * @param repeat see {@link Repeats#key}
 * @param age from which it is suitable, or 0 if unknown
 */
record RecordingPlan(
        int before, int after, long rule, String details, String repeat, int age) {
    private static final long MINUTE = 60_000;

    static RecordingPlan of(Programme programme, int before, int after, long rule) {
        StringBuilder details = new StringBuilder();
        for (String each :
                new String[] {
                    programme.subtitle(), programme.episode(), programme.description()
                })
            if (!each.isEmpty()) details.append(details.length() == 0 ? "" : "\n").append(each);
        return new RecordingPlan(
                before,
                after,
                rule,
                details.toString(),
                Repeats.key(programme),
                Math.max(0, AgeRating.of(programme.rating())));
    }

    RecordingPlan withAge(int years) {
        return new RecordingPlan(before, after, rule, details, repeat, years);
    }

    Appointment at(Broadcast broadcast) {
        return Appointment.of(
                Appointment.Purpose.RECORDING,
                broadcast,
                broadcast.programme().start() - before * MINUTE,
                write());
    }

    /** When the recording of an appointment stops. */
    static long until(Appointment appointment) {
        return appointment.stop() + read(appointment.options()).after * MINUTE;
    }

    String write() {
        try {
            return new JSONObject()
                    .put("before", before)
                    .put("after", after)
                    .put("rule", rule)
                    .put("details", details)
                    .put("repeat", repeat)
                    .put("age", age)
                    .toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static RecordingPlan read(String text) {
        JSONObject json;
        try {
            json = new JSONObject(text);
        } catch (JSONException damaged) {
            json = new JSONObject();
        }
        return new RecordingPlan(
                json.optInt("before"),
                json.optInt("after"),
                json.optLong("rule"),
                json.optString("details"),
                json.optString("repeat"),
                json.optInt("age"));
    }
}

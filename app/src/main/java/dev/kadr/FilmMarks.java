package dev.kadr;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.*;

/** Bookmarks in films and episodes of TV sources, which are no part of the library. */
final class FilmMarks {
    private final SharedPreferences saved;

    FilmMarks(Context context) {
        saved = context.getSharedPreferences("film_marks", Context.MODE_PRIVATE);
    }

    /**
     * @param name see {@link LiveRequest#name}
     */
    List<Long> of(String name) {
        List<Long> result = new ArrayList<>();
        for (String time : saved.getString(name, "").split(","))
            if (time.matches("\\d{1,12}")) result.add(Long.parseLong(time));
        return result;
    }

    /** Sets the bookmark or removes it if it is there. */
    void flip(String name, long time) {
        TreeSet<Long> times = new TreeSet<>(of(name));
        if (!times.remove(time)) times.add(time);
        StringJoiner text = new StringJoiner(",");
        for (long each : times) text.add("" + each);
        SharedPreferences.Editor change = saved.edit();
        (times.isEmpty() ? change.remove(name) : change.putString(name, text.toString())).apply();
    }
}

package dev.kadr;

import java.util.*;

/** Where intro and credits of each series are. */
public final class SeriesMarksBackup implements BackupPart {
    private static final int LONGEST = 8192, MOST = 100_000;
    private final SeriesMarks marks;

    public SeriesMarksBackup(SeriesMarks marks) {
        this.marks = marks;
    }

    public String name() {
        return "series";
    }

    private Map<String, Object> written(boolean confidential) {
        Map<String, Object> result = new LinkedHashMap<>();
        marks.all()
                .forEach(
                        (series, value) -> {
                            if (value.equals(SeriesMarks.NONE)) return;
                            // A single video is named by its address.
                            if (Links.confidential(series) != confidential) return;
                            result.put(
                                    series,
                                    Arrays.asList(
                                            value.introStart(),
                                            value.introEnd(),
                                            value.credits()));
                        });
        return result;
    }

    public Object save() {
        return written(false);
    }

    public Object saveSecrets() {
        Map<String, Object> result = written(true);
        return result.isEmpty() ? null : result;
    }

    private static Map<String, SeriesMarks.Marks> read(Object data, Object secrets) {
        Map<String, SeriesMarks.Marks> result = new LinkedHashMap<>();
        for (Object part : new Object[] {data, secrets})
            for (Map.Entry<?, ?> entry : Json.map(part).entrySet()) {
                List<?> times = Json.list(entry.getValue());
                String series = Json.string(entry.getKey());
                if (times.size() != 3 || series.isEmpty() || series.length() > LONGEST) continue;
                if (result.size() == MOST) return result;
                result.put(
                        series,
                        new SeriesMarks.Marks(
                                time(times.get(0)), time(times.get(1)), time(times.get(2))));
            }
        return result;
    }

    private static long time(Object value) {
        return Math.max(-1, value instanceof Number ? Json.number(value) : -1);
    }

    public int count(Object data, Object secrets) {
        return read(data, secrets).size();
    }

    public void restore(Object data, Object secrets, boolean replace) {
        if (replace) marks.clear();
        read(data, secrets)
                .forEach(
                        (series, value) -> {
                            if (marks.get(series).equals(SeriesMarks.NONE))
                                marks.put(series, value);
                        });
    }
}

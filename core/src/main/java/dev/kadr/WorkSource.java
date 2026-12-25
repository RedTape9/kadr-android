package dev.kadr;

import java.io.IOException;
import java.util.List;

/** A catalogue of films and series. Every method blocks. Languages are tags such as "de-DE". */
public interface WorkSource {
    /**
     * @param year 0 for any
     * @return possible matches without their details, the best first
     */
    List<MediaWork> search(MediaWork.Kind kind, String title, int year, String language)
            throws IOException;

    MediaWork details(MediaWork.Ref ref, String language) throws IOException;

    List<MediaWork.Episode> season(MediaWork.Ref series, int season, String language)
            throws IOException;
}

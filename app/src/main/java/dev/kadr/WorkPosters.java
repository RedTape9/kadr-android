package dev.kadr;

import android.widget.ImageView;

import dev.kadr.iptv.Http;

/** Shows posters of films and series, or a picture of the video if there is none. */
final class WorkPosters {
    private final Kadr app;
    private final Logos pictures;

    WorkPosters(Kadr app) {
        this.app = app;
        pictures = new Logos(app, new Http(), null, "posters", 170, () -> app.metadata.online());
    }

    void show(ImageView view, Titles.Title title) {
        String address = app.metadata.poster(title);
        if (!address.isEmpty()) pictures.show(view, address, R.drawable.ic_library);
        else app.thumbnails.show(view, title.parts().get(0).video().uri());
    }
}

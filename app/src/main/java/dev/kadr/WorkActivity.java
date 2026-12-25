package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

/** Shows a film, or a series with its seasons, on a screen of its own. */
public final class WorkActivity extends Screen {
    private static final String VIDEO = "video";
    private final Runnable changed = this::refresh;
    private WorkPane pane;
    private String video;

    static void open(Screen screen, Titles.Title title) {
        // The key of a title changes when it is recognized, its videos stay.
        screen.startActivity(
                new Intent(screen, WorkActivity.class)
                        .putExtra(VIDEO, title.parts().get(0).video().uri()));
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        video = getIntent().getStringExtra(VIDEO);
        LinearLayout root = box(true);
        LinearLayout header = box(false);
        pad(header, 6, 6);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        flex(header, text("", 15, palette.text()));
        header.addView(icon(R.drawable.ic_more, R.string.more, () -> pane.menu()));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        pane = new WorkPane(this, getResources().getConfiguration().screenWidthDp);
        flex(root, pane.view);
        safeArea(root);
        setContentView(root);
        app().metadata.listen(changed);
    }

    protected void onResume() {
        super.onResume();
        app().library.whenReady(this::refresh);
    }

    protected void onDestroy() {
        app().metadata.unlisten(changed);
        super.onDestroy();
    }

    private void refresh() {
        if (!pane.show(video)) finish();
        else setTitle(pane.name());
    }
}

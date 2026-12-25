package dev.kadr;

import android.content.Intent;
import android.os.Bundle;

/** The programme guide on a screen of its own. */
public final class GuideActivity extends Screen {
    private GuidePanel panel;

    static void open(Screen from, IptvFilter filter, String name) {
        from.app().guide = new GuideView(filter, name);
        from.startActivity(new Intent(from, GuideActivity.class));
    }

    /** Channels to show, and the name of their group. */
    record GuideView(IptvFilter filter, String name) {}

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        panel =
                new GuidePanel(
                        this,
                        new GuidePanel.Owner() {
                            public void close() {
                                finish();
                            }

                            public void play(LiveRequest request) {
                                LiveLayer.open(GuideActivity.this, request);
                            }
                        },
                        false);
        setContentView(panel.view);
        GuideView wanted = app().guide;
        if (wanted == null)
            wanted = new GuideView(IptvFilter.of(IptvKind.CHANNEL), getString(R.string.iptv_all));
        panel.show(wanted.filter(), wanted.name(), null);
    }

    protected void onStart() {
        super.onStart();
        panel.resume();
    }

    protected void onStop() {
        panel.pause();
        super.onStop();
    }

    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        panel.back();
    }
}

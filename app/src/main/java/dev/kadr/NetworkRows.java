package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.util.List;

final class NetworkRows extends BaseAdapter {
    private final Screen screen;
    private final Posters posters;
    private long server;
    private List<NetworkRow> rows = List.of();

    NetworkRows(Screen screen) {
        this.screen = screen;
        posters = new Posters(screen.app().network);
    }

    /**
     * @param server the images belong to
     */
    void show(long server, List<NetworkRow> rows) {
        this.server = server;
        this.rows = rows;
        notifyDataSetChanged();
    }

    public int getCount() {
        return rows.size();
    }

    public NetworkRow getItem(int i) {
        return rows.get(i);
    }

    public long getItemId(int i) {
        return i;
    }

    public boolean areAllItemsEnabled() {
        return false;
    }

    public boolean isEnabled(int i) {
        return rows.get(i).open() != null;
    }

    public View getView(int i, View recycled, ViewGroup parent) {
        NetworkRow entry = rows.get(i);
        if (entry.icon() == 0) return heading(entry);
        LinearLayout row = screen.box(false);
        row.setPaddingRelative(screen.dp(16), screen.dp(8), screen.dp(5), screen.dp(8));
        row.setMinimumHeight(screen.dp(64));
        row.addView(picture(entry), screen.dp(46), screen.dp(entry.image().isEmpty() ? 46 : 66));
        LinearLayout texts = screen.box(true);
        screen.pad(texts, 12, 0);
        TextView title = screen.heading(entry.title(), 16);
        wrap(title, 2);
        texts.addView(title, MATCH_PARENT, WRAP_CONTENT);
        if (!entry.details().isEmpty()) {
            TextView details = screen.text(entry.details(), 13, screen.palette.muted());
            wrap(details, 3);
            screen.pad(details, 0, 4);
            texts.addView(details, MATCH_PARENT, WRAP_CONTENT);
        }
        if (entry.progress() >= 0) {
            ProgressBar progress =
                    new ProgressBar(screen, null, android.R.attr.progressBarStyleHorizontal);
            progress.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            progress.setProgress(entry.progress());
            texts.addView(progress, MATCH_PARENT, screen.dp(5));
        }
        screen.flex(row, texts);
        if (entry.more() != null) {
            ImageButton more = screen.icon(R.drawable.ic_more, R.string.more, entry.more());
            // Otherwise the row itself could not be reached with a remote control.
            more.setFocusable(false);
            row.addView(more, screen.dp(48), screen.dp(48));
        }
        return row;
    }

    /** File names are often long, and their end tells them apart. */
    private static void wrap(TextView text, int lines) {
        text.setMaxLines(lines);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.START);
        text.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    private View heading(NetworkRow entry) {
        TextView title = screen.text(entry.title(), 13, screen.palette.accent());
        screen.single(title);
        title.setPaddingRelative(screen.dp(18), screen.dp(18), screen.dp(18), screen.dp(6));
        return title;
    }

    private View picture(NetworkRow entry) {
        ImageView image = new ImageView(screen);
        image.setBackground(screen.tile(screen.palette.surface(), 11));
        image.setClipToOutline(true);
        image.setImageResource(entry.icon());
        image.setColorFilter(screen.palette.muted());
        image.setScaleType(ImageView.ScaleType.CENTER);
        if (!entry.image().isEmpty()) posters.show(image, server, entry.image());
        return image;
    }
}

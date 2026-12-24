package dev.kadr;

import android.content.*;
import android.net.Uri;

import java.util.*;

/**
 * What another app wants to have opened.
 *
 * @param files readable through that app's permission
 * @param links checked network addresses
 * @param title of a single video; empty if unknown
 * @param text as shared; may be empty
 */
record Shared(List<Uri> files, List<String> links, String title, String text) {
    private static final int MOST = 500;

    static Shared of(Context context, Intent intent) {
        List<Uri> uris = new ArrayList<>();
        String text = "", action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action)) {
            if (intent.getData() != null) uris.add(intent.getData());
        } else if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            uris.addAll(streams(intent));
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared != null) text = shared.toString();
        }
        Set<Uri> files = new LinkedHashSet<>();
        Set<String> links = new LinkedHashSet<>();
        for (Uri uri : uris) {
            if (files.size() >= MOST) break;
            if ("content".equals(uri.getScheme())) {
                if (!own(context, uri)) files.add(uri);
            } else if (Links.playable(uri.toString())) links.add(uri.toString());
        }
        if (files.isEmpty()) links.addAll(Links.find(text));
        String title = intent.getStringExtra("title");
        return new Shared(
                new ArrayList<>(files),
                new ArrayList<>(links),
                title == null ? "" : title.trim(),
                text);
    }

    /** Whether it is a file of another app. */
    static boolean foreign(Context context, String address) {
        Uri uri = Uri.parse(address);
        return "content".equals(uri.getScheme()) && !own(context, uri);
    }

    /** Another app must not make this one open its own private files. */
    private static boolean own(Context context, Uri uri) {
        String authority = uri.getAuthority();
        if (authority == null) return true;
        String provider = authority.substring(authority.indexOf('@') + 1);
        return provider.equals(context.getPackageName())
                || provider.startsWith(context.getPackageName() + ".");
    }

    // The typed variant needs a newer Android.
    @SuppressWarnings("deprecation")
    private static List<Uri> streams(Intent intent) {
        List<Uri> result = new ArrayList<>();
        if (intent.getExtras() == null) return result;
        Object extra = intent.getExtras().get(Intent.EXTRA_STREAM);
        if (extra instanceof Uri uri) result.add(uri);
        else if (extra instanceof List<?> several)
            for (Object each : several) if (each instanceof Uri uri) result.add(uri);
        return result;
    }
}

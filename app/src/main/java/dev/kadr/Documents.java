package dev.kadr;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;

import java.util.*;

final class Documents {
    private final ContentResolver resolver;

    Documents(ContentResolver resolver) {
        this.resolver = resolver;
    }

    String title(Uri uri) {
        try (Cursor c =
                resolver.query(
                        uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (RuntimeException unavailable) {
            /* Fall back to the last path segment. */
        }
        return uri.getLastPathSegment() == null ? "Видео" : uri.getLastPathSegment();
    }

    Map<String, String> folder(Uri tree) {
        Map<String, String> files = new LinkedHashMap<>();
        Set<String> visited = new HashSet<>();
        ArrayDeque<String> pending = new ArrayDeque<>();
        pending.add(DocumentsContract.getTreeDocumentId(tree));
        String[] columns = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
        };
        while (!pending.isEmpty() && !Thread.currentThread().isInterrupted()) {
            String id = pending.remove();
            if (!visited.add(id)) continue;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
            try (Cursor c = resolver.query(children, columns, null, null, null)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    String child = c.getString(0), title = c.getString(1), mime = c.getString(2);
                    if (Document.MIME_TYPE_DIR.equals(mime)) pending.add(child);
                    else if (title != null && Library.isVideo(title, mime))
                        files.put(
                                DocumentsContract.buildDocumentUriUsingTree(tree, child).toString(),
                                title);
                }
            }
        }
        return files;
    }
}

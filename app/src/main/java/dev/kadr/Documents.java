package dev.kadr;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;

import java.util.*;

final class Documents {
    private static final String[] COLUMNS = {
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
    };

    /**
     * @param path of names from the top, separated by "/"
     */
    private record Directory(String id, String path) {}

    private final ContentResolver resolver;

    Documents(ContentResolver resolver) {
        this.resolver = resolver;
    }

    String title(Uri uri) {
        String name = name(uri);
        if (name != null) return name;
        return uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
    }

    /** Null if there is no such file or it may not be read any more. */
    private String name(Uri uri) {
        try (Cursor c =
                resolver.query(
                        uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.isNull(0) ? "" : c.getString(0);
        } catch (RuntimeException unavailable) {
            /* The provider reports deleted files and lost permissions this way. */
        }
        return null;
    }

    boolean exists(Uri uri) {
        return name(uri) != null;
    }

    /** Keeps the access beyond this process; false if the other app does not offer that. */
    boolean keep(Uri uri) {
        try {
            resolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (SecurityException temporary) {
            return false;
        }
    }

    void release(Uri uri) {
        try {
            resolver.releasePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException alreadyGone) {
            /* Nothing left to give back. */
        }
    }

    FolderScan scan(MediaFolder folder) {
        try {
            Uri tree = Uri.parse(folder.uri());
            String root = DocumentsContract.getTreeDocumentId(tree);
            String name = name(DocumentsContract.buildDocumentUriUsingTree(tree, root));
            if (name == null) return FolderScan.unavailable(folder);
            return scan(tree, root, new MediaFolder(folder.uri(), name, true));
        } catch (RuntimeException unreadable) {
            return FolderScan.unavailable(folder);
        }
    }

    private FolderScan scan(Uri tree, String root, MediaFolder folder) {
        List<FolderScan.Item> files = new ArrayList<>();
        List<SideFile> sides = new ArrayList<>();
        boolean complete = true;
        Set<String> visited = new HashSet<>();
        ArrayDeque<Directory> pending = new ArrayDeque<>();
        pending.add(new Directory(root, ""));
        while (!pending.isEmpty()) {
            Directory directory = pending.remove();
            if (visited.add(directory.id())) complete &= read(tree, directory, pending, files, sides);
        }
        return new FolderScan(folder, files, sides, complete);
    }

    private boolean read(
            Uri tree,
            Directory directory,
            Collection<Directory> pending,
            List<FolderScan.Item> files,
            List<SideFile> sides) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory.id());
        try (Cursor c = resolver.query(children, COLUMNS, null, null, null)) {
            if (c == null) return false;
            while (c.moveToNext()) {
                String id = c.getString(0), name = c.getString(1), mime = c.getString(2);
                if (id == null || name == null) continue;
                if (Document.MIME_TYPE_DIR.equals(mime))
                    pending.add(new Directory(id, below(directory.path(), name)));
                else if (Library.isVideo(name, mime))
                    files.add(new FolderScan.Item(address(tree, id), name, directory.path()));
                else if (SideFile.known(name))
                    sides.add(new SideFile(address(tree, id), name, directory.path()));
            }
            return true;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    private static String address(Uri tree, String id) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, id).toString();
    }

    private static String below(String path, String name) {
        String part = name.replace('/', ' ');
        return path.isEmpty() ? part : path + "/" + part;
    }
}

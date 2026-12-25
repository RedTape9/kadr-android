package dev.kadr;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import org.robolectric.Robolectric;

import java.util.*;

/** A storage provider whose documents are named by their path. */
public class FakeDocuments extends ContentProvider {
    static final String AUTHORITY = "test.documents";
    static final Uri TREE = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "Filme");
    final Set<String> files = new TreeSet<>();
    final Set<String> broken = new HashSet<>();
    /** Content by document, for the few tests that need one. */
    final Map<String, java.io.File> contents = new HashMap<>();

    static FakeDocuments install(String... files) {
        FakeDocuments provider = Robolectric.setupContentProvider(FakeDocuments.class, AUTHORITY);
        provider.files.addAll(Arrays.asList(files));
        return provider;
    }

    static String uri(String file) {
        return DocumentsContract.buildDocumentUriUsingTree(TREE, file).toString();
    }

    private static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    @Override
    public Cursor query(
            Uri uri, String[] columns, String where, String[] values, String order) {
        List<String> path = uri.getPathSegments();
        boolean children = path.get(path.size() - 1).equals("children");
        String id = path.get(path.size() - (children ? 2 : 1));
        if (broken.contains(id)) throw new SecurityException(id);
        MatrixCursor result = new MatrixCursor(columns);
        if (children) {
            Set<String> names = new TreeSet<>();
            for (String file : files)
                if (file.startsWith(id + "/")) {
                    int end = file.indexOf('/', id.length() + 1);
                    names.add(end < 0 ? file : file.substring(0, end));
                }
            for (String name : names) add(result, columns, name);
        } else if (files.stream().anyMatch(f -> f.equals(id) || f.startsWith(id + "/")))
            add(result, columns, id);
        return result;
    }

    private void add(MatrixCursor result, String[] columns, String id) {
        MatrixCursor.RowBuilder row = result.newRow();
        for (String column : columns)
            row.add(
                    switch (column) {
                        case Document.COLUMN_DOCUMENT_ID -> id;
                        case Document.COLUMN_DISPLAY_NAME -> name(id);
                        default ->
                                files.contains(id)
                                        ? "application/octet-stream"
                                        : Document.MIME_TYPE_DIR;
                    });
    }

    @Override
    public android.os.ParcelFileDescriptor openFile(Uri uri, String mode)
            throws java.io.FileNotFoundException {
        java.io.File file = contents.get(DocumentsContract.getDocumentId(uri));
        if (file == null) throw new java.io.FileNotFoundException();
        return android.os.ParcelFileDescriptor.open(
                file, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] values) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}

package dev.kadr;

import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsProvider;

import org.robolectric.Robolectric;

import java.io.*;
import java.nio.file.Files;

/** Keeps documents in a folder of the computer, with their names as ids. */
public final class TestDocuments extends DocumentsProvider {
    private static final String AUTHORITY = "test.documents";
    File folder;

    static TestDocuments create() throws IOException {
        ProviderInfo info = new ProviderInfo();
        info.authority = AUTHORITY;
        info.exported = info.grantUriPermissions = true;
        info.readPermission = info.writePermission = "android.permission.MANAGE_DOCUMENTS";
        TestDocuments result =
                Robolectric.buildContentProvider(TestDocuments.class).create(info).get();
        result.folder = Files.createTempDirectory("downloads").toFile();
        return result;
    }

    static Uri tree() {
        return DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root:Filme");
    }

    byte[] read(String name) throws IOException {
        return Files.readAllBytes(new File(folder, name).toPath());
    }

    public boolean onCreate() {
        return true;
    }

    public boolean isChildDocument(String parent, String document) {
        return true;
    }

    public Cursor queryRoots(String[] projection) {
        return new MatrixCursor(new String[0]);
    }

    public Cursor queryDocument(String id, String[] projection) {
        MatrixCursor result = new MatrixCursor(new String[] {Document.COLUMN_DISPLAY_NAME});
        result.addRow(new Object[] {id});
        return result;
    }

    public Cursor queryChildDocuments(String parent, String[] projection, String order) {
        return new MatrixCursor(new String[0]);
    }

    public String createDocument(String parent, String type, String name) throws FileNotFoundException {
        try {
            new File(folder, name).createNewFile();
            return name;
        } catch (IOException failure) {
            throw new FileNotFoundException();
        }
    }

    public String renameDocument(String id, String name) {
        new File(folder, id).renameTo(new File(folder, name));
        return name;
    }

    public void deleteDocument(String id) {
        new File(folder, id).delete();
    }

    public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal)
            throws FileNotFoundException {
        File file = new File(folder, id);
        if (!file.exists()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
    }
}

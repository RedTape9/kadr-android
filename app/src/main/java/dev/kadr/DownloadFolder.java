package dev.kadr;

import android.content.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.system.*;

import dev.kadr.sources.Transfer;

import java.io.*;

/** The folder the user has chosen, on the device, a memory card or anywhere else. */
class DownloadFolder {
    static final Setting<String> SETTING = Setting.text("download.folder", "", 4000);

    /** Keeps other apps and the library from taking a part for the whole. */
    private static final String PART = ".part";

    private static final int ACCESS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final ContentResolver resolver;
    private final Settings settings;

    DownloadFolder(Context context, Settings settings) {
        resolver = context.getContentResolver();
        this.settings = settings;
    }

    static Intent request() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(ACCESS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    }

    /** Main thread only, like the settings. */
    void choose(Uri tree) {
        resolver.takePersistableUriPermission(tree, ACCESS);
        settings.set(SETTING, tree.toString());
    }

    boolean chosen() {
        String folder = address();
        // A backup knows the folder of another device, and permissions can be withdrawn.
        return !folder.isEmpty()
                && resolver.getPersistedUriPermissions().stream()
                        .anyMatch(
                                each ->
                                        each.isWritePermission()
                                                && each.getUri().toString().equals(folder));
    }

    String address() {
        return settings.get(SETTING);
    }

    /** Name of the folder to show, or empty. */
    static String name(String address) {
        if (address.isEmpty()) return "";
        // Such as primary:Movies/Kadr
        return DocumentsContract.getTreeDocumentId(Uri.parse(address)).replaceFirst("^.*[/:]", "");
    }

    /**
     * Creates an empty file.
     *
     * @param folder see {@link #address}
     */
    String create(String folder, String name) throws IOException {
        Uri tree = Uri.parse(folder);
        Uri parent =
                DocumentsContract.buildDocumentUriUsingTree(
                        tree, DocumentsContract.getTreeDocumentId(tree));
        try {
            Uri file =
                    DocumentsContract.createDocument(
                            resolver, parent, "application/octet-stream", clean(name) + PART);
            if (file != null) return file.toString();
        } catch (RuntimeException denied) {
            // The card was removed or the permission withdrawn.
        }
        throw new FileNotFoundException();
    }

    /** File systems of memory cards refuse many signs, and servers may send any. */
    static String clean(String name) {
        String result = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceFirst("^[. ]+", "").trim();
        int dot = result.lastIndexOf('.');
        String extension = dot < 0 || result.length() - dot > 6 ? "" : result.substring(dot);
        String base = result.substring(0, result.length() - extension.length());
        if (base.length() > 80) base = base.substring(0, 80).trim();
        return (base.isEmpty() ? "video" : base) + extension;
    }

    /**
     * Gives the complete file its name.
     *
     * @return its address, which may be another one
     */
    String finish(String file, String name) {
        try {
            Uri renamed = DocumentsContract.renameDocument(resolver, Uri.parse(file), clean(name));
            return renamed == null ? file : renamed.toString();
        } catch (IOException | RuntimeException unsupported) {
            // It can be played under this name, too.
            return file;
        }
    }

    boolean exists(String file) {
        if (file.isEmpty()) return false;
        try (ParcelFileDescriptor found = resolver.openFileDescriptor(Uri.parse(file), "r")) {
            return found != null;
        } catch (IOException | RuntimeException missing) {
            return false;
        }
    }

    void delete(String file) {
        try {
            if (!file.isEmpty()) DocumentsContract.deleteDocument(resolver, Uri.parse(file));
        } catch (IOException | RuntimeException missing) {
            // Then there is nothing to delete.
        }
    }

    Transfer.Target target(String file) {
        return new Transfer.Target() {
            private ParcelFileDescriptor open(String mode) throws IOException {
                try {
                    ParcelFileDescriptor result = resolver.openFileDescriptor(Uri.parse(file), mode);
                    if (result != null) return result;
                } catch (RuntimeException denied) {
                    // The permission was withdrawn.
                }
                throw new FileNotFoundException();
            }

            public long size() throws IOException {
                try (ParcelFileDescriptor opened = open("r")) {
                    return Math.max(0, opened.getStatSize());
                }
            }

            public long free() throws IOException {
                try (ParcelFileDescriptor opened = open("r")) {
                    StructStatVfs space = Os.fstatvfs(opened.getFileDescriptor());
                    // Storage that is not on this device does not know.
                    boolean known = space != null && space.f_blocks > 0;
                    return known ? space.f_bavail * space.f_frsize : Long.MAX_VALUE;
                } catch (ErrnoException unknown) {
                    throw new IOException("No information about free space");
                }
            }

            public OutputStream append(long position) throws IOException {
                ParcelFileDescriptor opened = open("rw");
                var out = new ParcelFileDescriptor.AutoCloseOutputStream(opened);
                try {
                    out.getChannel().truncate(position);
                    out.getChannel().position(position);
                    return out;
                } catch (IOException | RuntimeException failure) {
                    out.close();
                    throw failure;
                }
            }
        };
    }
}

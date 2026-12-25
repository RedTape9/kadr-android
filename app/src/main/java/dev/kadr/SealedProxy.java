package dev.kadr;

import android.os.ProxyFileDescriptorCallback;
import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.IOException;

/** Lets others read a sealed file as if it were a normal one. */
final class SealedProxy extends ProxyFileDescriptorCallback {
    private final SealedFile file;

    SealedProxy(SealedFile file) {
        this.file = file;
    }

    @Override
    public long onGetSize() {
        return file.length();
    }

    @Override
    public int onRead(long offset, int size, byte[] data) throws ErrnoException {
        try {
            int done = 0;
            // Fewer bytes than asked for would mean the end of the file.
            while (done < size) {
                int count = file.read(offset + done, data, done, size - done);
                if (count == 0) break;
                done += count;
            }
            return done;
        } catch (IOException damaged) {
            throw new ErrnoException("read", OsConstants.EIO);
        }
    }

    @Override
    public void onRelease() {
        try {
            file.close();
        } catch (IOException ignored) {
            // Nothing is read from it any more.
        }
    }
}

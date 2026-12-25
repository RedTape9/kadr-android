package dev.kadr;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.security.*;
import java.util.Arrays;
import java.util.function.LongConsumer;

import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * A file encrypted in chunks with AES-256-GCM, so that any place can be read without the rest.
 * Every file has a key of its own; the number of a chunk serves as nonce and never repeats. A
 * chunk also knows whether it is the last one, which reveals a file that was cut off.
 */
public final class SealedFile implements Closeable {
    static final int CHUNK = 64 * 1024;
    private static final byte[] MAGIC = {'K', 'D', 'R', 'S', 'E', 'A', 'L', 1};
    private static final int TAG = 16, KEY = 32;
    private final FileChannel file;
    private final SecretKeySpec key;
    private final long chunks, length;
    private final byte[] plain = new byte[CHUNK];
    private long loaded = -1;
    private int size;

    public SealedFile(FileChannel file, byte[] key) throws IOException {
        this.file = file;
        this.key = new SecretKeySpec(key, "AES");
        ByteBuffer magic = ByteBuffer.allocate(MAGIC.length);
        fill(magic, 0);
        long body = file.size() - MAGIC.length;
        long whole = body / (CHUNK + TAG), rest = body % (CHUNK + TAG);
        if (!Arrays.equals(magic.array(), MAGIC) || body < TAG || rest > 0 && rest < TAG)
            throw new IOException("Not a sealed file");
        chunks = whole + (rest > 0 ? 1 : 0);
        length = body - chunks * TAG;
        // Shows at once whether the key fits and the file is complete.
        load(chunks - 1);
    }

    public static byte[] newKey() {
        byte[] key = new byte[KEY];
        new SecureRandom().nextBytes(key);
        return key;
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static Cipher cipher(int mode, SecretKeySpec key, long chunk, boolean last)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] nonce = ByteBuffer.allocate(12).putInt(0).putLong(chunk).array();
        cipher.init(mode, key, new GCMParameterSpec(TAG * 8, nonce));
        cipher.updateAAD(MAGIC);
        cipher.updateAAD(new byte[] {(byte) (last ? 1 : 0)});
        return cipher;
    }

    /**
     * Encrypts everything. The key must never have been used before.
     *
     * @param progress gets the number of bytes read so far
     * @return the SHA-256 of the original
     */
    public static byte[] write(
            InputStream in, OutputStream out, byte[] key, LongConsumer progress)
            throws IOException {
        SecretKeySpec secret = new SecretKeySpec(key, "AES");
        MessageDigest sum = digest();
        out.write(MAGIC);
        byte[] now = new byte[CHUNK], next = new byte[CHUNK];
        int size = read(in, now);
        long done = 0;
        for (long chunk = 0; ; chunk++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int following = size < CHUNK ? 0 : read(in, next);
            boolean last = following == 0;
            sum.update(now, 0, size);
            try {
                out.write(cipher(Cipher.ENCRYPT_MODE, secret, chunk, last).doFinal(now, 0, size));
            } catch (GeneralSecurityException impossible) {
                throw new IOException(impossible);
            }
            done += size;
            progress.accept(done);
            if (last) return sum.digest();
            byte[] swap = now;
            now = next;
            next = swap;
            size = following;
        }
    }

    /** Fills the buffer as far as possible. */
    private static int read(InputStream in, byte[] buffer) throws IOException {
        int size = 0;
        for (int count; size < buffer.length; size += count) {
            count = in.read(buffer, size, buffer.length - size);
            if (count < 0) break;
        }
        return size;
    }

    static byte[] sum(InputStream in) throws IOException {
        MessageDigest sum = digest();
        byte[] buffer = new byte[CHUNK];
        for (int count; (count = in.read(buffer)) >= 0; ) sum.update(buffer, 0, count);
        return sum.digest();
    }

    /** Decrypts everything and returns the SHA-256 of the result. */
    public byte[] copy(OutputStream out, LongConsumer progress) throws IOException {
        MessageDigest sum = digest();
        for (long chunk = 0, done = 0; chunk < chunks; chunk++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            load(chunk);
            sum.update(plain, 0, size);
            out.write(plain, 0, size);
            progress.accept(done += size);
        }
        return sum.digest();
    }

    public long length() {
        return length;
    }

    /** Reads at most up to the end of a chunk; returns 0 behind the end of the file. */
    public synchronized int read(long offset, byte[] target, int start, int count)
            throws IOException {
        if (offset < 0 || offset >= length || count <= 0) return 0;
        load(offset / CHUNK);
        int inside = (int) (offset % CHUNK);
        int copied = Math.min(count, size - inside);
        System.arraycopy(plain, inside, target, start, copied);
        return copied;
    }

    private synchronized void load(long chunk) throws IOException {
        if (chunk == loaded) return;
        loaded = -1;
        long place = MAGIC.length + chunk * (CHUNK + TAG);
        int sealed = (int) Math.min(CHUNK + TAG, file.size() - place);
        if (sealed < TAG) throw new IOException("Cut off");
        ByteBuffer data = ByteBuffer.allocate(sealed);
        fill(data, place);
        try {
            size =
                    cipher(Cipher.DECRYPT_MODE, key, chunk, chunk == chunks - 1)
                            .doFinal(data.array(), 0, sealed, plain);
        } catch (GeneralSecurityException changed) {
            throw new IOException("Damaged or wrong key");
        }
        loaded = chunk;
    }

    private void fill(ByteBuffer buffer, long place) throws IOException {
        while (buffer.hasRemaining()) {
            int count = file.read(buffer, place + buffer.position());
            if (count < 0) throw new IOException("Cut off");
        }
    }

    @Override
    public void close() throws IOException {
        Arrays.fill(plain, (byte) 0);
        loaded = -1;
        file.close();
    }
}

package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.widget.ImageView;

import dev.kadr.iptv.Http;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

import java.io.*;
import java.net.*;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LogosTest {
    private final Application context = RuntimeEnvironment.getApplication();
    private final AtomicInteger requests = new AtomicInteger();
    private ServerSocket server;
    private byte[] picture;

    @Before
    public void open() throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        picture = out.toByteArray();
        server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread thread =
                new Thread(
                        () -> {
                            while (true)
                                try (Socket client = server.accept()) {
                                    client.getInputStream().read(new byte[4096]);
                                    requests.incrementAndGet();
                                    OutputStream to = client.getOutputStream();
                                    to.write(
                                            ("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "
                                                            + picture.length
                                                            + "\r\n\r\n")
                                                    .getBytes());
                                    to.write(picture);
                                } catch (IOException closed) {
                                    return;
                                }
                        });
        thread.setDaemon(true);
        thread.start();
    }

    @After
    public void close() throws IOException {
        server.close();
    }

    private boolean loads(Logos logos, String name) {
        ImageView view = new ImageView(context);
        logos.show(view, "http://127.0.0.1:" + server.getLocalPort() + name, R.drawable.ic_tv);
        shadowOf(Looper.getMainLooper()).idle();
        return view.getDrawable() instanceof BitmapDrawable;
    }

    private Logos logos() {
        return new Logos(context, new Http(1000, 1000), Runnable::run);
    }

    @Test
    public void logosAreKeptInMemoryAndOnDisk() {
        Logos logos = logos();
        assertTrue(loads(logos, "/a"));
        assertTrue(loads(logos, "/a"));
        assertTrue("Also after a restart", loads(logos(), "/a"));
        assertEquals(1, requests.get());
        assertEquals(1, new File(context.getCacheDir(), "logos").list().length);
    }

    @Test
    public void damagedAndHugeFilesAreIgnoredOnce() {
        picture = "no picture".getBytes();
        Logos logos = logos();
        assertFalse(loads(logos, "/b"));
        assertFalse(loads(logos, "/b"));
        assertEquals(1, requests.get());
        picture = new byte[3 << 20];
        assertFalse(loads(logos, "/c"));
        assertEquals(0, new File(context.getCacheDir(), "logos").list().length);
    }
}

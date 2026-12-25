package dev.kadr;

import static org.junit.Assert.assertTrue;

import android.opengl.*;
import android.os.Debug;

/**
 * What the graphics driver loses all by itself. LibVLC calls eglMakeCurrent twice per picture, and
 * the driver of emulators up to Android 11 never frees a block of each call; see docs/qualitaet.md.
 */
final class GraphicsDriver {
    private static final int CALLS = 5000;

    private GraphicsDriver() {}

    /** Bytes that stay allocated after each eglMakeCurrent, without any player; about 0 if fine. */
    static long lostPerCall() {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        assertTrue(EGL14.eglInitialize(display, new int[2], 0, new int[2], 1));
        EGLConfig[] configs = new EGLConfig[1];
        int[] wanted = {
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE
        };
        assertTrue(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, new int[1], 0));
        int[] version = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
        EGLContext context =
                EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, version, 0);
        int[] size = {EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE};
        EGLSurface surface = EGL14.eglCreatePbufferSurface(display, configs[0], size, 0);
        try {
            // The first calls set things up that stay for good reason.
            use(display, surface, context);
            long before = Debug.getNativeHeapAllocatedSize();
            use(display, surface, context);
            return (Debug.getNativeHeapAllocatedSize() - before) / CALLS;
        } finally {
            EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, context);
        }
    }

    private static void use(EGLDisplay display, EGLSurface surface, EGLContext context) {
        for (int i = 0; i < CALLS; i++) {
            assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context));
            assertTrue(
                    EGL14.eglMakeCurrent(
                            display,
                            EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_CONTEXT));
        }
    }
}

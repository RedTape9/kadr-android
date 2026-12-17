package dev.kadr;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import org.videolan.libvlc.*;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.*;
import java.util.*;

final class VlcEngine implements Session.Engine {
    interface Events {
        void changed();

        void complete();

        void failure();

        boolean requestFocus();
    }

    private final Context context;
    private final Events events;
    private final LibVLC vlc;
    final MediaPlayer player;
    private ParcelFileDescriptor file;
    private boolean attached, loading;
    boolean hardware = true, failed;
    float speed = 1;
    private long offset;

    VlcEngine(Context context, Events events) {
        this.context = context;
        this.events = events;
        vlc =
                new LibVLC(
                        context,
                        new ArrayList<>(
                                Arrays.asList("--audio-time-stretch", "--no-video-title-show")));
        player = new MediaPlayer(vlc);
    }

    void attach(VLCVideoLayout video) {
        detach();
        player.attachViews(video, null, true, false);
        attached = true;
        if (player.hasMedia()) player.setVideoTrackEnabled(true);
    }

    void detach() {
        if (attached) {
            if (player.hasMedia()) player.setVideoTrackEnabled(false);
            player.detachViews();
            attached = false;
        }
    }

    public void load(String source, long start) {
        player.setEventListener(null);
        if (player.hasMedia()) player.stop();
        closeFile();
        offset = start;
        loading = true;
        failed = false;
        Uri uri = Uri.parse(source);
        try {
            Media media;
            if ("content".equals(uri.getScheme())) {
                file = context.getContentResolver().openFileDescriptor(uri, "r");
                if (file == null) throw new IOException();
                media = new Media(vlc, file.getFileDescriptor());
            } else if (Library.stream(source)) media = new Media(vlc, uri);
            else throw new IOException();
            try {
                media.setHWDecoderEnabled(hardware, false);
                player.setMedia(media);
            } finally {
                media.release();
            }
            player.setEventListener(
                    event -> {
                        switch (event.type) {
                            case MediaPlayer.Event.Playing:
                                loading = false;
                                if (offset > 0 && player.isSeekable()) player.setTime(offset);
                                offset = 0;
                                player.setRate(speed);
                                events.changed();
                                break;
                            case MediaPlayer.Event.Paused:
                                events.changed();
                                break;
                            case MediaPlayer.Event.EndReached:
                                events.complete();
                                break;
                            case MediaPlayer.Event.EncounteredError:
                                error();
                                break;
                        }
                    });
            play();
        } catch (IOException | RuntimeException e) {
            error();
        }
    }

    private void error() {
        loading = false;
        failed = true;
        events.failure();
    }

    public void play() {
        if (events.requestFocus()) player.play();
        else error();
    }

    public void pause() {
        player.pause();
    }

    public boolean playing() {
        return !failed && player.isPlaying();
    }

    public long position() {
        return failed || loading ? -1 : player.getTime();
    }

    public long duration() {
        return player.getLength();
    }

    public void seek(long value) {
        if (player.isSeekable()) player.setTime(value);
    }

    private void closeFile() {
        if (file != null) {
            try {
                file.close();
            } catch (IOException ignored) {
            }
            file = null;
        }
    }

    void release() {
        player.setEventListener(null);
        detach();
        player.stop();
        player.release();
        vlc.release();
        closeFile();
    }
}

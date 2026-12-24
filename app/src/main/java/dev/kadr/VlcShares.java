package dev.kadr;

import android.content.Context;
import android.net.Uri;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import org.videolan.libvlc.*;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.interfaces.IMediaList;

import java.util.*;
import java.util.concurrent.*;

/** Lists folders of shares through LibVLC. */
final class VlcShares implements ShareSource.Browser {
    private static final int TIMEOUT = 20_000;
    private final Context context;

    VlcShares(Context context) {
        this.context = context;
    }

    @Override
    public List<ShareSource.Item> list(String address, Login login, Task task)
            throws SourceException {
        LibVLC vlc = new LibVLC(context, List.of("--quiet"));
        Refusal refusal = new Refusal();
        try {
            Dialog.setCallbacks(vlc, refusal);
            Media media = new Media(vlc, Uri.parse(address));
            try {
                int status = parse(media, address, login, task);
                if (task.cancelled()) throw new SourceException(Reason.CANCELLED);
                if (refusal.login) throw new SourceException(Reason.UNAUTHORIZED);
                if (status == IMedia.ParsedStatus.Done) return items(media.subItems());
                throw new SourceException(
                        status == IMedia.ParsedStatus.Timeout ? Reason.TIMEOUT : Reason.UNREACHABLE);
            } finally {
                media.release();
            }
        } finally {
            Dialog.setCallbacks(vlc, null);
            vlc.release();
        }
    }

    private static int parse(Media media, String address, Login login, Task task)
            throws SourceException {
        VlcOptions.login(address, login).forEach(media::addOption);
        // LibVLC hides subtitles and other files by default; an empty list means the default.
        media.addOption(":ignore-filetypes=nothing");
        media.addOption(":no-sub-autodetect-file");
        CompletableFuture<Integer> parsed = new CompletableFuture<>();
        media.setEventListener(
                event -> {
                    if (event.type == IMedia.Event.ParsedChanged)
                        parsed.complete(event.getParsedStatus());
                });
        int flags = IMedia.Parse.ParseNetwork | IMedia.Parse.DoInteract;
        if (!media.parseAsync(flags, TIMEOUT)) return IMedia.ParsedStatus.Failed;
        try {
            task.onCancel(() -> parsed.complete(IMedia.ParsedStatus.Failed));
            return parsed.get(TIMEOUT + 2000, TimeUnit.MILLISECONDS);
        } catch (TimeoutException silent) {
            return IMedia.ParsedStatus.Timeout;
        } catch (Exception failure) {
            throw SourceException.of(failure, task);
        } finally {
            media.setEventListener(null);
        }
    }

    private static List<ShareSource.Item> items(IMediaList list) {
        List<ShareSource.Item> result = new ArrayList<>();
        if (list == null) return result;
        for (int i = 0; i < list.getCount(); i++) {
            IMedia item = list.getMediaAt(i);
            if (item == null) continue;
            String title = item.getMeta(IMedia.Meta.Title);
            if (item.getUri() != null)
                result.add(
                        new ShareSource.Item(
                                item.getUri().toString(),
                                title == null ? "" : title,
                                item.getType() == IMedia.Type.Directory));
            item.release();
        }
        list.release();
        return result;
    }

    /** LibVLC only asks for a login after the known one was refused. */
    private static final class Refusal implements Dialog.Callbacks {
        volatile boolean login;

        @Override
        public void onDisplay(Dialog.LoginDialog dialog) {
            login = true;
            dialog.dismiss();
        }

        @Override
        public void onDisplay(Dialog.ErrorMessage dialog) {}

        @Override
        public void onDisplay(Dialog.QuestionDialog dialog) {
            dialog.dismiss();
        }

        @Override
        public void onDisplay(Dialog.ProgressDialog dialog) {}

        @Override
        public void onCanceled(Dialog dialog) {}

        @Override
        public void onProgressUpdate(Dialog.ProgressDialog dialog) {}
    }
}

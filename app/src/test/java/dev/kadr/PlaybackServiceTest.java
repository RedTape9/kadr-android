package dev.kadr;

import android.app.*;
import android.content.*;
import android.media.session.MediaSessionManager;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class PlaybackServiceTest {
    @Test public void foregroundPlaybackPublishesTransportAndReturnActions() {
        var controller=Robolectric.buildService(PlaybackService.class).create().startCommand(0,1);
        var service=controller.get();
        Notification notification=shadowOf(service).getLastForegroundNotification();
        assertNotNull(notification);
        assertNotNull(notification.contentIntent);
        assertTrue(notification.actions.length>=3);
        assertTrue(notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION));
        controller.destroy();
    }
    @Test public void playerCanBindWithoutStartingNativeDecoding() {
        var controller=Robolectric.buildService(PlaybackService.class).create();
        assertNotNull(controller.get().onBind(new Intent()));
        controller.destroy();
    }
}

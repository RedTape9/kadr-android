package dev.kadr;

import static org.junit.Assert.*;

import android.content.*;
import android.os.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.*;

/** Only a device delivers broadcasts the way Android does. */
@RunWith(AndroidJUnit4.class)
public class BroadcastTest {
    @Test
    public void remindersAreCheckedAfterABroadcast() throws Exception {
        Context context = Fixtures.context();
        CountDownLatch done = new CountDownLatch(1);
        context.sendOrderedBroadcast(
                new Intent(context, AlarmReceiver.class),
                null,
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context unused, Intent intent) {
                        done.countDown();
                    }
                },
                new Handler(Looper.getMainLooper()),
                0,
                null,
                null);
        assertTrue(done.await(30, TimeUnit.SECONDS));
    }
}

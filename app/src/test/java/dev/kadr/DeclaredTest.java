package dev.kadr;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;

import java.io.File;
import java.util.*;

/** Android refuses to start what the manifest does not name; Robolectric starts it anyway. */
@RunWith(RobolectricTestRunner.class)
public class DeclaredTest {
    @Test
    public void manifestNamesEveryComponent() throws Exception {
        PackageManager packages = RuntimeEnvironment.getApplication().getPackageManager();
        List<String> missing = new ArrayList<>();
        int found = 0;
        for (File source : new File("src/main/java/dev/kadr").listFiles()) {
            String name = source.getName().replace(".java", "");
            Class<?> type = Class.forName("dev.kadr." + name);
            if (java.lang.reflect.Modifier.isAbstract(type.getModifiers())) continue;
            ComponentName component = new ComponentName(RuntimeEnvironment.getApplication(), type);
            try {
                if (Activity.class.isAssignableFrom(type)) packages.getActivityInfo(component, 0);
                else if (Service.class.isAssignableFrom(type)) packages.getServiceInfo(component, 0);
                else if (BroadcastReceiver.class.isAssignableFrom(type))
                    packages.getReceiverInfo(component, 0);
                else if (ContentProvider.class.isAssignableFrom(type))
                    packages.getProviderInfo(component, 0);
                else continue;
                found++;
            } catch (PackageManager.NameNotFoundException none) {
                missing.add(name);
            }
        }
        assertEquals(List.of(), missing);
        assertTrue("Found only " + found, found > 20);
    }
}

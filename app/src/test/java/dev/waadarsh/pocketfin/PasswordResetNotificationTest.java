package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class PasswordResetNotificationTest {

    @Test
    public void thePinStaysOffTheLockScreen() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);

        PasswordResetManager.getInstance(app).postSystemNotification("123456", "someone");

        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification posted = shadowOf(manager).getNotification(PasswordResetManager.NOTIFICATION_ID);
        assertEquals(Notification.VISIBILITY_SECRET, posted.visibility);
    }
}

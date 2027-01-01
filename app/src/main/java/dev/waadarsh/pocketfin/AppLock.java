package dev.waadarsh.pocketfin;

import android.app.Activity;
import android.app.KeyguardManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.widget.Toast;

/**
 * Asks for the phone's fingerprint, face or PIN before something that wipes or overwrites data. A
 * phone without any screen lock has nothing to ask for, so the action runs straight away.
 */
final class AppLock {

    private AppLock() {
    }

    static void confirm(Activity activity, String title, Runnable action) {
        KeyguardManager keyguard = activity.getSystemService(KeyguardManager.class);
        if (keyguard == null || !keyguard.isDeviceSecure()) {
            action.run();
            return;
        }
        BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle("Confirm it is you");
        allowDeviceLock(builder);
        builder.build().authenticate(new CancellationSignal(), activity.getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        action.run();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence message) {
                        Toast.makeText(activity, "Not confirmed, nothing was changed", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @SuppressWarnings("deprecation")
    private static void allowDeviceLock(BiometricPrompt.Builder builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            builder.setDeviceCredentialAllowed(true);
        }
    }
}

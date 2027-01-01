package dev.waadarsh.pocketfin.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.waadarsh.pocketfin.R

/**
 * True black instead of navy wherever Pocketfin is dark, for OLED screens. The app's own screens
 * follow the phone's light or dark setting; the Jellyfin pages and the widget are always dark.
 */
object Oled {
    private const val PREFS = "pocketfin_look"
    private const val KEY = "oled_black"

    private var choice by mutableStateOf<Boolean?>(null)

    /** The owner's choice; off unless they turned it on. Screens that read it redraw when it changes. */
    @JvmStatic
    fun wanted(context: Context): Boolean =
        choice ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    @JvmStatic
    fun choose(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        choice = on
    }

    /**
     * Makes the launch window black too. Android draws it before the app runs, so it has to be told
     * beforehand, which it allows from Android 13. The theme changes nothing while the phone is light.
     */
    @JvmStatic
    fun applySplash(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        activity.splashScreen.setSplashScreenTheme(
            if (wanted(activity)) R.style.Theme_Pocketfin_Splash_Oled else android.content.res.Resources.ID_NULL,
        )
    }
}

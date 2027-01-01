package dev.waadarsh.pocketfin.ui

import android.content.Context
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import dev.waadarsh.pocketfin.R

/**
 * A screen of its own over "Your server". [onBack] is Back, which closes the screen only when the
 * caller dismisses it.
 */
internal fun fullScreen(context: Context, onBack: () -> Unit, content: @Composable () -> Unit): ComponentDialog {
    val dialog = ComponentDialog(context)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = onBack()
    })
    dialog.setContentView(
        ComposeView(context).apply {
            setContent {
                PocketfinTheme(systemIsDark()) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = Dimens.contentMax).padding(horizontal = Dimens.l)) { content() }
                        }
                    }
                }
            }
        },
    )
    dialog.window?.let { window ->
        window.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
        window.setWindowAnimations(R.style.Animation_Pocketfin_Dialog)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !systemIsDark()
            isAppearanceLightNavigationBars = !systemIsDark()
        }
    }
    dialog.show()
    dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    return dialog
}

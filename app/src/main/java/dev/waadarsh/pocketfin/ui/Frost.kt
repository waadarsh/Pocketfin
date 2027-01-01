package dev.waadarsh.pocketfin.ui

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import kotlin.math.roundToInt

/**
 * The frosted glass floating bar: what scrolls behind it, blurred and tinted, with a thin light rim.
 * The pages record what they draw and the bar draws that again, blurred. It is solid instead, with
 * the choice kept, whenever the phone cannot blur or is asking apps to hold back.
 */
internal object Frost {
    private const val PREFS = "pocketfin_look"
    private const val KEY = "frosted_bar"

    /** Blur through RenderEffect needs Android 12. */
    val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private var choice by mutableStateOf<Boolean?>(null)

    /** The owner's choice; on unless they turned it off. */
    fun wanted(context: Context): Boolean =
        choice ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun choose(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        choice = on
    }

    /** A page the bar floats over, and the recording of what it draws. */
    class Source(val view: View, val layer: GraphicsLayer)

    val sources = mutableStateListOf<Source>()

    fun allowed(sdk: Int, powerSave: Boolean, thermal: Int, blurOn: Boolean, highContrast: Boolean): Boolean =
        sdk >= Build.VERSION_CODES.S && !powerSave && thermal < PowerManager.THERMAL_STATUS_MODERATE &&
            blurOn && !highContrast
}

/** Whether the bar is to be frosted now; follows the phone's state while shown. */
@Composable
internal fun frosted(): Boolean {
    val context = LocalContext.current
    if (!Frost.supported || !Frost.wanted(context)) return false
    return systemAllowsBlur(context)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun readAllowed(context: Context): Boolean {
    val power = context.getSystemService(PowerManager::class.java)
    return Frost.allowed(
        Build.VERSION.SDK_INT,
        power.isPowerSaveMode,
        power.currentThermalStatus,
        // Not WindowManager.isCrossWindowBlurEnabled: many phones, Galaxy S23 among them, say no
        // to blurring behind other windows while blurring inside an app works. This is the
        // "window-level blurs" developer switch.
        runCatching { Settings.Global.getInt(context.contentResolver, "disable_window_blurs", 0) != 1 }.getOrDefault(true),
        Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                context.getSystemService(UiModeManager::class.java).contrast >= 0.5f),
    )
}

@Composable
private fun systemAllowsBlur(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    var allowed by remember { mutableStateOf(readAllowed(context)) }
    val view = LocalView.current
    DisposableEffect(context) {
        val app = context.applicationContext
        val power = app.getSystemService(PowerManager::class.java)
        fun check() {
            allowed = readAllowed(context)
        }
        val saver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = check()
        }
        val heat = PowerManager.OnThermalStatusChangedListener { check() }
        // Contrast and blur are changed in the phone's settings, so coming back to the app is when to look
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { check() }
        app.registerReceiver(saver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        power.addThermalStatusListener(app.mainExecutor, heat)
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        check()
        onDispose {
            app.unregisterReceiver(saver)
            power.removeThermalStatusListener(heat)
            view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
        }
    }
    return allowed
}

/** Marks a page the bar floats over. Records nothing while the bar is solid. */
@Composable
internal fun FrostSource(content: @Composable () -> Unit) {
    var modifier: Modifier = Modifier
    if (frosted()) {
        val view = LocalView.current
        val layer = rememberGraphicsLayer()
        DisposableEffect(view, layer) {
            val source = Frost.Source(view, layer)
            Frost.sources.add(source)
            onDispose { Frost.sources.remove(source) }
        }
        modifier = Modifier.drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }
    }
    Box(modifier, propagateMinConstraints = true) { content() }
}

/** Draws the glass of a floating pill; what goes on the pill is drawn over it. */
@Composable
internal fun Modifier.frostedGlass(surface: Color): Modifier {
    val view = LocalView.current
    val blurred = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    var moved by remember { mutableIntStateOf(0) }
    // A page that slides, is held aside or comes into view is not redrawn, so watch where they are
    DisposableEffect(view) {
        var last = ""
        val watch = ViewTreeObserver.OnPreDrawListener {
            val now = Frost.sources.joinToString { source ->
                val screen = source.view.parent as View
                "${screen.isShown} ${screen.translationX} ${screen.translationY} ${screen.scaleX} ${screen.alpha}"
            }
            if (now != last) {
                last = now
                moved++
            }
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(watch)
        onDispose { view.viewTreeObserver.removeOnPreDrawListener(watch) }
    }
    val dark = surface.luminance() < 0.5f
    val tint = if (dark) surface.copy(alpha = DARK_TINT) else Color.White.copy(alpha = LIGHT_TINT)
    return onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        moved // read here, so that a move draws the glass again
        val reach = BLUR.toPx()
        val mine = IntArray(2).also(view::getLocationInWindow)
        val origin = Offset(mine[0] + at.x, mine[1] + at.y)
        val around = IntSize((size.width + 2 * reach).roundToInt(), (size.height + 2 * reach).roundToInt())
        blurred.record(around) {
            drawRect(surface)
            Frost.sources.forEach { source ->
                if (!source.view.isShown) return@forEach
                val theirs = IntArray(2).also(source.view::getLocationInWindow)
                val screen = source.view.parent as View
                translate(theirs[0] - origin.x + reach, theirs[1] - origin.y + reach) {
                    scale(screen.scaleX, screen.scaleY, Offset.Zero) { drawLayer(source.layer) }
                }
            }
        }
        blurred.renderEffect = BlurEffect(reach, reach, TileMode.Clamp)
        val corner = CornerRadius(size.minDimension / 2)
        clipPath(Path().apply { addRoundRect(RoundRect(size.toRect(), corner)) }) {
            translate(-reach, -reach) { drawLayer(blurred) }
            drawRect(tint)
        }
    }
}

private val BLUR = 24.dp
private const val DARK_TINT = 0.7f
private const val LIGHT_TINT = 0.65f

package dev.waadarsh.pocketfin.ui

import android.animation.ValueAnimator
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The motion between whole screens held as Android views: tabs slide as one strip on the spring
 * the pill uses, and a back gesture moves the front one aside to show what is underneath. The strip
 * runs the way the pill does: across in a narrow window, up and down when the pill stands at the
 * side. Nothing moves when the phone's "Remove animations" is on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class ViewMotion {
    private val scope = CoroutineScope(AndroidUiDispatcher.Main)
    private val spring: FiniteAnimationSpec<Float> = pillSpring(0.5f)
    private var job: Job? = null
    private var front: View? = null
    private var behind: View? = null
    private var edge = 0
    // Whether the motion in hand runs up and down
    private var vertical = false

    // What the running motion does when it ends, or when another cuts it short
    private var ending: (() -> Unit)? = null

    /** Whether this view is on its way in or out, so that its visibility is left alone. */
    fun moving(view: View): Boolean = (held || ending != null) && (view === front || view === behind)

    /** Whether a back gesture is holding a screen aside. */
    val held: Boolean get() = edge != 0

    /**
     * Slides [to] in from the end when [way] is 1, from the start when -1, pushing [from] out. The
     * end is the right, or the bottom when the pill is at the side.
     */
    fun slide(from: View, to: View, way: Int, pill: PillMotion, fromPlace: Float, toPlace: Float) {
        // A slide cut short carries on from where the screen now is
        val upright = atSide(from)
        val start = if (ending != null && upright == vertical && (from === front || from === behind)) offset(from) else 0f
        stop()
        vertical = upright
        val length = length(from)
        if (length == 0f || !ValueAnimator.areAnimatorsEnabled()) {
            pill.rest(toPlace)
            reset(from)
            reset(to)
            return
        }
        front = to
        behind = from
        reset(to)
        reset(from)
        from.visibility = View.VISIBLE
        to.visibility = View.VISIBLE
        // A pill already on its way carries on from where it is
        val origin = if (pill.position == toPlace) fromPlace else pill.position
        fun place(at: Float) {
            move(to, at)
            move(from, at - way * length)
            pill.set(origin, toPlace, 1f - at / (way * length), paging = !vertical)
        }
        place(start + way * length)
        run(spring, start + way * length, 0f, ::place) {
            from.visibility = View.INVISIBLE
            reset(from)
            pill.rest(toPlace)
        }
    }

    /**
     * Lays the pages out for a pill held [at] a place along it: the two it is between are in view,
     * each as far aside as the pill is from it.
     */
    fun drag(pages: List<View>, at: Float, pill: PillMotion) {
        stop()
        vertical = atSide(pages[0])
        hold(pages, at.toInt().coerceIn(0, pages.size - 2), at, pill)
    }

    /** The pill was let go [at], going [speed] places a second: the pages settle on [place]. */
    fun drop(pages: List<View>, at: Float, speed: Float, place: Int, pill: PillMotion) {
        stop()
        vertical = atSide(pages[0])
        val first = at.toInt().coerceIn(0, pages.size - 2)
        front = pages[place]
        behind = pages[if (place == first) first + 1 else first]
        val end = {
            pages.forEachIndexed { i, page ->
                if (i != place) page.visibility = View.INVISIBLE
                reset(page)
            }
            pill.rest(place.toFloat())
        }
        if (!ValueAnimator.areAnimatorsEnabled()) {
            end()
            return
        }
        ending = end
        hold(pages, first, at, pill)
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            animate(at, place.toFloat(), speed, pillSpring(0.001f)) { value, _ -> hold(pages, first, value, pill) }
            job = null
            finish()
        }
    }

    private fun hold(pages: List<View>, first: Int, at: Float, pill: PillMotion) {
        val part = at - first
        pages.forEachIndexed { i, page ->
            if (i == first || i == first + 1) {
                reset(page)
                page.visibility = View.VISIBLE
                move(page, (i - at) * length(page))
            } else {
                page.visibility = View.INVISIBLE
            }
        }
        pill.set(first.toFloat(), first + 1f, part, paging = !vertical)
    }

    /** Takes the pill alone to a place, for when the pages have got there by other means. */
    fun glide(pill: PillMotion, place: Float) {
        val from = pill.position
        scope.launch {
            if (ValueAnimator.areAnimatorsEnabled()) {
                animate(0f, 1f, animationSpec = pillSpring(0.001f)) { part, _ -> pill.set(from, place, part) }
            }
            pill.rest(place)
        }
    }

    /**
     * Holds [top] as far aside as the gesture's [progress] says, showing [under] if it is not
     * already in view. [fromEdge] is 1 for a gesture from the left edge and -1 from the right.
     * With the pill at the side, a tab leaves downwards instead, to the one above it in the list.
     */
    fun peek(top: View, under: View?, progress: Float, fromEdge: Int) {
        if (!ValueAnimator.areAnimatorsEnabled() || top.width == 0) return
        if (edge == 0) {
            stop()
            // Only tabs have something under them; the setup overview still leaves sideways
            vertical = under != null && atSide(top)
            reset(top)
            under?.let { reset(it) }
            front = top
            behind = under
            round(top)
            under?.visibility = View.VISIBLE
        }
        edge = fromEdge
        place(progress * BACK_REACH)
    }

    /** The gesture was let go early: everything returns. */
    fun cancel() {
        if (edge == 0) return
        val under = behind
        run(tween(BACK_SETTLE), heldAt(), 0f, ::place) {
            under?.visibility = View.INVISIBLE
            release()
        }
    }

    /** The gesture was finished: the front screen leaves, then [done] runs. */
    fun commit(done: Runnable) {
        val top = front ?: return done.run()
        val under = behind
        run(tween(BACK_SETTLE), heldAt(), 1f, ::place) {
            release()
            under?.let { reset(it) }
            done.run()
        }
    }

    /** How far of the way out the front screen is. */
    private fun heldAt(): Float {
        val top = front ?: return 0f
        return if (length(top) == 0f || edge == 0) 0f else offset(top) / (side() * length(top))
    }

    private fun place(out: Float) {
        val top = front ?: return
        move(top, side() * out * length(top))
        val scale = lerp(1f, BACK_SCALE, out)
        top.scaleX = scale
        top.scaleY = scale
        behind?.let {
            move(it, -side() * (1f - out) * length(top) / BEHIND_SHIFT)
            it.alpha = lerp(BEHIND_ALPHA, 1f, out)
        }
    }

    /** Which way the front screen leaves: with the gesture, or always down when the tabs are a column. */
    private fun side(): Int = if (vertical) 1 else edge

    private fun atSide(view: View) = isRailWidth(view.rootView.width, view.resources.displayMetrics.density)

    private fun length(view: View): Float = (if (vertical) view.height else view.width).toFloat()

    private fun offset(view: View): Float = if (vertical) view.translationY else view.translationX

    private fun move(view: View, at: Float) {
        if (vertical) view.translationY = at else view.translationX = at
    }

    private fun run(spec: FiniteAnimationSpec<Float>, from: Float, to: Float, step: (Float) -> Unit, end: () -> Unit) {
        job?.cancel()
        ending = end
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            animate(from, to, animationSpec = spec) { value, _ -> step(value) }
            job = null
            finish()
        }
    }

    private fun finish() {
        val end = ending
        ending = null
        end?.invoke()
    }

    private fun stop() {
        job?.cancel()
        job = null
        finish()
        front?.let { reset(it) }
        behind?.let { reset(it) }
        edge = 0
    }

    private fun release() {
        edge = 0
        front?.let { reset(it) }
    }

    private fun reset(view: View) {
        view.translationX = 0f
        view.translationY = 0f
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
        view.clipToOutline = false
    }

    private fun round(view: View) {
        val radius = Dimens.xl.value * view.resources.displayMetrics.density
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(of: View, outline: Outline) =
                outline.setRoundRect(0, 0, of.width, of.height, radius)
        }
        view.clipToOutline = true
    }
}

private const val BACK_SETTLE = 200

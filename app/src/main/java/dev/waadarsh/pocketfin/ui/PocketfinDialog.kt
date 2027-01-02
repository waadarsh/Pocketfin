@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.SliderDefaults
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import dev.waadarsh.pocketfin.R
import io.github.waadarsh.expressivecharts.ChartSeries
import io.github.waadarsh.expressivecharts.HorizontalBarChart
import io.github.waadarsh.expressivecharts.Stat
import io.github.waadarsh.expressivecharts.StatGroup
import io.github.waadarsh.expressivecharts.Status
import io.github.waadarsh.expressivecharts.StatusRow
import io.github.waadarsh.expressivecharts.Step
import io.github.waadarsh.expressivecharts.Stepper
import io.github.waadarsh.expressivecharts.StepperOrientation
import kotlin.math.roundToInt

/** The phone's own light or dark setting. The app forces night mode on the activity, so ask the system. */
fun systemIsDark(): Boolean =
    Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

enum class Tone { NORMAL, MUTED, ACCENT, GOOD, WARNING, BAD }

enum class ButtonKind { PRIMARY, TONAL, PLAIN, DANGER, RED }

class TextBlock(text: String, tone: Tone, val mono: Boolean) {
    var text by mutableStateOf(text)
    var visible by mutableStateOf(true)
    var tone by mutableStateOf(tone)
}

class FieldBlock(val label: String, initial: String) {
    var value by mutableStateOf(initial)
    var visible by mutableStateOf(true)
    var numeric = false
    var decimal = false
    var secret = false
    var revealed by mutableStateOf(false)
    var onChange: Runnable? = null
}

class ChoiceBlock(val options: List<String>, selected: Int, val onSelect: (Int) -> Unit) {
    var selected by mutableIntStateOf(selected)
}

class SliderBlock(val min: Int, val max: Int, initial: Int, val format: (Float) -> String, val onPick: (Int) -> Unit) {
    var value by mutableIntStateOf(initial.coerceIn(min, max))
}

class ProgressBlock {
    var percent by mutableIntStateOf(0)
}

class ButtonBlock(label: String, val kind: ButtonKind, val onClick: Runnable) {
    var label by mutableStateOf(label)
    var enabled by mutableStateOf(true)
}

class SwitchBlock(val title: String, val detail: String, checked: Boolean, val onChange: (Boolean) -> Unit) {
    var checked by mutableStateOf(checked)
}

/** Named stages, of which [current] is being worked on. */
class StepsBlock(val titles: List<String>) {
    var current by mutableIntStateOf(0)
}

/** One test's outcome: a status line, its figures and, when it failed, what was said. Empty until run. */
class ResultBlock {
    var title by mutableStateOf("")
        private set
    internal var detail by mutableStateOf("")
    internal var tone by mutableStateOf(Tone.MUTED)
    internal var figures by mutableStateOf(emptyList<Pair<String, String>>())
    internal var note by mutableStateOf("")

    /** @param figures names and values in turn */
    fun show(title: String, detail: String, tone: Tone, figures: Array<String>, note: String) {
        this.title = title
        this.detail = detail
        this.tone = tone
        this.figures = figures.toList().chunked(2) { it[0] to it[1] }
        this.note = note
    }
}

private class HeadingBlock(val text: String)

private class ButtonPairBlock(val left: ButtonBlock, val right: ButtonBlock)

private class SpecsBlock(val items: List<Pair<String, String>>)

private class RowBlock(
    val title: String,
    val detail: String,
    val value: String,
    val tone: Tone,
    val onClick: Runnable?,
)

private object LoadingBlock

private class BarsBlock(val labels: List<String>, val values: List<Float>, val format: (Float) -> String)

/** Turns a number in a chart into text. */
fun interface ValueText {
    fun of(value: Float): String
}

private class DialogButton(val label: String, val kind: ButtonKind, val onClick: Runnable?)

/**
 * A dialog the Java screens fill with blocks. Blocks may be added or changed while it is showing.
 */
class PocketfinDialog @JvmOverloads constructor(context: Context, private val fullScreen: Boolean = false) {
    private val dialog = ComponentDialog(context)
    private val blocks = mutableStateListOf<Any>()
    private val buttons = mutableStateListOf<DialogButton>()
    private var title by mutableStateOf("")
    private var subtitle by mutableStateOf("")

    val isShowing: Boolean get() = dialog.isShowing

    fun title(text: String) = apply { title = text }

    fun subtitle(text: String?) = apply { subtitle = text.orEmpty() }

    fun cancelable(cancelable: Boolean) = apply { dialog.setCancelable(cancelable) }

    @JvmOverloads
    fun text(text: String, tone: Tone = Tone.MUTED, mono: Boolean = false): TextBlock =
        TextBlock(text, tone, mono).also { blocks.add(it) }

    /** Names and values in turn, together on one card. */
    fun specs(items: Array<String>) {
        blocks.add(SpecsBlock(items.toList().chunked(2) { it[0] to it[1] }))
    }

    fun heading(text: String) {
        blocks.add(HeadingBlock(text))
    }

    @JvmOverloads
    fun field(label: String, initial: String? = null): FieldBlock =
        FieldBlock(label, initial.orEmpty()).also { blocks.add(it) }

    @JvmOverloads
    fun row(title: String, detail: String = "", value: String = "", tone: Tone = Tone.NORMAL, onClick: Runnable? = null) {
        blocks.add(RowBlock(title, detail, value, tone, onClick))
    }

    @JvmOverloads
    fun action(label: String, kind: ButtonKind = ButtonKind.TONAL, onClick: Runnable): ButtonBlock =
        ButtonBlock(label, kind, onClick).also { blocks.add(it) }

    /** Two buttons of equal width side by side. Neither closes the dialog by itself. */
    fun actionPair(
        leftLabel: String,
        leftKind: ButtonKind,
        left: Runnable,
        rightLabel: String,
        rightKind: ButtonKind,
        right: Runnable,
    ) {
        blocks.add(ButtonPairBlock(ButtonBlock(leftLabel, leftKind, left), ButtonBlock(rightLabel, rightKind, right)))
    }

    fun toggle(title: String, detail: String, checked: Boolean, onChange: java.util.function.Consumer<Boolean>): SwitchBlock =
        SwitchBlock(title, detail, checked) { onChange.accept(it) }.also { blocks.add(it) }

    /** A row of buttons of which one is picked. */
    fun choice(options: Array<String>, selected: Int, onSelect: java.util.function.IntConsumer): ChoiceBlock =
        ChoiceBlock(options.toList(), selected) { onSelect.accept(it) }.also { blocks.add(it) }

    /** A slider over whole numbers, with the picked one shown above it. */
    fun slider(min: Int, max: Int, selected: Int, format: ValueText, onPick: java.util.function.IntConsumer) {
        blocks.add(SliderBlock(min, max, selected, format::of) { onPick.accept(it) })
    }

    fun progress(): ProgressBlock = ProgressBlock().also { blocks.add(it) }

    fun result(): ResultBlock = ResultBlock().also { blocks.add(it) }

    fun steps(titles: Array<String>): StepsBlock = StepsBlock(titles.toList()).also { blocks.add(it) }

    /** One horizontal bar for each part, to compare their sizes. */
    fun bars(labels: Array<String>, values: FloatArray, format: ValueText) {
        blocks.add(BarsBlock(labels.toList(), values.toList(), format::of))
    }

    fun loading() {
        blocks.add(LoadingBlock)
    }

    /** How many blocks there are, to cut back to later. */
    fun mark(): Int = blocks.size

    fun cutTo(mark: Int) {
        while (blocks.size > mark) blocks.removeAt(blocks.size - 1)
    }

    /** A button at the foot of the dialog. It closes the dialog, then runs. */
    @JvmOverloads
    fun button(label: String, kind: ButtonKind = ButtonKind.PLAIN, onClick: Runnable? = null) = apply {
        buttons.add(DialogButton(label, kind, onClick))
    }

    fun onDismiss(action: Runnable) = apply { dialog.setOnDismissListener { action.run() } }

    fun keepScreenOn() = apply { dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    fun dismiss() {
        if (dialog.isShowing) runCatching { dialog.dismiss() }
    }

    fun show() = apply {
        val context = dialog.context
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(
            ComposeView(context).apply {
                setContent { PocketfinTheme(systemIsDark()) { DialogContent() } }
            },
        )
        dialog.window?.let { window ->
            window.setBackgroundDrawable(android.graphics.Color.TRANSPARENT.toDrawable())
            window.setWindowAnimations(R.style.Animation_Pocketfin_Dialog)
            if (fullScreen) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !systemIsDark()
                    isAppearanceLightNavigationBars = !systemIsDark()
                }
            }
        }
        dialog.show()
        size()
    }

    /** A share of the screen's width, and no wider than its column of text gets. */
    private fun size() {
        val metrics = dialog.context.resources.displayMetrics
        val widest = ((Dimens.contentMax + Dimens.xl * 2).value * metrics.density).toInt()
        dialog.window?.setLayout(
            if (fullScreen) ViewGroup.LayoutParams.MATCH_PARENT
            else minOf((metrics.widthPixels * DIALOG_WIDTH).toInt(), widest),
            if (fullScreen) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun DialogContent(modifier: Modifier = Modifier) {
        // The window stays as the screen turns, so its width is set again
        val configuration = LocalConfiguration.current
        LaunchedEffect(configuration) { size() }
        Surface(
            if (fullScreen) modifier.fillMaxSize() else modifier.fillMaxWidth(),
            color = if (fullScreen) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = if (fullScreen) androidx.compose.ui.graphics.RectangleShape else MaterialTheme.shapes.extraLarge,
        ) {
            Box(if (fullScreen) Modifier.safeDrawingPadding() else Modifier, contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = Dimens.contentMax).padding(if (fullScreen) Dimens.l else Dimens.xl),
                    verticalArrangement = Arrangement.spacedBy(Dimens.m),
                ) {
                    if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
                    if (subtitle.isNotEmpty()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Dimens.s),
                    ) {
                        // Rows that follow one another are one group
                        var next = 0
                        while (next < blocks.size) {
                            val block = blocks[next++]
                            if (block is RowBlock) {
                                val rows = mutableListOf<Any>(block)
                                while (next < blocks.size && blocks[next] is RowBlock) rows.add(blocks[next++])
                                Group { rows.forEach { Block(it) } }
                            } else {
                                Block(block)
                            }
                        }
                    }
                    if (buttons.isNotEmpty()) Buttons()
                }
            }
        }
    }

    @Composable
    private fun Buttons(modifier: Modifier = Modifier) {
        val pair = buttons.size == 2 && buttons[0].label == "Cancel" && buttons[1].kind == ButtonKind.PRIMARY
        if (pair) {
            Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                buttons.forEachIndexed { index, button ->
                    KindButton(button.label, if (index == 0) ButtonKind.RED else button.kind, enabled = true, onClick = {
                        dismiss()
                        button.onClick?.run()
                    }, Modifier.weight(1f))
                }
            }
        } else FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.s, Alignment.End)) {
            buttons.forEach { button ->
                KindButton(button.label, button.kind, enabled = true, onClick = {
                    dismiss()
                    button.onClick?.run()
                })
            }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Block(block: Any, modifier: Modifier = Modifier) {
        when (block) {
            is TextBlock -> if (block.visible) SelectionContainer(modifier) {
                Text(
                    block.text,
                    color = toneColor(block.tone),
                    style = if (block.mono) {
                        MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                )
            }
            is SpecsBlock -> Surface(
                modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    block.items.forEach { (name, value) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.m)) {
                            Text(
                                name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                value,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
            is HeadingBlock -> Text(
                block.text,
                modifier.padding(top = Dimens.s),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
            is SliderBlock -> Column(modifier.fillMaxWidth()) {
                Text(block.format(block.value.toFloat()), style = MaterialTheme.typography.titleLargeEmphasized)
                val slider = rememberSliderState(block.value.toFloat(), 0, block.min.toFloat()..block.max.toFloat())
                Slider(
                    slider,
                    onValueChange = {
                        slider.value = it
                        block.value = it.roundToInt()
                    },
                    onValueChangeFinished = { block.onPick(block.value) },
                    track = { SliderDefaults.Track(it, drawStopIndicator = null) },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(block.format(block.min.toFloat()), style = MaterialTheme.typography.labelSmall)
                    Text(block.format(block.max.toFloat()), style = MaterialTheme.typography.labelSmall)
                }
            }
            is FieldBlock -> if (block.visible) AppTextField(
                value = block.value,
                onValueChange = {
                    block.value = it
                    block.onChange?.run()
                },
                label = block.label,
                modifier = modifier,
                // The dialog is itself a step up, so its fields go one further
                container = MaterialTheme.colorScheme.surfaceContainerHighest,
                keyboardOptions = when {
                    block.secret -> KeyboardOptions(
                        keyboardType = if (block.numeric) KeyboardType.NumberPassword else KeyboardType.Password,
                    )
                    block.numeric -> KeyboardOptions(keyboardType = KeyboardType.Number)
                    block.decimal -> KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    else -> KeyboardOptions.Default
                },
                visualTransformation = if (block.secret && !block.revealed) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                trailingIcon = if (block.secret) {
                    {
                        IconButton(onClick = { block.revealed = !block.revealed }, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                painterResource(if (block.revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                                contentDescription = if (block.revealed) "Hide password" else "Show password",
                            )
                        }
                    }
                } else {
                    null
                },
            )
            is ButtonBlock -> KindButton(block.label, block.kind, block.enabled, block.onClick::run, modifier.fillMaxWidth())
            is ButtonPairBlock -> Row(
                modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.s),
            ) {
                listOf(block.left, block.right).forEach {
                    KindButton(it.label, it.kind, it.enabled, it.onClick::run, Modifier.weight(1f))
                }
            }
            is SwitchBlock -> Row(
                modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(block.title, style = MaterialTheme.typography.titleSmall)
                    if (block.detail.isNotEmpty()) {
                        Text(
                            block.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(block.checked, onCheckedChange = {
                    block.checked = it
                    block.onChange(it)
                })
            }
            is RowBlock -> SettingRow(
                block.title,
                block.detail.ifEmpty { null },
                modifier,
                onClick = block.onClick?.let { action -> { action.run() } },
                trailing = if (block.value.isEmpty()) {
                    null
                } else {
                    ({ Text(block.value, color = toneColor(block.tone), style = MaterialTheme.typography.labelLarge) })
                },
                container = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            is ChoiceBlock -> if (block.options.size > 3) FlowRow(
                modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.s),
            ) {
                block.options.forEachIndexed { index, label ->
                    ToggleButton(
                        checked = block.selected == index,
                        onCheckedChange = {
                            block.selected = index
                            block.onSelect(index)
                        },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    ) { Text(label, maxLines = 1) }
                }
            } else SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
                block.options.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = block.selected == index,
                        onClick = {
                            block.selected = index
                            block.onSelect(index)
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, block.options.size),
                    ) { Text(label) }
                }
            }
            is ProgressBlock -> LinearWavyProgressIndicator(progress = { block.percent / 100f }, modifier.fillMaxWidth())
            is ResultBlock -> Result(block, modifier)
            is StepsBlock -> Stepper(
                block.titles.map { Step(it) },
                block.current,
                modifier,
                orientation = StepperOrientation.Vertical,
            )
            is BarsBlock -> HorizontalBarChart(
                series = listOf(ChartSeries("Size", block.values)),
                categories = block.labels,
                modifier = modifier.fillMaxWidth(),
                valueFormatter = block.format,
            )
            LoadingBlock -> Loading(modifier)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Result(result: ResultBlock, modifier: Modifier = Modifier) {
    if (result.title.isEmpty()) return
    // Darker than the dialog, so the figure tiles on it show
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(Modifier.padding(Dimens.m), verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
            StatusRow(
                result.title,
                result.detail,
                when (result.tone) {
                    Tone.GOOD -> Status.Ok
                    Tone.WARNING -> Status.Warn
                    Tone.BAD -> Status.Error
                    else -> Status.Off
                },
            )
            if (result.figures.isNotEmpty()) {
                StatGroup(result.figures.map { Stat(it.first, it.second) }, columns = result.figures.size)
            }
            if (result.note.isNotEmpty()) {
                SelectionContainer {
                    Text(result.note, style = MaterialTheme.typography.bodySmall, color = toneColor(Tone.MUTED))
                }
            }
        }
    }
}

@Composable
@ReadOnlyComposable
internal fun toneColor(tone: Tone): Color = when (tone) {
    Tone.NORMAL -> MaterialTheme.colorScheme.onSurface
    Tone.MUTED -> MaterialTheme.colorScheme.onSurfaceVariant
    Tone.ACCENT -> MaterialTheme.colorScheme.primary
    Tone.GOOD -> MaterialTheme.colorScheme.tertiary
    Tone.WARNING -> warningColor(systemIsDark())
    Tone.BAD -> MaterialTheme.colorScheme.error
}

@Composable
internal fun KindButton(
    label: String,
    kind: ButtonKind,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (kind) {
        ButtonKind.PRIMARY -> Button(onClick, shapes = ButtonDefaults.shapes(), modifier, enabled) { Text(label) }
        ButtonKind.TONAL -> FilledTonalButton(onClick, shapes = ButtonDefaults.shapes(), modifier, enabled) { Text(label) }
        ButtonKind.PLAIN -> TextButton(onClick, shapes = ButtonDefaults.shapes(), modifier, enabled) { Text(label) }
        ButtonKind.RED -> Button(
            onClick,
            shapes = ButtonDefaults.shapes(),
            modifier,
            enabled,
            colors = ButtonDefaults.buttonColors(
                // The same red as Home's Stop button: in the dark theme plain "error" is a pale pink
                containerColor = MaterialTheme.colorScheme.run { if (systemIsDark()) errorContainer else error },
                contentColor = MaterialTheme.colorScheme.run { if (systemIsDark()) onErrorContainer else onError },
            ),
        ) { Text(label) }
        ButtonKind.DANGER -> OutlinedButton(
            onClick,
            shapes = ButtonDefaults.shapes(),
            modifier,
            enabled,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(label) }
    }
}

private const val DIALOG_WIDTH = 0.92f

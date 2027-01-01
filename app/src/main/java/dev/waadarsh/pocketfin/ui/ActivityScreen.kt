package dev.waadarsh.pocketfin.ui

import androidx.compose.runtime.movableContentOf
import android.content.Context
import android.view.View
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private fun logPrefs(context: Context) = context.getSharedPreferences("pocketfin_log", Context.MODE_PRIVATE)

object ActivityViews {
    @JvmStatic
    fun activity(context: Context, home: HomeUi, ui: ActivityUi, actions: ActivityActions): View =
        ComposeView(context).apply {
            setContent { PocketfinTheme(home.dark) { FrostSource { ActivityScreen(ui, home.pill, home.dark, actions) } } }
        }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ActivityScreen(ui: ActivityUi, pill: PillMotion, dark: Boolean, actions: ActivityActions, modifier: Modifier = Modifier) {
    // With the keyboard up there is only room for the search, the levels and what they find
    val typing = WindowInsets.isImeVisible
    Surface(modifier.fillMaxSize()) {
        Box(
            Modifier.pageInsets().imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val context = LocalContext.current
            remember { ui.wrap = logPrefs(context).getBoolean("wrap", true) }
            // Pausing holds what was on screen; clearing the log still empties it
            var held by remember { mutableStateOf(ui.lines) }
            if (ui.autoScroll || ui.lines.isEmpty()) SideEffect { held = ui.lines }
            val source = if (ui.autoScroll || ui.lines.isEmpty()) ui.lines else held
            val result by produceState(LogResult(), source, ui.filter, ui.query) {
                value = withContext(Dispatchers.Default) { LogTools.filter(source, ui.filter, ui.query) }
                ui.shown = value.lines
            }
            BoxWithConstraints(Modifier.widthIn(max = Dimens.contentWide).fillMaxSize()) {
                // A wide window that is short, or very wide, puts the log beside its controls
                val beside = maxWidth >= Dimens.twoPanesFrom &&
                    (maxHeight < Dimens.shortWindow || maxWidth >= Dimens.logBesideFrom)
                // A short window scrolls as a whole, so the log never gets squeezed away
                val short = !beside && !typing && maxHeight < Dimens.shortWindow
                // Movable, so that the search keeps its cursor and the log its place when the window turns
                val controls = remember(ui, actions) {
                    movableContentOf { typing: Boolean, result: LogResult ->
                        if (!typing) {
                            PageHeading(pill, 1) {
                                Column {
                                    Text("Activity", style = MaterialTheme.typography.headlineMediumEmphasized)
                                    Text(
                                        "Live server log and errors",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Summary(ui.errors, ui.warnings)
                        }
                        Filters(ui.filter, actions)
                        SearchField(ui, result)
                        if (!typing) LogActions(ui, actions)
                    }
                }
                val logCard = remember(ui, dark) {
                    movableContentOf { lines: List<LogLine>, place: Modifier -> LogCard(ui, lines, dark, place) }
                }
                val controlsScroll = rememberScrollState()
                val status: @Composable () -> Unit = {
                    Text(
                        ui.status.ifEmpty {
                            "${result.lines.size} lines (${ui.filter.label}) \u2022 " +
                                if (ui.autoScroll) "Following newest" else "Paused"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!typing) BarClearance()
                }
                if (beside) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                        Column(
                            Modifier.weight(1f).verticalScroll(controlsScroll)
                                .padding(start = Dimens.l, top = Dimens.l, bottom = Dimens.l),
                            verticalArrangement = Arrangement.spacedBy(Dimens.m),
                        ) {
                            controls(typing, result)
                            if (!typing) BarClearance()
                        }
                        Column(
                            Modifier.weight(1f).fillMaxHeight().padding(top = Dimens.l, end = Dimens.l, bottom = Dimens.s),
                            verticalArrangement = Arrangement.spacedBy(Dimens.s),
                        ) {
                            logCard(result.lines, Modifier.weight(1f))
                            status()
                        }
                    }
                } else {
                    Column(
                        Modifier
                            .align(Alignment.TopCenter)
                            .widthIn(max = Dimens.contentMax)
                            .fillMaxSize()
                            .then(if (short) Modifier.verticalScroll(controlsScroll) else Modifier)
                            .padding(Dimens.l),
                        verticalArrangement = Arrangement.spacedBy(Dimens.m),
                    ) {
                        controls(typing, result)
                        logCard(result.lines, if (short) Modifier.height(Dimens.shortLog) else Modifier.weight(1f))
                        status()
                    }
                }
            }
        }
    }
}

@Composable
private fun Summary(errors: Int, warnings: Int) {
    Group {
        SettingRow(
            if (errors + warnings == 0) "No problems in the latest lines"
            else "$errors ${if (errors == 1) "error" else "errors"}, $warnings ${if (warnings == 1) "warning" else "warnings"}",
            "In the last 250 lines of the server log",
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Filters(selected: LogFilter, actions: ActivityActions, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        LogFilter.entries.forEachIndexed { index, filter ->
            ToggleButton(
                checked = filter == selected,
                onCheckedChange = { actions.setLogFilter(filter) },
                // The longer label gets more room so none of them wraps
                modifier = Modifier.weight(filter.label.length + 2f).semantics { role = Role.RadioButton },
                contentPadding = ButtonDefaults.TextButtonContentPadding,
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    LogFilter.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { Text(filter.label, maxLines = 1) }
        }
    }
}

@Composable
private fun SearchField(ui: ActivityUi, result: LogResult, modifier: Modifier = Modifier) {
    // The Material 3 search shape: a filled pill with a leading icon, no outline or floating label
    TextField(
        value = ui.query,
        onValueChange = { ui.query = it },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        placeholder = { Text("Search the log") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (ui.query.isEmpty()) null else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${result.matches} ${if (result.matches == 1) "match" else "matches"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { ui.query = "" }) { Icon(Icons.Filled.Close, "Clear search") }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LogActions(ui: ActivityUi, actions: ActivityActions, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        ToggleButton(
            checked = ui.autoScroll,
            onCheckedChange = { actions.toggleAutoScroll() },
        ) { Text(if (ui.autoScroll) "Following" else "Paused") }
        val context = LocalContext.current
        ToggleButton(
            checked = ui.wrap,
            onCheckedChange = {
                ui.wrap = it
                logPrefs(context).edit().putBoolean("wrap", it).apply()
            },
        ) { Text(if (ui.wrap) "Wrapped" else "Unwrapped") }
        FilledTonalButton(onClick = actions::copyLogs) { Text("Copy") }
        FilledTonalButton(onClick = { openExtras(context, ExtrasPage.LOGS) }) { Text("Conversion logs") }
        TextButton(
            onClick = actions::clearLogs,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Clear") }
    }
}

@Composable
private fun LogCard(ui: ActivityUi, lines: List<LogLine>, dark: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        val scroll = rememberScrollState()
        val slack = with(LocalDensity.current) { Dimens.followSlack.roundToPx() }
        var lastEnd by remember { mutableIntStateOf(0) }

        // Follow new lines only while the reader is near the bottom
        LaunchedEffect(scroll, ui.autoScroll) {
            snapshotFlow { scroll.maxValue }.collect { end ->
                // Int.MAX_VALUE means the text has not been measured yet
                if (end == Int.MAX_VALUE) return@collect
                if (ui.autoScroll && lastEnd - scroll.value <= slack) scroll.scrollTo(end)
                lastEnd = end
            }
        }
        LaunchedEffect(ui.jump) {
            if (ui.autoScroll && scroll.maxValue != Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue)
        }

        val colors = MaterialTheme.colorScheme
        val warning = warningColor(dark)
        val log = remember(lines, ui.query, colors, warning) {
            val text = buildAnnotatedString {
                lines.forEachIndexed { index, line ->
                    if (index > 0) append('\n')
                    withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) { append("[JELLYFIN] ") }
                    val color = when (line.level) {
                        LogLevel.ERROR -> colors.error
                        LogLevel.WARNING -> warning
                        LogLevel.INFO -> colors.onSurface
                        LogLevel.DEBUG -> colors.onSurfaceVariant
                    }
                    withStyle(SpanStyle(color = color)) {
                        val start = length
                        append(line.text)
                        val mark = SpanStyle(color = colors.onTertiaryContainer, background = colors.tertiaryContainer)
                        LogTools.matches(line.text, ui.query).forEach {
                            addStyle(mark, start + it.first, start + it.last + 1)
                        }
                    }
                }
            }
            text
        }
        SelectionContainer(Modifier.verticalScroll(scroll).padding(Dimens.m)) {
            if (lines.isEmpty()) {
                val empty = if (ui.query.isEmpty()) ui.emptyText else "No lines match the search"
                Text(empty, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    log,
                    modifier = if (ui.wrap) Modifier else Modifier.horizontalScroll(rememberScrollState()),
                    softWrap = ui.wrap,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.foundation.lazy.itemsIndexed
import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow

/** The items of the libraries: a list, one item, and the search for its right match. */
object ItemsViews {
    @JvmStatic
    fun show(context: Context, ui: ItemsUi, actions: ItemsActions): ComponentDialog =
        fullScreen(context, actions::back) { ItemsScreen(ui, actions) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ItemsScreen(ui: ItemsUi, actions: ItemsActions) {
    val item = ui.item
    val identify = ui.identify
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize().padding(top = Dimens.l), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        PageTitle(
            when {
                identify != null -> "Identify"
                item != null -> item.type
                else -> ui.parent?.title ?: "Items"
            },
            onBack = actions::back,
        )
        if (ui.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        if (ui.problem.isNotEmpty()) Problem(ui.problem)
        // Each view keeps its own place; the list's is kept while an item is open
        when {
            item != null && identify != null -> IdentifyView(ui, item, identify, actions)
            item != null -> key(item.id) { DetailView(ui, item, actions) }
            else -> ListView(ui, actions, list)
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    number: Boolean = false,
) {
    AppTextField(
        value,
        onChange,
        label,
        modifier,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { onDone() }),
    )
}

@Composable
private fun ListView(ui: ItemsUi, actions: ItemsActions, state: LazyListState) {
    val rows = ui.rows
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        verticalArrangement = Arrangement.spacedBy(Dimens.hair),
        contentPadding = PaddingValues(bottom = Dimens.xl),
    ) {
        if (ui.parent == null) {
            item {
                Column(Modifier.padding(bottom = Dimens.s), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    SearchField("Search by name", ui.search, { ui.search = it }, onSearch = actions::search, clearable = false)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                        FilterChip(ui.library == null, { actions.chooseLibrary(null) }, { Text("All") })
                        ui.libraries.forEach {
                            FilterChip(ui.library == it.id, { actions.chooseLibrary(it.id) }, { Text(it.name) })
                        }
                    }
                }
            }
        }
        if (rows != null) {
            if (rows.isEmpty() && !ui.busy) {
                item { Muted("Nothing found.") }
            }
            itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                SettingRow(row.title, row.detail, onClick = { actions.open(row.id) }, shape = groupShape(index, rows.size))
            }
            if (rows.size < ui.total) {
                item {
                    FilledTonalButton(
                        actions::more,
                        shapes = ButtonDefaults.shapes(),
                        Modifier.padding(top = Dimens.s).pageButton(),
                        enabled = !ui.busy,
                    ) { Text("Show more (${rows.size} of ${ui.total})") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailView(ui: ItemsUi, item: ItemDetail, actions: ItemsActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = Dimens.xl),
        verticalArrangement = Arrangement.spacedBy(Dimens.s),
    ) {
        SectionCard {
            Text(item.title, style = MaterialTheme.typography.titleLargeEmphasized)
            if (item.path.isNotEmpty()) Muted(item.path.removePrefix("/storage/emulated/0/"))
            if (item.overview.isNotEmpty()) Text(item.overview, style = MaterialTheme.typography.bodyMedium)
        }
        val wide = Modifier.pageButton()
        if (item.children.isNotEmpty()) {
            Button(actions::showChildren, shapes = ButtonDefaults.shapes(), wide) { Text("Show ${item.children}") }
        }
        if (item.canIdentify) {
            FilledTonalButton(actions::startIdentify, shapes = ButtonDefaults.shapes(), wide, enabled = !ui.busy) {
                Text("Identify (wrong match)")
            }
        }
        FilledTonalButton(actions::edit, shapes = ButtonDefaults.shapes(), wide, enabled = !ui.busy) {
            Text("Edit details and artwork")
        }
        FilledTonalButton(actions::refreshItem, shapes = ButtonDefaults.shapes(), wide, enabled = !ui.busy) {
            Text("Refresh details")
        }
        if (item.hasSubtitles) {
            FilledTonalButton(actions::subtitles, shapes = ButtonDefaults.shapes(), wide, enabled = !ui.busy) {
                Text("Subtitles")
            }
        }
        if (item.canDelete) {
            OutlinedButton(
                actions::delete,
                shapes = ButtonDefaults.shapes(),
                wide,
                enabled = !ui.busy,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete from this phone") }
        }
    }
}

@Composable
private fun IdentifyView(ui: ItemsUi, item: ItemDetail, identify: Identify, actions: ItemsActions) {
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Dimens.hair),
        contentPadding = PaddingValues(bottom = Dimens.xl),
    ) {
        item {
            Column(Modifier.padding(bottom = Dimens.s), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
                Muted(item.path.removePrefix("/storage/emulated/0/"))
                Field("Name", identify.name, { ui.identify = identify.copy(name = it) }, actions::find)
                Field("Year", identify.year, { ui.identify = identify.copy(year = it) }, actions::find, number = true)
                identify.ids.forEach { id ->
                    Field(
                        id.label,
                        id.value,
                        { typed ->
                            ui.identify = identify.copy(ids = identify.ids.map { if (it.key == id.key) it.copy(value = typed) else it })
                        },
                        actions::find,
                    )
                }
                SettingRow(
                    "Replace pictures",
                    "Swap the artwork for the new match's",
                    trailing = {
                        Switch(identify.replaceImages, { ui.identify = identify.copy(replaceImages = it) })
                    },
                )
                Button(actions::find, shapes = ButtonDefaults.shapes(), Modifier.pageButton(), enabled = !ui.busy) {
                    Text("Search")
                }
            }
        }
        val matches = identify.matches ?: return@LazyColumn
        if (matches.isEmpty()) {
            item { Muted("No match. Try another name, leave the year empty, or give an id.") }
        }
        items(matches.size) { index ->
            val match = matches[index]
            SegmentedListItem(
                onClick = { actions.apply(index) },
                shapes = ListItemDefaults.segmentedShapes(index = index, count = matches.size),
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy,
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
                        Text(match.detail)
                        if (match.overview.isNotEmpty()) {
                            Text(
                                match.overview,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
            ) { Text(match.title) }
        }
    }
}

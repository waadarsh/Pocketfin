@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.waadarsh.pocketfin.ui

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import java.util.function.IntConsumer

/** One choice out of a long list, on a screen of its own so that a phone on its side still shows it. */
object ChoicePicker {
    /**
     * @param selected the place of the current choice in [names], or -1 when it is none of them
     * @param picked   told the place of the chosen name, after the screen has closed
     */
    @JvmStatic
    fun show(context: Context, title: String, names: Array<String>, selected: Int, picked: IntConsumer) {
        var dialog: ComponentDialog? = null
        val close = { dialog?.dismiss() ?: Unit }
        dialog = fullScreen(context, close) {
            Choices(title, names.asList(), selected, close) {
                close()
                picked.accept(it)
            }
        }
    }
}

@Composable
private fun Choices(
    title: String,
    names: List<String>,
    selected: Int,
    close: () -> Unit,
    pick: (Int) -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    val wanted = search.trim()
    val shown = names.indices.filter { names[it].contains(wanted, ignoreCase = true) }
    // A row above the current choice shows that the list goes on upwards
    val current = (selected - 1).coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current)
    LaunchedEffect(wanted) { list.scrollToItem(if (wanted.isEmpty()) current else 0) }
    // On its side there is too little height for the title and the search to have a line each
    val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < Dimens.shortWindow
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        if (low) {
            Row(Modifier.padding(top = Dimens.xs), verticalAlignment = Alignment.CenterVertically) {
                PageTitle(title, Modifier.padding(end = Dimens.l), onBack = close)
                SearchField("Search", search, { search = it }, Modifier.weight(1f))
            }
        } else {
            PageTitle(title, Modifier.padding(top = Dimens.l), onBack = close)
            SearchField("Search", search, { search = it })
        }
        if (shown.isEmpty()) Muted(if (names.isEmpty()) "There is nothing to choose from." else "Nothing matches.")
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                contentPadding = PaddingValues(bottom = Dimens.l),
            ) {
                items(shown.size, key = { shown[it] }) { place ->
                    val index = shown[place]
                    val chosen = index == selected
                    SegmentedListItem(
                        selected = chosen,
                        onClick = { pick(index) },
                        shapes = ListItemDefaults.segmentedShapes(index = place, count = shown.size),
                        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton },
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                        trailingContent = {
                            // Kept in place when not chosen, so the text does not move
                            Box(Modifier.size(Dimens.icon)) {
                                if (chosen) Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(Dimens.icon))
                            }
                        },
                    ) { Text(names[index]) }
                }
            }
        }
    }
}
